package um.catchup.catchup.backend.board;

import java.util.*;

import static java.lang.Math.*;

public class CatchUpAI {
    static final boolean MAX = false;
    static final boolean MIN = true;
    int AiPlayer;
    Map<Integer, Integer> HistoryTable = new HashMap<>();

    int[][] rF;   // campo
    int[][] killerMoves;
    final TranspositionTable TransTable = new TranspositionTable();

    // ---- Instrumentacion (fase 0) ----
    // false = sin cortes: el valor y las hojas dejan de depender del orden (prueba de regresion)
    static boolean KILL = true;
    static boolean PODA = true;
    static boolean PVS = true;
    static boolean TT = true;
    static boolean FILTER = false;
    static final int MIN_CANDIDATS = 8;
    static boolean FRONTIER = true;
    static boolean POSITIONAL = true;
    static boolean KNOWLEDGE = true;
    // imprime una linea por cada iteracion de la profundizacion iterativa
    static boolean STATS = true;
    // contadores de la ULTIMA iteracion de bestMove (se ponen a 0 al empezar cada una)
    long nodes, leaves, terminals, generated, cutoffs, cutoffsFirst;
    // tabla de transposicion: consultas, aciertos (la huella estaba) y cortes (se devolvio sin buscar)
    long ttConsultas, ttAciertos, ttCortes;
    long lastIterNanos;
    int lastScore;   // valor de la raiz en la ultima iteracion
    boolean lastAborted;

    // LIMIT DEL TEMPS

    static final long MIN_MOVE_MS = 200;
    long deadline = Long.MAX_VALUE;
    boolean aborted;
    int clockCounter;
    volatile long spentNanos;   // volatile: la interfaz lo lee mientras el hilo de la IA lo actualiza
    long TOTAL_MS = 600_000;
    long lastBudgetMs;
    long RESERVE_MS = 20_000;


    public CatchUpAI(int AiPlayer){
        this.AiPlayer = AiPlayer;
    }


    static int moveToKey(List<int[]> move){
        int key = 0;
        for(int[] cell : move){
            key = key * 82 + (cell[0] * 9 + cell[1] + 1);
        }
        return key;
    }

    void generateAllMovements(int movementsAllowed, List<int[]> emptyCells, int ini,
                                            List<int[]> current, List<List<int[]>> result){
        if(!current.isEmpty()){
            result.add(new ArrayList<>(current));
        }
        if(current.size() == movementsAllowed) return;

        for(int i = ini; i < emptyCells.size(); ++i){
            current.add(emptyCells.get(i));
            generateAllMovements(movementsAllowed, emptyCells, i + 1, current, result);
            current.removeLast();
        }
    }

    List<List<int[]>> possibleMovements(Game game, boolean filter){
        List<int[]> emptyCells = game.getEmptyCells();
        List<List<int[]>> result = new ArrayList<>();
        if(FILTER && filter){
            List<int[]> contiguous = new ArrayList<>();
            for(int[] cell : emptyCells){
                if(game.board.cellContigous(cell[0],cell[1])){
                    contiguous.add(cell);
                }
            }
            if(contiguous.size() >= MIN_CANDIDATS) generateAllMovements(game.stonesAllowedThisTurn(), contiguous, 0 ,new ArrayList<>(), result);
            else {generateAllMovements(game.stonesAllowedThisTurn(), emptyCells, 0 ,new ArrayList<>(), result);}

        }
        else {generateAllMovements(game.stonesAllowedThisTurn(), emptyCells, 0 ,new ArrayList<>(), result);}
        return result;
    }

    int positional(Game game){
        int rival = 3 - AiPlayer;
        int liberties = game.board.libertiesOfLargest(AiPlayer) - game.board.libertiesOfLargest(rival);
        int center = game.board.centrality(AiPlayer) - game.board.centrality(rival);
        return  3 * liberties + center;
    }

