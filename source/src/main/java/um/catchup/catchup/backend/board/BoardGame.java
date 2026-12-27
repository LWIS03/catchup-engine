package um.catchup.catchup.backend.board;
import java.util.*;

public class BoardGame {
    /// 1 ES BLANC
    /// 2 ES NEGRE
    private int[][] Board = new int[9][9];
    private int[][] groupBoard = new int[9][9];
    private int[]  groupSize = new int[61];
    private int groupCount = 0;
    private final int[] adjGroups = new int[6];

    private final int[][] cellGroups = new int[81][6];
    private final int[] cellGroupCount = new int[81];
    private final int[] touching = new int[61];

    private final int[][] groupTouchers = new int[61][61];
    private final int[] groupTouchersCount = new int[61];
    private final int[] hNeighbors = new int[61];
    private final int[] unionBuf = new int[18];
    private int unionCount;

    private final int[][] PositionsUp = {{-1, -1}, {-1, 0}, {0, -1}, {0, 1}, {1, 0}, {1, 1}};
    private final int[][] PositionsE = {{-1, -1}, {-1, 0}, {0, -1}, {0, 1}, {1, -1}, {1, 0}};
    private final int[][] PositionsDown = {{-1, 0}, {-1, 1}, {0, -1}, {0, 1}, {1, -1}, {1, 0}};
    private  PriorityQueue<Integer> whiteTeam = new PriorityQueue<>(Comparator.reverseOrder());
    private  PriorityQueue<Integer> blackTeam = new PriorityQueue<>(Comparator.reverseOrder());
    int cellsFilled = 0;
    long hash;

    //Transposition table part
    static final long[][] zobrist = new long[81][3];
    static long zobrist_side;
    static long zobrist_bonus;


    int largestWhite, largestBlack;
    private final int[] stack = new int[61];       // pila de casillas, codificadas row*9+col
    private final int[][] stamp = new int[9][9];   // marca de visitado
    private int stampGen = 0;

    // Distance from center
    final int[][] distanceMatrix = new int[9][9];

    // Libertades del grupo mas grande
    private final int[][]  libertyStamp = new int[9][9];
    private int libertyGen = 0;
    private int lastLiberties;



    BoardGame() {
        createBoard();
        iniZobrist();
        fillDistanceMatrix();
    }

