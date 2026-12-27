package um.catchup.catchup.backend.board;

import java.util.*;

/**
 * Banco de pruebas de la IA (fase 0 del refactor). Se ejecuta con su main, sin JavaFX.
 *
 * Monta posiciones reproducibles (partidas aleatorias con semilla fija), lanza
 * bestMove sobre ellas y saca una tabla con los contadores de CatchUpAI.
 *
 *  - Filas "sin poda" (familia A, finales con pocas casillas libres): sin cortes, el valor y
 *    el numero de hojas no dependen del orden de exploracion, asi que tienen que salir
 *    IDENTICOS despues de cada fase del refactor. Se comparan con REFERENCIA.
 *    Si cambias evaluate() o las casillas candidatas, cambian a proposito: vacia REFERENCIA,
 *    ejecuta, y pega el bloque que se imprime al final.
 *  - Filas "poda" (B medio juego normal y con bonus, C1 medio-final): son las que tienen que ir
 *    bajando de tiempo. Con la ventana completa en la raiz, su valor es el minimax exacto, asi
 *    que tampoco puede cambiar: se compara con REFERENCIA_PODA.
 *
 * Argumentos (se pueden combinar, p. ej. "tt full"):
 *   "full"    anade B2 a profundidad 3 (varios minutos).
 *   "zobrist" solo las comprobaciones del hash (segundos).
 *   "tt"      mide cada fila sin y con tabla de transposicion.
 *   "kill"    mide cada fila sin y con killer moves.
 *   "pvs"     mide cada fila sin y con ventana nula (PVS).
 *   "filter"  mide cada fila sin y con el filtro de adyacencia.
 *   "turno4 D"   el turno que mas duele (tu 1 ficha, IA 2, tu 2 formando grupo de 3 -> la IA
 *             juega con 3 fichas y 56 libres), medido a profundidad D sin y con filtro.
 *   "match N D"  N partidas a profundidad D de la IA CON la mejora elegida contra la IA SIN ella
 *             (aperturas aleatorias, cada una jugada con los dos colores). Es la forma de medir
 *             una mejora de EVALUACION: el reloj no sirve para eso.
 * En los dos modos de comparacion, el valor tiene que salir identico: solo son orden y reuso.
 * Las hojas sin poda tambien, salvo con tabla a prof >= 4, donde las transposiciones las bajan
 * (antes del ply 3 no hay ninguna posible).
 */
public class AIBench {

    // (valor, hojas) de las filas sin poda. Regeneradas el 2026-09-29 tras corregir el bonus de la
    // primera jugada del negro (Game.play: punctuation = max(1, grupo)); con filtro de adyacencia y
    // evaluate de siempre. Las hojas son SIN FRONTIER y SIN tabla (con FRONTIER solo se compara el valor).
    // A1 d4 sin referencia: al ejecutar, AIBench imprime el bloque para anadirla.
    static final Map<String, long[]> REFERENCIA = Map.ofEntries(
            Map.entry("A1 d2 sin poda", new long[]{9, 5010}),
            Map.entry("A1 d3 sin poda", new long[]{11, 97488}),
            Map.entry("A2 d3 sin poda", new long[]{-17, 1706}),
            Map.entry("A2 d4 sin poda", new long[]{-1_000_000, 3386})
    );

    // valor de la raiz de las filas con poda (mismo codigo y misma fecha)
    static final Map<String, Integer> REFERENCIA_PODA = Map.ofEntries(
            Map.entry("A1 d2 poda", 9),
            Map.entry("B1 d2 poda", -2),
            Map.entry("B1 d3 poda", 5),
            Map.entry("B2 d2 poda", -2),
            Map.entry("C1 d3 poda", 15),
            Map.entry("C1 d4 poda", 13)
    );

    static int failures = 0;
    static String cmp = "";   // "" = una sola medicion; "tt" o "kill" = mide sin y con esa mejora

