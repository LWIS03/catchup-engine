package um.catchup.catchup.backend.board;

import java.util.Arrays;

public class TranspositionTable {

    static final int size = 1 << 20;
    static final int mask = size - 1;
    static final int empty = 0;
    static final int exact = 1;
    static final int atLeast = 2;
    static final int atMost = 3;

    final long[] keys;
    final int[] values;
    final int[] depths;
    final int[] flags;
    final int[] moves;


    public TranspositionTable() {
        this.keys = new long[size];
        this.values = new int[size];
        this.depths = new int[size];
        this.flags = new int[size];
        this.moves = new int[size];
    }

    int keysInt(long key){
        return (int) (key & mask);
    }

    void save(long key, int value, int depth, int type, int bestMove){
        int page = keysInt(key);
        if(flags[page] == empty || key != keys[page] || depth >= depths[page]){
            keys[page] = key;
            depths[page] = depth;
            moves[page] = bestMove;
            values[page] = value;
            flags[page] =  type;
        }
    }

    int probe(long key){
         int page = keysInt(key);
         if(flags[page] != empty && keys[page] == key) return page;
         return -1;
    }

    int getValue(int page){return values[page];}
    int getDepth(int page){return depths[page];}
    int getFlag(int page){return flags[page];}
    int getBestMove(int page){return moves[page];}

    void clear(){
        Arrays.fill(flags, empty);
    }


}
