package um.catchup.catchup.backend.board;
import um.catchup.catchup.backend.board.BoardGame;

import java.util.*;

public class Game {
    BoardGame board = new BoardGame();
    int currentPlayer = 1;
    int turns = 1;
    // true si el turno que va a jugarse ahora tiene el bonus de "hasta 3 fichas"
    // (se activa cuando el turno ANTERIOR bate el record de grupo mas grande)
    boolean bonusNextTurn = false;
    List<List<int[]>> history = new ArrayList<>();
    private final int[] largestHistory = new int[2 * 80];
    // valor de bonusNextTurn justo ANTES de cada jugada de history, para poder
    // restaurarlo exactamente al hacer undo (no se puede recalcular solo con el tablero)
    List<Boolean> bonusHistory = new ArrayList<>();
    public Game(){}

    public void play(List<int[]> cells){
        // numero de piedras valido: al menos 1, como mucho las que tocan este turno
        if (cells.isEmpty() || cells.size() > stonesAllowedThisTurn()) return;

        // se valida TODA la jugada antes de tocar el tablero:
        // si una sola celda no se puede colocar, se rechaza la jugada entera
        for (int[] cell : cells) {
            if (!canPlace(cell[0], cell[1])) return;
        }

        bonusHistory.add(bonusNextTurn); // guardamos el valor previo para poder deshacer
        largestHistory[history.size() * 2]     = board.largestGroup(1);
        largestHistory[history.size() * 2 + 1] = board.largestGroup(2);
        int color = currentPlayer();
        int punctuation = Math.max(1, board.largestGroup(currentPlayer()));
        for (int[] cell : cells) {
            board.setCell(cell[0], cell[1], currentPlayer());
        }
        int largest = board.calculateGroup(cells, color);
        board.updateLargest(color, largest);
        // si el grupo del jugador que acaba de mover supera ese record,
        // el rival podra colocar hasta 3 fichas, pero solo en su siguiente turno.
        // (recordBefore > 0 excluye la primerisima ficha de la partida: pasar
        //  de 0 a 1 no cuenta como "batir un record")
        int after = board.largestGroup(color);
        bonusNextTurn = turns > 1
                && after > punctuation
                && after >= board.largestGroup(3 - color);

        switchTurn();
        ++turns;
        history.add(cells);
    }

    public int currentPlayer(){
        return  currentPlayer;
    }

    void switchTurn(){
        currentPlayer = 3 - currentPlayer;
    }

    public int stonesAllowedThisTurn(){
        if(turns == 1) return 1;          // blanco abre la partida con 1 ficha
        return bonusNextTurn ? 3 : 2;     // normal: 1 o 2; con bonus: hasta 3
    }


    public boolean isGameOver(){
        return board.isFull();
    }

    public boolean canPlace(int row, int col){
        return board.isEmpty(row, col);
    }

    public int score(int color){
        // se muestra como minimo 1, aunque el jugador aun no haya colocado ficha
        return Math.max(1, board.largestGroup(color));
    }

    /** Color de una celda: 0 vacia, 1 blanco, 2 negro. */
    public int getColor(int row, int col){
        return board.getColor(row, col);
    }

    /** (row, col) de HexBoardView -> id de celda del modelo ("E5"). */
    public String idFromView(int row, int col){
        return board.idFromView(row, col);
    }

    /** id de celda del modelo ("E5") -> (row, col) de HexBoardView. */
    public int[] viewFromId(String id){
        return board.viewFromId(id);
    }

    public int winner(){
        board.calculateGroups();
        PriorityQueue<Integer> whiteTeam = new PriorityQueue<>(board.getWhiteTeam());
        PriorityQueue<Integer> blackTeam = new PriorityQueue<>(board.getBlackTeam());

        while(!whiteTeam.isEmpty() && !blackTeam.isEmpty()){
            int w = whiteTeam.peek();
            int b = blackTeam.peek();
            if(w != b) return w > b ? 1 : 2;

            whiteTeam.poll();
            blackTeam.poll();
        }
        if(whiteTeam.isEmpty() && !blackTeam.isEmpty()) return 2;
        else if(!whiteTeam.isEmpty()) return 1;
        return 0;
    }

    public void newGame(){
        board.reset();
        turns = 1;
        currentPlayer = 1;
        bonusNextTurn = false;
        history.clear();
        bonusHistory.clear();
    }

    public void undo(){
        if(canUndo()) {
            --turns;
            switchTurn();
            List<int[]> lastMove = history.getLast();
            history.removeLast();

            for(int[] cell : lastMove){
                board.setCell(cell[0], cell[1], 0);
            }
            board.setLargest(largestHistory[history.size() * 2],
                    largestHistory[history.size() * 2 + 1]);

            bonusNextTurn = bonusHistory.getLast();
            bonusHistory.removeLast();
        }
    }

    public boolean canUndo(){
        return !history.isEmpty();
    }

    public List<int[]> getEmptyCells(){
        return board.emptyCells();
    }
    /** Jugadas confirmadas hasta ahora, en orden. Cada elemento son las celdas de un turno. */
    public List<List<int[]>> getHistory(){
        return java.util.Collections.unmodifiableList(history);
    }

    long hash(){
        long hash = board.hash;
        if(currentPlayer == 2){
            hash ^= BoardGame.zobrist_side;
        }
        if(bonusNextTurn){
            hash ^= BoardGame.zobrist_bonus;
        }
        return hash;
    }
}