    public static void main(String[] args) {
        Set<String> opts = new HashSet<>();
        for (String a : args) opts.add(a.toLowerCase());
        boolean full = opts.contains("full");
        if (opts.contains("tt")) cmp = "tt";
        else if (opts.contains("kill")) cmp = "kill";
        else if (opts.contains("pvs")) cmp = "pvs";
        else if (opts.contains("filter")) cmp = "filter";

        CatchUpAI.STATS = false;
        List<Integer> nums = new ArrayList<>();
        for (String a : args) if (a.matches("\\d+")) nums.add(Integer.parseInt(a));
        if (opts.contains("turno4")) {
            turno4(nums.isEmpty() ? 3 : nums.get(0));
            return;
        }
        if (opts.contains("match")) {
            int depthOn = nums.size() < 2 ? 2 : nums.get(1);
            match(nums.isEmpty() ? 20 : nums.get(0), depthOn, nums.size() < 3 ? depthOn : nums.get(2));
            return;
        }
        CatchUpAI.STATS = false;

        System.out.println("Comprobacion del hash Zobrist:");
        checkZobrist();
        if (opts.contains("zobrist") || failures > 0) {
            if (failures > 0)
                System.out.println("\nArregla el hash antes de medir: con el hash mal, la tabla de transposicion confundiria posiciones.");
            System.out.println(failures == 0 ? "\nTodo OK." : "\n" + failures + " FALLO(S).");
            return;
        }
        System.out.println();

        Pos a1 = find("A1", 10, 11, false);   // final, turno normal
        Pos a2 = find("A2", 6, 7, true);      // final con bonus en la raiz: el tablero se llena dentro del horizonte
        Pos b1 = find("B1", 38, 42, false);   // medio juego, turno normal
        Pos b2 = find("B2", 38, 42, true);    // medio juego con bonus en la raiz
        Pos c1 = find("C1", 22, 25, false);   // medio-final: a prof 4 es donde la tabla deberia notarse

        System.out.println("Posiciones:");
        for (Pos p : List.of(a1, a2, b1, b2, c1)) System.out.println("  " + p.describe());

        System.out.println("\nCalentando el JIT...");
        for (boolean on : cmp.isEmpty() ? new boolean[]{true} : new boolean[]{false, true}) {
            measure(a1, false, 3, on);
            measure(b1, true, 2, on);
        }

        System.out.println("\nComprobacion de los contadores:");
        sanityChecks(a1);

        System.out.println();
        printHeader();
        List<Row> rows = new ArrayList<>();
        run(rows, a1, false, 2);
        run(rows, a1, false, 3);
        run(rows, a1, false, 4);
        run(rows, a2, false, 3);
        run(rows, a2, false, 4);
        run(rows, a1, true, 2);
        run(rows, b1, true, 2);
        run(rows, b1, true, 3);
        run(rows, b2, true, 2);
        run(rows, c1, true, 3);
        run(rows, c1, true, 4);
        if (full) run(rows, b2, true, 3);

        printReferenceBlock(rows);
        System.out.println(failures == 0 ? "\nTodo OK." : "\n" + failures + " FALLO(S).");
    }

    /** Sin modo de comparacion, una fila. Con modo, la fila sin la mejora y justo debajo con ella. */
    static void run(List<Row> rows, Pos p, boolean poda, int depth) {
        if (cmp.isEmpty()) {
            rows.add(printRow(measure(p, poda, depth, true), null));
            return;
        }
        Row off = printRow(measure(p, poda, depth, false), null);
        rows.add(off);
        printRow(measure(p, poda, depth, true), off);
    }

    // ------------------------------------------------------------------ posiciones

    record Pos(String name, long seed, int turns) {
        Game build() {
            Game g = new Game();
            Random rnd = new Random(seed);
            for (int t = 0; t < turns; ++t) playRandomTurn(g, rnd);
            return g;
        }

        String describe() {
            Game g = build();
            return String.format("%s: semilla %d, %d turnos -> %d libres, mueve %s con hasta %d piedras",
                    name, seed, turns, emptyCells(g).size(),
                    g.currentPlayer() == 1 ? "blanco" : "negro", g.stonesAllowedThisTurn());
        }
    }