    int evaluate(Game game){
        if(!game.isGameOver()) {
            return leafValue(game, game.score(AiPlayer), game.score(3 - AiPlayer));
        }
        else if(game.winner() == AiPlayer) return 1000000;   // +-1.000.000 y no +-Integer.MAX_VALUE: PVS hace alpha+1
        return -1000000;
    }

    int historyScoreOf(List<int[]> move){
        return HistoryTable.getOrDefault(moveToKey(move), 0);
    }

    void orderMovesHistory(List<List<int[]>> possibleMovements){
        int n = possibleMovements.size();
        List<long[]> scored = null;
        for (int i = 0; i < n; ++i) {
            int points = historyScoreOf(possibleMovements.get(i));
            if (points > 0) {
                if (scored == null) scored = new ArrayList<>();
                scored.add(new long[]{points, i});
            }
        }
        if (scored == null) {
            Collections.reverse(possibleMovements);
            return;
        }
        scored.sort((a, b) -> a[0] != b[0] ? Long.compare(b[0], a[0]) : Long.compare(b[1], a[1]));

        boolean[] taken = new boolean[n];
        for (long[] sc : scored) taken[(int) sc[1]] = true;

        List<List<int[]>> original = new ArrayList<>(possibleMovements);
        int pos = 0;
        for (long[] sc : scored) possibleMovements.set(pos++, original.get((int) sc[1]));
        for (int i = n - 1; i >= 0; --i) {
            if (!taken[i]) possibleMovements.set(pos++, original.get(i));
        }
    }

    public List<int[]> bestMoveTime(Game game){
        if (game.getHistory().isEmpty()) {
            return List.of(new int[]{4, 4});
        }
        long t0 = System.nanoTime();
        try{
            lastBudgetMs = budgetMs(game);
            return bestMove(game, game.getEmptyCells().size(), lastBudgetMs);
        }finally {
            spentNanos += System.nanoTime() - t0;
        }
    }

    public List<int[]> bestMove(Game game, int maxDepth){
        return bestMove(game, maxDepth, 0);
    }

    public List<int[]> bestMove(Game game, int maxDepth, long timeMs){
        long start = System.nanoTime();
        List<List<int[]>> possibleMovements = possibleMovements(game, false);
        int n = possibleMovements.size();
        rF = new int[n][maxDepth];
        killerMoves = new int[maxDepth + 1][2];

        int[] order = new int[n];
        for(int i = 0; i < n; ++i) order[i] = i;
        List<int[]> bestMove = possibleMovements.getFirst();

        for(int limit = 1; limit <= maxDepth; limit++) {
            nodes = leaves = terminals = generated = cutoffs = cutoffsFirst = 0;
            ttConsultas = ttAciertos = ttCortes = 0;
            long t0 = System.nanoTime();
            int score = Integer.MIN_VALUE;
            int alpha = Integer.MIN_VALUE;
            int beta = Integer.MAX_VALUE;
            int bestPos = -1;
            int bestTie = Integer.MAX_VALUE;


            deadline = (timeMs <= 0 || limit <= 2) ? Long.MAX_VALUE : start + timeMs * 1000000;
            aborted = false;

            for (int pos = 0; pos < n; ++pos) {
                int play = order[pos];
                game.play(possibleMovements.get(play));
                int a = (POSITIONAL && score != Integer.MIN_VALUE) ? score - 1 : alpha;
                int value = MinMax(game, 1, limit, MIN, a, beta, play);
                int tie = (POSITIONAL && !aborted && value >= score) ? positional(game) : 0;
                game.undo();
                if(aborted) break;
                if (value > score  || (POSITIONAL && value == score && tie > bestTie)) {
                    score = value;
                    bestPos = pos;
                    bestTie = tie;
                }
                if (score > alpha) alpha = score;
            }
            if(!aborted && score <= -1_000_000 && limit > 1) break;
            if(bestPos >= 0){
                int best = order[bestPos];
                System.arraycopy(order, 0, order, 1, bestPos);
                order[0] = best;
                bestMove = possibleMovements.get(best);
            }
            lastIterNanos = System.nanoTime() - t0;
            lastAborted = aborted;
            if(bestPos >= 0) lastScore = score;
            if(STATS) printStats(limit, n);
            if(!aborted && (Math.abs(score) >= 1_000_000 || leaves == terminals)) break;
            if(aborted) break;
        }
        return bestMove;
    }

