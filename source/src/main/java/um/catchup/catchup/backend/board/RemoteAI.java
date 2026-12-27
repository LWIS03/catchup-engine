package um.catchup.catchup.backend.board;

import java.io.IOException;
import java.util.List;

/**
 * Un "motor" que no calcula nada: su jugada es la que llega por red del otro ordenador.
 * Se coloca en el hueco de la IA del bando rival, asi el tablero lo trata como a cualquier IA
 * (hilo aparte, indicador de "pensando"...). El tiempo que tarda el rival se apunta en su reloj.
 */
public class RemoteAI extends CatchUpAI {
    private final NetworkPeer peer;

    public RemoteAI(int color, NetworkPeer peer) {
        super(color);
        this.peer = peer;
    }

    @Override
    public List<int[]> bestMoveTime(Game game) {
        long t0 = System.nanoTime();
        try {
            List<int[]> move = peer.readMove(game);
            if (!isLegal(game, move)) throw new IOException("El rival ha enviado una jugada ilegal");
            return move;
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        } finally {
            spentNanos += System.nanoTime() - t0;
        }
    }

    /** Game.play ignora las jugadas ilegales sin avisar; aqui se comprueba antes para no quedarse esperando. */
    private static boolean isLegal(Game game, List<int[]> move) {
        if (move.isEmpty() || move.size() > game.stonesAllowedThisTurn()) return false;
        try {
            for (int i = 0; i < move.size(); i++) {
                if (!game.canPlace(move.get(i)[0], move.get(i)[1])) return false;
                for (int j = 0; j < i; j++) {
                    if (move.get(i)[0] == move.get(j)[0] && move.get(i)[1] == move.get(j)[1]) return false;
                }
            }
        } catch (RuntimeException e) {   // celda fuera del tablero
            return false;
        }
        return true;
    }
}