    /** Primera partida aleatoria (por semilla) que pasa por una posicion con esas casillas libres y ese bonus. */
    static Pos find(String name, int minEmpty, int maxEmpty, boolean bonus) {
        for (long seed = 1; seed <= 100_000; ++seed) {
            Game g = new Game();
            Random rnd = new Random(seed);
            int turns = 0;
            while (!g.isGameOver()) {
                int empty = emptyCells(g).size();
                if (empty < minEmpty) break;
                if (empty <= maxEmpty && (g.stonesAllowedThisTurn() == 3) == bonus)
                    return new Pos(name, seed, turns);
                playRandomTurn(g, rnd);
                ++turns;
            }
        }
        throw new IllegalStateException("no hay ninguna posicion para " + name);
    }

    static void playRandomTurn(Game g, Random rnd) {
        List<int[]> empty = emptyCells(g);
        int count = 1 + rnd.nextInt(Math.min(g.stonesAllowedThisTurn(), empty.size()));
        Collections.shuffle(empty, rnd);           // celdas distintas: play() no detecta repetidas
        int before = g.getHistory().size();
        g.play(new ArrayList<>(empty.subList(0, count)));
        if (g.getHistory().size() != before + 1)   // play() ignora en silencio las jugadas invalidas
            throw new IllegalStateException("play() ha rechazado una jugada del generador");
    }

    // se recorre el tablero con getColor en vez de usar getEmptyCells() para que las
    // posiciones no cambien si el refactor cambia el orden interno de getEmptyCells()
    static List<int[]> emptyCells(Game g) {
        List<int[]> cells = new ArrayList<>();
        for (int r = 0; r < 9; ++r)
            for (int c = 0; c < 9; ++c)
                if (g.getColor(r, c) == 0) cells.add(new int[]{r, c});
        return cells;
    }

    // ------------------------------------------------------------------ medicion

    record Row(String base, String key, boolean poda, boolean tt, boolean on, int depth, long rootMoves,
               long totalNanos, long lastNanos, long nodes, long leaves, long terminals, long generated,
               long cutoffs, long cutoffsFirst, long ttProbes, long ttHits, long ttCuts, int value) {}

    /** Mejoras que cambian el VALOR de la raiz: con ellas desactivadas, la referencia no aplica.
     *  El filtro ademas no es exacto (forward pruning), asi que sus valores pueden cambiar en los dos sentidos. */
    static boolean cambiaValores() {
        return cmp.equals("filter");
    }

    /** on = con la mejora que se esta comparando; la otra se deja activada, como en la partida real. */
    static Row measure(Pos p, boolean poda, int depth, boolean on) {
        String base = p.name() + " d" + depth + (poda ? " poda" : " sin poda");
        String key = base + (cmp.isEmpty() ? "" : (on ? " +" : " -") + cmp);
        boolean tt = !cmp.equals("tt") || on;
        CatchUpAI.PODA = poda;
        CatchUpAI.TT = tt;
        CatchUpAI.KILL = !cmp.equals("kill") || on;
        CatchUpAI.PVS = !cmp.equals("pvs") || on;
        CatchUpAI.FILTER = !cmp.equals("filter") || on;
        Row best = null;
        for (int rep = 0; rep < 3; ++rep) {
            Game g = p.build();
            // instancia nueva en cada medicion: la HistoryTable y la tabla de transposicion viven en
            // la instancia, asi que repetir con la misma las "calienta" y falsea la medida
            CatchUpAI ai = new CatchUpAI(g.currentPlayer());
            String before = fingerprint(g);
            long root = rootMoves(emptyCells(g).size(), g.stonesAllowedThisTurn());
            long t0 = System.nanoTime();
            ai.bestMove(g, depth);
            long total = System.nanoTime() - t0;
            if (!before.equals(fingerprint(g)))
                throw new IllegalStateException(key + ": bestMove no deja el Game como estaba (play/undo desemparejados)");
            Row r = new Row(base, key, poda, tt, on, depth, root, total, ai.lastIterNanos, ai.nodes, ai.leaves,
                    ai.terminals, ai.generated, ai.cutoffs, ai.cutoffsFirst, ai.ttConsultas, ai.ttAciertos,
                    ai.ttCortes, ai.lastScore);
            if (best != null && (r.nodes() != best.nodes() || r.leaves() != best.leaves() || r.value() != best.value()))
                throw new IllegalStateException(key + ": dos busquedas identicas dan contadores distintos");
            if (best == null || total < best.totalNanos()) best = r;
            if (total > 2_000_000_000L) break;     // las busquedas largas se miden una sola vez
        }
        return best;
    }

