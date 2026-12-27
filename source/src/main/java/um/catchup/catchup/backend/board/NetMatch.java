package um.catchup.catchup.backend.board;

import java.io.IOException;
import java.util.List;

/**
 * Partida por red entre dos IAs, sin interfaz. El host juega con blancas (abre la partida)
 * y el cliente con negras.
 *
 * <pre>
 *   host:     NetMatch host [puerto] [minutos]
 *   cliente:  NetMatch connect IP_DEL_HOST [puerto] [minutos]
 * </pre>
 * Puerto por defecto 5000, tiempo por defecto 10 minutos por bando.
 */
public class NetMatch {

    public static void main(String[] args) throws IOException {
        if (args.length < 1) usage();

        boolean host = args[0].equals("host");
        int next = 1;
        String ip = null;
        if (!host) {
            if (args.length < 2) usage();
            ip = args[1];
            next = 2;
        }
        int port = args.length > next ? Integer.parseInt(args[next]) : 5000;
        double minutes = args.length > next + 1 ? Double.parseDouble(args[next + 1]) : 10;

        int myColor = host ? 1 : 2;
        Game game = new Game();
        CatchUpAI ai = new CatchUpAI(myColor);
        ai.setTotalMs((long) (minutes * 60_000));

        System.out.println(host ? "Esperando al rival en el puerto " + port + "..."
                                : "Conectando con " + ip + ":" + port + "...");
        try (NetworkPeer peer = host ? NetworkPeer.host(port) : NetworkPeer.connect(ip, port)) {
            System.out.println("Conectado. Juego con " + (myColor == 1 ? "blancas" : "negras") + ".");

            while (!game.isGameOver()) {
                List<int[]> move;
                if (game.currentPlayer() == myColor) {
                    move = ai.bestMoveTime(game);
                    apply(game, move);
                    peer.sendMove(game, move);
                    System.out.println("Yo:    " + show(game, move) + "  (me quedan " + ai.remainingMs() / 1000 + " s)");
                } else {
                    move = peer.readMove(game);
                    apply(game, move);
                    System.out.println("Rival: " + show(game, move));
                }
            }
        }

        int winner = game.winner();
        System.out.println("Fin. Blancas " + game.score(1) + " - Negras " + game.score(2)
                + (winner == 0 ? "" : " -> gana " + (winner == 1 ? "blanco" : "negro"))
                + (winner == myColor ? " (yo)" : ""));
    }

    /** Juega la jugada y comprueba que el modelo la ha aceptado (play() ignora las ilegales sin avisar). */
    private static void apply(Game game, List<int[]> move) throws IOException {
        int before = game.getHistory().size();
        game.play(move);
        if (game.getHistory().size() == before) {
            throw new IOException("Jugada ilegal: " + show(game, move));
        }
    }

    private static String show(Game game, List<int[]> move) {
        StringBuilder sb = new StringBuilder();
        for (int[] c : move) sb.append(game.idFromView(c[0], c[1])).append(' ');
        return sb.toString().trim();
    }

    private static void usage() {
        System.out.println("Uso:\n  host:    NetMatch host [puerto] [minutos]\n  cliente: NetMatch connect IP [puerto] [minutos]");
        System.exit(1);
    }
}