    void fillDistanceMatrix(){
        int limit = 5;
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < 9; ++col) {
                if(col < limit){
                    int q = (row < 4) ? col - row : col - 4;
                    int r = row - 4;
                    distanceMatrix[row][col] = Math.max(Math.abs(q), Math.max(Math.abs(r), Math.abs(q + r)));
                }
            }
            if (row < 4) ++limit;
            else --limit;
        }

    }

    void iniZobrist(){
        Random random = new Random(10);
        for(int i = 0; i < 81; ++i){
            for (int j = 0; j < 3; ++j){
                zobrist[i][j] = random.nextLong();
            }
        }
        zobrist_side = random.nextLong();
        zobrist_bonus = random.nextLong();
    }

    int largestGroup(int color){
        return color == 1 ? largestWhite : largestBlack;
    }

    int centrality(int color){
        int total = 0;
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < 9; ++col) {
                if(Board[row][col] == color){
                    total += 4 - distanceMatrix[row][col];
                }
            }
        }
        return total;
    }

    private int floodLiberties(int startRow, int startCol, int color){
        int sp = 0;
        stack[sp++] = startRow * 9 + startCol;
        stamp[startRow][startCol] = stampGen;
        int count = 0;
        lastLiberties = 0;
        ++libertyGen;
        while (sp > 0) {
            int cell = stack[--sp];
            int row = cell / 9;
            int col = cell % 9;
            ++count;
            int[][] positions = (row > 4) ? PositionsDown : (row < 4) ? PositionsUp : PositionsE;
            for (int i = 0; i < 6; ++i) {
                int nRow = row + positions[i][0];
                int nCol = col + positions[i][1];
                if (nRow < 0 || nRow > 8 || nCol < 0 || nCol > 8) continue;
                int value = Board[nRow][nCol];
                if (value == 0) {
                    if (libertyStamp[nRow][nCol] != libertyGen) {   // vacia y aun no contada
                        libertyStamp[nRow][nCol] = libertyGen;
                        ++lastLiberties;
                    }
                } else if (value == color && stamp[nRow][nCol] != stampGen) {
                    stamp[nRow][nCol] = stampGen;
                    stack[sp++] = nRow * 9 + nCol;
                }
            }
        }
        return count;
    }

    int calculateGroup(List<int[]> placed, int color) {
        nextStamp();
        int best = 0;
        for (int[] seed : placed) {
            if (stamp[seed[0]][seed[1]] == stampGen) continue;  // ya la cubrio otra semilla
            int size = floodFill(seed[0], seed[1], color, -1);
            if (size > best) best = size;
        }
        return best;
    }

    private void nextStamp() {
        if (++stampGen == Integer.MAX_VALUE) {
            for (int[] fila : stamp) Arrays.fill(fila, 0);
            stampGen = 1;
        }
    }
    private int floodFill(int startRow, int startCol, int color,int groupNum) {
        int sp = 0;
        stack[sp++] = startRow * 9 + startCol;
        stamp[startRow][startCol] = stampGen;
        int count = 0;
          while (sp > 0) {
            int cell = stack[--sp];
            int row = cell / 9;
            int col = cell % 9;
            ++count;
            if(groupNum != -1){
                groupBoard[row][col] = groupNum;
            }
            int[][] positions = (row > 4) ? PositionsDown : (row < 4) ? PositionsUp : PositionsE;
            for (int i = 0; i < 6; ++i) {
                int nRow = row + positions[i][0];
                int nCol = col + positions[i][1];
                if (nRow < 0 || nRow > 8 || nCol < 0 || nCol > 8) continue;
                if (Board[nRow][nCol] != color) continue;
                if (stamp[nRow][nCol] == stampGen) continue;
                stamp[nRow][nCol] = stampGen;
                stack[sp++] = nRow * 9 + nCol;
            }
        }
          return count;
    }

    void calculateGroups() {
        boolean[][] visited = new boolean[9][9];
        PriorityQueue<Integer> whiteTeam = new PriorityQueue<Integer>(Comparator.reverseOrder());
        PriorityQueue<Integer> blackTeam = new PriorityQueue<Integer>(Comparator.reverseOrder());

        int limit = 5;
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < limit; ++col) {
                int value = Board[row][col];
                if(value != 0 && !visited[row][col]){
                    int color = value;
                    int count = 0;
                    Queue<int[]> q = new LinkedList<>();
                    visited[row][col] = true;
                    q.add(new int[] {row, col});
                    while(!q.isEmpty()){
                        ++count;
                        int[] current = q.poll();
                        for(int i = 0;i < PositionsUp.length; ++i){
                            int[] state = getState(current[0], current[1], i);
                            int nRow = state[0];
                            int nCol = state[1];
                            if(nRow >= 0 && nRow < 9 && nCol >= 0 && nCol < 9
                                && Board[nRow][nCol] != -1 && !visited[nRow][nCol]){
                                if(Board[nRow][nCol] == color){
                                    visited[nRow][nCol] = true;
                                    q.add(new int[]{nRow, nCol});
                                }
                            }
                        }
                    }
                    if(color == 1) whiteTeam.add(count);
                    else blackTeam.add(count);
                }
                else {
                    visited[row][col] = true;
                }
            }
            if (row < 4) ++limit;
            else --limit;
        }
        restoreGroups(whiteTeam, blackTeam);
    }

    public void restoreGroups(PriorityQueue<Integer> whiteTeam, PriorityQueue<Integer> blackTeam){
        this.blackTeam = blackTeam;
        this.whiteTeam = whiteTeam;
    }
    /// This creates the data structure
    /// Where the first state is A1 i el ultimo I5
    void createBoard() {
        cellsFilled = 0;
        hash = 0;
        int limit = 5;
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < 9; ++col) {
                if(col < limit)Board[row][col] = 0;
                else Board[row][col] = -1;
            }
            if (row < 4) ++limit;
            else --limit;
        }
    }

    private int[] getState(int row, int col, int i) {
        int[][] Positions;

        if (row > 4) Positions = PositionsDown;
        else if (row < 4) Positions = PositionsUp;
        else Positions = PositionsE;

        row +=  Positions[i][0];
        col +=  Positions[i][1];

        return new int[]{row, col};
    }

    /*
    /// Prints the board to check it was created correctly
    void printBoard(){
        System.out.println("Board size = " + Board.size());
        for(Map.Entry<String, Integer> entry : Board.entrySet()){
            System.out.println(entry.getKey() + " -> " + entry.getValue());
        }
    }

    public static void main(String[] args){
        BoardGame game = new BoardGame();
        game.printBoard();
    }
    */
    PriorityQueue<Integer> getWhiteTeam(){
        return whiteTeam;
    }

    PriorityQueue<Integer> getBlackTeam(){
        return blackTeam;
    }

    void updateLargest(int color, int groupSize) {
        if (color == 1) { if (groupSize > largestWhite) largestWhite = groupSize; }
        else            { if (groupSize > largestBlack) largestBlack = groupSize; }
    }

    void setLargest(int white, int black) {
        largestWhite = white;
        largestBlack = black;
    }

    // obte el color de la casella
    int getColor(int row, int col) {
        return Board[row][col];
    }

    // afageix un color a la casella (nomes si esta buida); color 0 buida la casella sempre
    boolean setCell(int row, int col, int color) {
        if (Board[row][col] == -1) return false;
        if (color == 0 || isEmpty(row, col)) {
            int pastcolor = getColor(row, col);
            boolean wasEmpty = Board[row][col] == 0;
            Board[row][col] = color;
            int index = row*9 + col;
            if (wasEmpty && color != 0){
                ++cellsFilled;
                hash ^= zobrist[index][color];
            }
            else if (!wasEmpty && color == 0) {
                --cellsFilled;
                hash ^= zobrist[index][pastcolor];
            }
            return true;
        }
        return false;
    }

    // retorna si la casella esta buida
    boolean isEmpty(int row, int col) {
        if(Board[row][col] != -1) return Board[row][col] == 0;
        return false;
    }

    // retorna si tot el tablero esta ple o no
    boolean isFull() {
        return cellsFilled == 61;
    }

    List<int[]> emptyCells() {
        List<int[]> emptyCells = new ArrayList<>();
        int limit = 5;
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < limit; ++col) {
                if(Board[row][col] == 0) emptyCells.add(new int[]{row, col});
            }
            if (row < 4) ++limit;
            else --limit;
        }
        return emptyCells;
    }

    void reset(){
        createBoard();
        whiteTeam.clear();
        blackTeam.clear();
        largestBlack = 0;
        largestWhite = 0;
    }

    // (row, col) de HexBoardView -> "E5"
    // fila UI  -> letra de columna del modelo (row=0 -> 'A', row=1 -> 'B', ...)
    // col UI   -> numero - 1                  (col=0 -> "1", col=1 -> "2", ...)
    String idFromView(int row, int col) {
        char letter = (char) ('A' + row);
        int number = col + 1;
        return "" + letter + number;
    }

    // "E5" -> (row, col) de HexBoardView
    public  int[] viewFromId(String id) {
        int row = id.charAt(0) - 'A';
        int col = Integer.parseInt(id.substring(1)) - 1;
        return new int[]{row, col};
    }

    public boolean cellContigous(int row, int col){
        int[][] neighbours = (row > 4) ? PositionsDown : (row < 4) ? PositionsUp : PositionsE;
        for(int i = 0; i < 6; ++i){
            int newRow = row + neighbours[i][0];
            int newColumn = col + neighbours[i][1];
            if (newRow >= 0 && newRow <= 8 && newColumn >= 0 && newColumn <= 8) {
                int color = getColor(newRow, newColumn);
                if (color == 1 || color == 2) return true;
            }

        }
        return false;
    }

    void labelGroups(int color){
        int limit = 5;
        groupCount = 0;
        nextStamp();
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < limit; ++col) {
                if(Board[row][col] == color &&  stamp[row][col] != stampGen){
                   int size = floodFill(row, col, color, groupCount);
                   groupSize[groupCount] = size;
                   ++groupCount;
                }
            }
            if (row < 4) ++limit;
            else --limit;
        }
    }


    int adjacentGroups(int row, int col, int color){
        int seen = 0;
        int[][] neighbours = (row > 4) ? PositionsDown : (row < 4) ? PositionsUp : PositionsE;
        for(int i = 0; i < 6; ++i){
            int nRow = row + neighbours[i][0];
            int nCol = col + neighbours[i][1];
            if (nRow < 0 || nRow > 8 || nCol < 0 || nCol > 8) continue;
            if (Board[nRow][nCol] != color) continue;
            int group = groupBoard[nRow][nCol];
            boolean repeated = false;
            for(int j = 0; j < seen; ++j){
                if(adjGroups[j] == group){
                    repeated = true;
                    break; }
            }
            if(!repeated){ adjGroups[seen++] = group;}
        }
        return seen;
    }

    int biggestGroup1(int color){
        labelGroups(color);
        int best = largestGroup(color);
        int limit = 5;
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < limit; ++col) {
                if(Board[row][col] != 0) continue;
                int seen = adjacentGroups(row, col, color);
                int size = 1;
                for(int j = 0; j < seen; ++j) size += groupSize[adjGroups[j]];
                if(size > best) best = size;
            }
            if (row < 4) ++limit;
            else --limit;
        }
        return best;
    }

    private int unionSize(int a, int b){
        int sum = 0;
        for(int i = 0; i < cellGroupCount[a]; ++i) sum += groupSize[cellGroups[a][i]];
        for(int j = 0; j < cellGroupCount[b]; ++j){
            int group = cellGroups[b][j];
            boolean repeated = false;
            for(int i = 0; i < cellGroupCount[a]; ++i){
                if(cellGroups[a][i] == group){ repeated = true; break; }
            }
            if(!repeated) sum += groupSize[group];
        }
        return sum;
    }

    private boolean shareGroup(int a, int b){
        for(int i = 0; i < cellGroupCount[a]; ++i){
            for(int j = 0; j < cellGroupCount[b]; ++j){
                if(cellGroups[a][i] == cellGroups[b][j]) return true;
            }
        }
        return false;
    }

    int biggestGroup2(int color){
        labelGroups(color);
        int best = largestGroup(color);
        int nTouching = 0;

        // 1a pasada: que grupos toca cada vacia, y el mejor con una sola ficha
        int limit = 5;
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < limit; ++col) {
                if(Board[row][col] != 0) continue;
                int cell = row * 9 + col;
                int seen = adjacentGroups(row, col, color);
                cellGroupCount[cell] = seen;
                int size = 1;
                for(int j = 0; j < seen; ++j){
                    cellGroups[cell][j] = adjGroups[j];
                    size += groupSize[adjGroups[j]];
                }
                if(size > best) best = size;
                if(seen > 0) touching[nTouching++] = cell;
            }
            if (row < 4) ++limit;
            else --limit;
        }

        // 2a pasada: parejas de vacias vecinas entre si
        limit = 5;
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < limit; ++col) {
                if(Board[row][col] != 0) continue;
                int a = row * 9 + col;
                int[][] neighbours = (row > 4) ? PositionsDown : (row < 4) ? PositionsUp : PositionsE;
                for(int i = 0; i < 6; ++i){
                    int nRow = row + neighbours[i][0];
                    int nCol = col + neighbours[i][1];
                    if (nRow < 0 || nRow > 8 || nCol < 0 || nCol > 8) continue;
                    if (Board[nRow][nCol] != 0) continue;
                    int size = 2 + unionSize(a, nRow * 9 + nCol);
                    if(size > best) best = size;
                }
            }
            if (row < 4) ++limit;
            else --limit;
        }

        // 3a pasada: parejas que no son vecinas pero tocan un mismo grupo
        for(int i = 0; i < nTouching; ++i){
            for(int j = i + 1; j < nTouching; ++j){
                int a = touching[i], b = touching[j];
                if(!shareGroup(a, b)) continue;
                int size = 2 + unionSize(a, b);
                if(size > best) best = size;
            }
        }
        return best;
    }

    private int addGroups(int cell){
        int sum = 0;
        for(int i = 0; i < cellGroupCount[cell]; ++i){
            int group = cellGroups[cell][i];
            boolean repeated = false;
            for(int j = 0; j < unionCount; ++j){
                if(unionBuf[j] == group){ repeated = true; break; }
            }
            if(!repeated){
                unionBuf[unionCount++] = group;
                sum += groupSize[group];
            }
        }
        return sum;
    }

    int biggestGroup3(int color){
        int best = biggestGroup2(color);   // de paso deja hechos labelGroups y cellGroups/cellGroupCount

        for(int g = 0; g < groupCount; ++g) groupTouchersCount[g] = 0;
        int limit = 5;
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < limit; ++col) {
                if(Board[row][col] != 0) continue;
                int cell = row * 9 + col;
                for(int i = 0; i < cellGroupCount[cell]; ++i){
                    int group = cellGroups[cell][i];
                    groupTouchers[group][groupTouchersCount[group]++] = cell;
                }
            }
            if (row < 4) ++limit;
            else --limit;
        }

        // cada trio conectado tiene una casilla "central" unida a las otr
        limit = 5;
        for (int row = 0; row < 9; ++row) {
            for (int col = 0; col < limit; ++col) {
                if(Board[row][col] != 0) continue;
                int x = row * 9 + col;

                // casillas que se unen con x: vacias vecinas + vacias que tocan alguno de sus grupos
                nextStamp();
                stamp[row][col] = stampGen;   // x no cuenta como vecina de si misma
                int n = 0;
                int[][] neighbours = (row > 4) ? PositionsDown : (row < 4) ? PositionsUp : PositionsE;
                for(int i = 0; i < 6; ++i){
                    int nRow = row + neighbours[i][0];
                    int nCol = col + neighbours[i][1];
                    if (nRow < 0 || nRow > 8 || nCol < 0 || nCol > 8) continue;
                    if (Board[nRow][nCol] != 0 || stamp[nRow][nCol] == stampGen) continue;
                    stamp[nRow][nCol] = stampGen;
                    hNeighbors[n++] = nRow * 9 + nCol;
                }
                for(int i = 0; i < cellGroupCount[x]; ++i){
                    int group = cellGroups[x][i];
                    for(int j = 0; j < groupTouchersCount[group]; ++j){
                        int t = groupTouchers[group][j];
                        if (stamp[t / 9][t % 9] == stampGen) continue;
                        stamp[t / 9][t % 9] = stampGen;
                        hNeighbors[n++] = t;
                    }
                }

                // trios: x en el centro y dos de sus casillas unibles
                for(int i = 0; i < n; ++i){
                    for(int j = i + 1; j < n; ++j){
                        unionCount = 0;
                        int size = 3 + addGroups(x) + addGroups(hNeighbors[i]) + addGroups(hNeighbors[j]);
                        if(size > best) best = size;
                    }
                }
            }
            if (row < 4) ++limit;
            else --limit;
        }
        return best;
    }

    int biggestGroup(int color, int stones){
        if(stones == 1) return biggestGroup1(color);
        if(stones == 2) return biggestGroup2(color);
        return biggestGroup3(color);
    }

    int libertiesOfLargest(int color){
        int target = largestGroup(color);
        if(target == 0) return 0;
        nextStamp();
        int best = 0;
        for(int row = 0; row < 9; ++row){
            for(int col = 0; col < 9; ++col){
                if(Board[row][col] != color || stamp[row][col] == stampGen) continue;
                int size = floodLiberties(row, col, color);
                if(size == target && lastLiberties > best) best = lastLiberties;
            }
        }
        return best;
    }


}