    /** Todo lo que bestMove tiene que dejar exactamente igual que se lo encontro. */
    static String fingerprint(Game g) {
        if (g.board.hash != hashFromScratch(g))
            throw new IllegalStateException("el hash incremental no coincide con el recalculado desde cero");
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 9; ++r)
            for (int c = 0; c < 9; ++c) sb.append(g.getColor(r, c) + 1);   // -1..2 -> 0..3
        sb.append('|').append(g.board.hash)
          .append('|').append(g.board.largestGroup(1)).append(',').append(g.board.largestGroup(2))
          .append('|').append(g.currentPlayer())
          .append('|').append(g.stonesAllowedThisTurn())
          .append('|').append(g.turns)
          .append('|').append(g.getHistory().size());
        return sb.toString();
    }

    /** Jugadas de la raiz: C(n,1) + ... + C(n,k). */
    static long rootMoves(int n, int k) {
        long total = 0, comb = 1;
        for (int j = 1; j <= k; ++j) {
            comb = comb * (n - j + 1) / j;
            total += comb;
        }
        return total;
    }

    // ------------------------------------------------------------------ partidas entre dos versiones

    /** Deja activada (o no) solo la mejora que se esta comparando; el resto siempre activadas. */
    static void setFeature(boolean on) {
        CatchUpAI.TT = !cmp.equals("tt") || on;
        CatchUpAI.KILL = !cmp.equals("kill") || on;
        CatchUpAI.PVS = !cmp.equals("pvs") || on;
        CatchUpAI.FILTER = !cmp.equals("filter") || on;
    }

    /** El turno que mas duele: sin filtro y con filtro, a la misma profundidad. */
    static void turno4(int depth) {
        Game g = new Game();
        playCells(g, new int[][]{{4, 4}});                   // tu: 1 ficha
        playCells(g, new int[][]{{5, 5}, {5, 6}});           // IA: 2 fichas juntas
        playCells(g, new int[][]{{4, 5}, {3, 4}});           // tu: grupo de 3 -> la IA tendra bonus
        System.out.printf("== turno 4: mueve %s con hasta %d fichas, %d libres%n",
                g.currentPlayer() == 1 ? "blanco" : "negro", g.stonesAllowedThisTurn(), emptyCells(g).size());
        CatchUpAI.STATS = true;
        for (boolean on : new boolean[]{false, true}) {
            CatchUpAI.FILTER = on;
            System.out.println(on ? "-- CON filtro" : "-- SIN filtro");
            Game copia = build(g);
            new CatchUpAI(copia.currentPlayer()).bestMove(copia, depth);
        }
    }

    /** Copia de la posicion, para que cada medicion empiece igual. */
    static Game build(Game src) {
        Game g = new Game();
        for (List<int[]> mv : src.getHistory()) playCells(g, mv.toArray(new int[0][]));
        return g;
    }

    /** n partidas: la IA CON la mejora a profundidad depthOn contra la IA SIN ella a profundidad depthOff. */
    static void match(int n, int depthOn, int depthOff) {
        if (cmp.isEmpty()) throw new IllegalStateException("di que mejora comparar: tt, kill, pvs o filter");
        System.out.printf("== %d partidas: CON %s a prof %d vs SIN %s a prof %d%n", n, cmp, depthOn, cmp, depthOff);
        CatchUpAI.PODA = true;
        int winOn = 0, winOff = 0, draws = 0, movesOn = 0, movesOff = 0;
        long timeOn = 0, timeOff = 0;
        for (int i = 0; i < n; ++i) {
            Game g = new Game();
            Random rnd = new Random(1000 + i / 2);      // cada apertura se juega dos veces, cambiando colores
            for (int t = 0; t < 4; ++t) playRandomTurn(g, rnd);
            int colorOn = (i % 2 == 0) ? 1 : 2;
            CatchUpAI[] ai = new CatchUpAI[3];
            ai[1] = new CatchUpAI(1);
            ai[2] = new CatchUpAI(2);
            while (!g.isGameOver()) {
                int p = g.currentPlayer();
                setFeature(p == colorOn);
                long t0 = System.nanoTime();
                List<int[]> mv = ai[p].bestMove(g, p == colorOn ? depthOn : depthOff);
                long dt = System.nanoTime() - t0;
                if (p == colorOn) { timeOn += dt; ++movesOn; } else { timeOff += dt; ++movesOff; }
                int before = g.getHistory().size();
                g.play(mv);
                if (g.getHistory().size() != before + 1) throw new IllegalStateException("jugada rechazada");
            }
            int w = g.winner();
            if (w == 0) ++draws; else if (w == colorOn) ++winOn; else ++winOff;
            System.out.printf("  partida %2d (con %s juega %s): %s%n", i + 1, cmp,
                    colorOn == 1 ? "blanco" : "negro",
                    w == 0 ? "empate" : (w == colorOn ? "gana CON " + cmp : "gana SIN " + cmp));
        }
        System.out.printf("  RESULTADO con %s %d - %d sin %s (%d empates)%n", cmp, winOn, winOff, cmp, draws);
        System.out.printf("  ms/jugada: con %.0f | sin %.0f%n",
                timeOn / 1e6 / Math.max(1, movesOn), timeOff / 1e6 / Math.max(1, movesOff));
    }

    // ------------------------------------------------------------------ hash Zobrist

    /** Hash del tablero recalculado desde cero: XOR de los numeros de todas las piedras. Solo para verificar. */
    static long hashFromScratch(Game g) {
        long h = 0;
        for (int r = 0; r < 9; ++r)
            for (int c = 0; c < 9; ++c) {
                int color = g.getColor(r, c);
                if (color == 1 || color == 2) h ^= BoardGame.zobrist[r * 9 + c][color];
            }
        return h;
    }

    static void checkZobrist() {
        // partidas aleatorias con undo intercalado: tras cada jugada y cada undo el hash
        // incremental tiene que coincidir con el recalculado desde cero
        Random rnd = new Random(7);
        long ops = 0, wrong = 0, notZero = 0, wrongFull = 0, notDistinct = 0;
        String first = null;
        for (int game = 1; game <= 200; ++game) {
            Game g = new Game();
            while (!g.isGameOver()) {
                String what;
                if (g.canUndo() && rnd.nextInt(4) == 0) { g.undo(); what = "undo"; }
                else { playRandomTurn(g, rnd); what = "play"; }
                ++ops;
                if (g.board.hash != hashFromScratch(g)) {
                    ++wrong;
                    if (first == null) first = "partida " + game + ", tras un " + what + " (turno " + g.turns + ")";
                }
                if (g.hash() != expectedFullHash(g)) ++wrongFull;
                if (!fourDistinct(g)) ++notDistinct;
            }
            while (g.canUndo()) g.undo();
            if (g.board.hash != 0) ++notZero;
        }
        check("hash incremental = recalculado en " + ops + " jugadas y undos"
                + (first != null ? "  (primer fallo: " + first + ")" : ""), wrong == 0);
        check("deshacer la partida entera deja el hash a 0 (200 partidas)", notZero == 0);
        check("Game.hash() = tablero ^ turno ^ bonus (fallos: " + wrongFull + " de " + ops + ")", wrongFull == 0);
        check("mismo tablero con distinto turno o bonus -> 4 huellas distintas (fallos: " + notDistinct + " de " + ops + ")",
                notDistinct == 0);

        // el mismo tablero por dos caminos distintos tiene que dar el mismo hash
        Game a = new Game(), b = new Game();
        playCells(a, new int[][]{{4, 4}});          playCells(b, new int[][]{{4, 5}});
        playCells(a, new int[][]{{5, 5}});          playCells(b, new int[][]{{5, 5}});
        playCells(a, new int[][]{{4, 5}, {3, 3}});  playCells(b, new int[][]{{4, 4}, {3, 3}});
        check("mismo tablero por dos caminos distintos -> mismo hash", a.board.hash == b.board.hash);
    }

    /** Huella completa esperada: tablero, mas el numero de turno si mueve negro, mas el de bonus si esta activo. */
    static long expectedFullHash(Game g) {
        long h = hashFromScratch(g);
        if (g.currentPlayer() == 2) h ^= BoardGame.zobrist_side;
        if (g.bonusNextTurn) h ^= BoardGame.zobrist_bonus;
        return h;
    }

    /** Las 4 combinaciones de turno y bonus sobre el mismo tablero tienen que dar 4 huellas distintas. */
    static boolean fourDistinct(Game g) {
        int savedPlayer = g.currentPlayer;
        boolean savedBonus = g.bonusNextTurn;
        Set<Long> seen = new HashSet<>();
        for (int p = 1; p <= 2; ++p)
            for (int b = 0; b < 2; ++b) {
                g.currentPlayer = p;
                g.bonusNextTurn = b == 1;
                seen.add(g.hash());
            }
        g.currentPlayer = savedPlayer;
        g.bonusNextTurn = savedBonus;
        return seen.size() == 4;
    }

    static void playCells(Game g, int[][] cells) {
        int before = g.getHistory().size();
        g.play(new ArrayList<>(Arrays.asList(cells)));
        if (g.getHistory().size() != before + 1)
            throw new IllegalStateException("play() ha rechazado una jugada de la prueba del hash");
    }

    // ------------------------------------------------------------------ comprobaciones

    // Validan la instrumentacion de la fase 0. En la fase 3 "generadas" y "nodos" cambian de
    // significado (ya no hay listas, y los nodos pasan a ser por piedra): habra que adaptarlas.
    static void sanityChecks(Pos p) {
        Game g = p.build();
        long root = rootMoves(emptyCells(g).size(), g.stonesAllowedThisTurn());
        Row d1 = measure(p, false, 1, false);
        check("prof 1 sin poda: hojas = jugadas de la raiz (" + root + ")", d1.leaves() == root);
        check("prof 1 sin poda: nodos = hojas", d1.nodes() == d1.leaves());
        // con FRONTIER el nivel 1 se evalua sin generar jugadas: estas dos igualdades solo valen sin el
        if (CatchUpAI.FRONTIER) return;
        Row d2 = measure(p, false, 2, false);
        // con 10 libres la jugada de la raiz no puede llenar el tablero: todos los nodos del
        // nivel 1 generan su lista y cada jugada generada acaba siendo una hoja
        check("prof 2 sin poda: generadas = hojas", d2.generated() == d2.leaves());
        check("prof 2 sin poda: nodos = raiz + hojas", d2.nodes() == root + d2.leaves());
    }

    static void check(String what, boolean ok) {
        System.out.println("  " + (ok ? "OK     " : "FALLO  ") + what);
        if (!ok) ++failures;
    }

    // ------------------------------------------------------------------ salida

    static void printHeader() {
        System.out.printf("%-18s %7s %9s %9s %12s %12s %9s %13s %8s %7s %9s %10s %8s %7s  %s%n",
                "fila", "raiz", "ms total", "ms ult.", "nodos", "hojas", "terminal", "generadas",
                "gen/hoja", "%corte", "%corte 1o", "tt acierto", "tt corte", "valor", "referencia");
    }

    /** Imprime la fila; si se da base (la misma fila sin tabla), anade la comparacion con ella. */
    static Row printRow(Row r, Row base) {
        long interior = r.nodes() - r.leaves() - r.ttCuts();   // interiores que buscaron hijos
        String vs = base == null ? "" : String.format("  [vs sin %s: nodos %s, tiempo x%.2f]",
                AIBench.cmp, change(r.nodes(), base.nodes()), (double) base.totalNanos() / Math.max(1, r.totalNanos()));
        System.out.printf("%-18s %,7d %,9d %,9d %,12d %,12d %,9d %,13d %8.1f %7s %9s %10s %8s %7s  %s%s%n",
                r.key(), r.rootMoves(), r.totalNanos() / 1_000_000, r.lastNanos() / 1_000_000,
                r.nodes(), r.leaves(), r.terminals(), r.generated(),
                (double) r.generated() / Math.max(1, r.leaves()),
                r.poda() ? pct(r.cutoffs(), interior) : "-",
                r.poda() ? pct(r.cutoffsFirst(), r.cutoffs()) : "-",
                r.tt() ? pct(r.ttHits(), r.ttProbes()) : "-",
                r.tt() ? pct(r.ttCuts(), r.ttProbes()) : "-",
                valueStr(r.value()), reference(r), vs);
        return r;
    }

    static String reference(Row r) {
        if (!r.on() && cambiaValores()) return "(evaluacion distinta)";   // la referencia es de la version CON la mejora
        if (r.poda()) {
            Integer ref = REFERENCIA_PODA.get(r.base());
            if (ref == null) return "sin referencia";
            if (ref == r.value()) return "OK (valor)";
            ++failures;
            return "DISTINTO (ref: valor " + valueStr(ref) + ")";
        }
        long[] ref = REFERENCIA.get(r.base());
        if (ref == null) return "sin referencia";
        if (ref[0] != r.value()) {
            ++failures;
            return "DISTINTO (ref: valor " + valueStr((int) ref[0]) + ", hojas " + ref[1] + ")";
        }
        if (r.leaves() == ref[1]) return "OK";
        // REFERENCIA es de antes de FRONTIER, que baja las hojas a proposito: con el se compara solo el valor
        if (CatchUpAI.FRONTIER && r.leaves() < ref[1]) return "OK (valor; FRONTIER: hojas " + change(r.leaves(), ref[1]) + ")";
        // con tabla, desde prof 4 las transposiciones pueden ahorrar hojas; antes del ply 3 no hay ninguna
        if (r.tt() && r.depth() >= 4 && r.leaves() < ref[1]) return "OK (hojas " + change(r.leaves(), ref[1]) + ")";
        ++failures;
        return "DISTINTO (ref: hojas " + ref[1] + ")";
    }

    static void printReferenceBlock(List<Row> rows) {
        List<String> sinPoda = new ArrayList<>(), poda = new ArrayList<>();
        for (Row r : rows) {
            if (!r.poda() && !REFERENCIA.containsKey(r.base()))
                sinPoda.add(String.format("            Map.entry(\"%s\", new long[]{%s, %d})",
                        r.base(), valueLiteral(r.value()), r.leaves()));
            if (r.poda() && !REFERENCIA_PODA.containsKey(r.base()))
                poda.add(String.format("            Map.entry(\"%s\", %s)", r.base(), valueLiteral(r.value())));
        }
        if (!sinPoda.isEmpty()) {
            System.out.println("\nFilas sin poda sin referencia. Si esta version es la buena, anade a REFERENCIA:");
            System.out.println(String.join(",\n", sinPoda));
        }
        if (!poda.isEmpty()) {
            System.out.println("\nFilas con poda sin referencia. Si esta version es la buena, anade a REFERENCIA_PODA:");
            System.out.println(String.join(",\n", poda));
        }
    }

    static String valueLiteral(int v) {
        if (v == Integer.MAX_VALUE) return "Integer.MAX_VALUE";
        if (v == Integer.MIN_VALUE) return "Integer.MIN_VALUE";
        if (v == 1_000_000) return "1_000_000";
        if (v == -1_000_000) return "-1_000_000";
        return Integer.toString(v);
    }

    static String pct(long a, long b) {
        return String.format("%.1f%%", 100.0 * a / Math.max(1, b));
    }

    static String change(long now, long before) {
        return String.format("%+.1f%%", 100.0 * (now - before) / Math.max(1, before));
    }

    static String valueStr(int v) {
        if (v == Integer.MAX_VALUE || v == 1_000_000) return "GANA";
        if (v == Integer.MIN_VALUE || v == -1_000_000) return "PIERDE";
        return Integer.toString(v);
    }
}