    void printStats(int limit, int rootMoves){
        long interior = nodes - leaves - ttCortes;   // interiores que buscaron hijos (los que resolvio la tabla, no)
        String tabla = !TT ? "" : String.format(Locale.US, " | TT: %,d probes, %.1f%% hits, %.1f%% cutoffs",
                ttConsultas, 100.0 * ttAciertos / max(1, ttConsultas), 100.0 * ttCortes / max(1, ttConsultas));
        System.out.printf(Locale.US, "[AI] depth %d | %,d ms | root moves %,d | nodes %,d | leaves %,d (terminal %,d)"
                        + " | generated %,d (%.1f per leaf) | cutoffs %.1f%% of interior nodes, %.1f%% on the 1st child"
                        + " | score %d%s%n",
                limit, lastIterNanos / 1_000_000, rootMoves, nodes, leaves, terminals,
                generated, (double) generated / max(1, leaves),
                100.0 * cutoffs / max(1, interior), 100.0 * cutoffsFirst / max(1, cutoffs),
                lastScore, tabla);
    }

    int MinMax(Game game, int depth, int maxDepth,boolean type, int alpha, int beta, int play){
        if(aborted) return 0;
        if((++clockCounter & 1023) == 0 && System.nanoTime() > deadline){
            aborted = true;
            return 0;
        }
        ++nodes;
        int score;
        if(game.isGameOver() || depth == maxDepth){
            ++leaves;
            if(game.isGameOver()) ++terminals;
            return evaluate(game);
        }
        if(FRONTIER && depth == maxDepth - 1){
            int stones = game.stonesAllowedThisTurn();
            if(61 - game.board.cellsFilled > stones){
                ++leaves;
                int mover = game.currentPlayer();
                int grown = max(1, game.board.biggestGroup(mover, stones));
                if(mover == AiPlayer) return leafValue(game, grown, game.score(3 - AiPlayer));
                return leafValue(game, game.score(AiPlayer), grown);
            }
        }
        long hash = 0;
        int ttmove = 0;
        //TRANSPOSITION TABLE
        if(TT){
            hash = game.hash();
            ++ttConsultas;
            int page = TransTable.probe(hash);
            if(page != -1){
                ++ttAciertos;
                ttmove = TransTable.getBestMove(page);
                if(TransTable.getDepth(page) >= (maxDepth - depth)){
                    int value = TransTable.getValue(page);
                    int flag = TransTable.getFlag(page);

                    if(flag == TranspositionTable.exact){ ++ttCortes; return value; }
                    if(TranspositionTable.atLeast == flag && value >= beta){ ++ttCortes; return value; }
                    if(TranspositionTable.atMost == flag && value <= alpha){ ++ttCortes; return value; }
                }
            }
        }
        int auxAlpha = alpha;
        int auxBeta = beta;
        int bestChild = 0;


        List<List<int[]>> possibleMovements = possibleMovements(game, true);
        generated += possibleMovements.size();
        //History table
        orderMovesHistory(possibleMovements);
        moveToFront(possibleMovements, rF[play][depth]);
        if(KILL){
            moveToFront(possibleMovements, killerMoves[depth][1]);
            moveToFront(possibleMovements, killerMoves[depth][0]);
        }
        moveToFront(possibleMovements, ttmove);
        if(type == MAX){
            score = Integer.MIN_VALUE;
            for( int child = 0; child < possibleMovements.size(); child++){
                game.play(possibleMovements.get(child));
                int value;
                if (child == 0 || !PVS || !PODA) {
                    value = MinMax(game, depth + 1, maxDepth, MIN, alpha, beta, play);
                } else {
                    value = MinMax(game, depth + 1, maxDepth, MIN, alpha, alpha + 1, play);
                    if (value > alpha && value < beta)
                        value = MinMax(game, depth + 1, maxDepth, MIN, value, beta, play);
                }
                game.undo();
                if(aborted) return 0;
                if(value > score) bestChild = child;
                score = max(value, score);
                alpha = max(alpha, score);
                if(PODA && alpha >= beta){
                    ++cutoffs;
                    if(child == 0) ++cutoffsFirst;
                    List<int[]> cells = possibleMovements.get(child);
                    int key = moveToKey(cells);
                    //HISTORY TABLE
                    HistoryTable.merge(key, (maxDepth - depth) * (maxDepth - depth), Integer::sum);
                    //REFUTATION TABLE
                    rF[play][depth] = key;
                    //KILLER MOVES
                    if(KILL) {
                        if (key != killerMoves[depth][0]) {
                            killerMoves[depth][1] = killerMoves[depth][0];
                            killerMoves[depth][0] = key;
                        }
                    }
                    break;
                }
            }
        }
        else{
            score = Integer.MAX_VALUE;
            for( int child = 0; child < possibleMovements.size(); child++ ){
                game.play(possibleMovements.get(child));
                int value;
                if (child == 0 || !PVS || !PODA) {
                    value = MinMax(game, depth + 1, maxDepth, MAX, alpha, beta, play);
                } else {
                    value = MinMax(game, depth + 1, maxDepth, MAX, beta - 1, beta, play);
                    if (value < beta && value > alpha)
                        value = MinMax(game, depth + 1, maxDepth, MAX, alpha, value, play);
                }
                game.undo();
                if(aborted) return 0;
                if(value < score) bestChild = child;
                score = min(value, score);
                beta = min(beta, score);
                if(PODA && alpha >= beta){
                    ++cutoffs;
                    if(child == 0) ++cutoffsFirst;
                    List<int[]> cells = possibleMovements.get(child);
                    int key = moveToKey(cells);
                    HistoryTable.merge(key, (maxDepth - depth) * (maxDepth - depth), Integer::sum);
                    rF[play][depth] = key;
                    //KILLER MOVES
                    if(KILL) {
                        if (key != killerMoves[depth][0]) {
                            killerMoves[depth][1] = killerMoves[depth][0];
                            killerMoves[depth][0] = key;
                        }
                    }
                    break;
                }
            }
        }

        if(TT){
            int flag;
            if(score <= auxAlpha) flag = TranspositionTable.atMost;        // no llega a lo que ya tenia: como mucho
            else if(score >= auxBeta) flag = TranspositionTable.atLeast;   // corte: al menos
            else flag = TranspositionTable.exact;

            int bestKey = moveToKey(possibleMovements.get(bestChild));
            TransTable.save(hash, score, maxDepth - depth, flag, bestKey);
        }

        return score;
    }


    void moveToFront(List<List<int[]>> moves, int key){
        if(key == 0) return;
        for(int i = 0; i < moves.size(); ++i){
            if(moveToKey(moves.get(i)) == key){
                moves.addFirst(moves.remove(i));
                return;
            }
        }
    }

    public long remainingMs(){
        return TOTAL_MS - spentNanos / 1_000_000;
    }

    /** Presupuesto total de este bando; la reserva de seguridad es 1/30 del total (20 s con 10 min). */
    public void setTotalMs(long totalMs){
        TOTAL_MS = totalMs;
        RESERVE_MS = Math.min(20_000, totalMs / 30);
    }

    long budgetMs(Game game){
        int free = game.getEmptyCells().size();
        int turnsLeft = Math.max(2, (free - 12 + 4) / 5);
        long available = remainingMs() - RESERVE_MS;
        long share = available/turnsLeft;
        long cap = available;
        return  Math.max(MIN_MOVE_MS, Math.min(share, cap));
    }

    public void resetClock(){
        spentNanos = 0;
        TransTable.clear();
    }

    int leafValue(Game game, int own, int opp){
        if(!KNOWLEDGE) return own - opp;
        int knowledge = Math.max(-999, Math.min(999, positional(game)));
        return  1000 * (own - opp) + knowledge;
    }

}
