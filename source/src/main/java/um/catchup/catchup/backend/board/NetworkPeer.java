package um.catchup.catchup.backend.board;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Conexion TCP con el otro ordenador. Protocolo de texto, una linea por jugada:
 * {@code MOVE E5 F6} (1 a 3 ids de celda, los mismos que {@link Game#idFromView}).
 */
public class NetworkPeer implements Closeable {
    private final Socket socket;
    private final BufferedReader in;
    private final PrintWriter out;

    private NetworkPeer(Socket socket) throws IOException {
        this.socket = socket;
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
    }

    /** Espera (bloqueando) a que el otro ordenador se conecte a este puerto. */
    public static NetworkPeer host(int port) throws IOException {
        try (ServerSocket server = new ServerSocket(port)) {
            return new NetworkPeer(server.accept());
        }
    }

    /** Espera (bloqueando) a un rival en un ServerSocket que ya existe; asi quien lo creo puede cancelarlo cerrandolo. */
    public static NetworkPeer accept(ServerSocket server) throws IOException {
        return new NetworkPeer(server.accept());
    }

    /** Se conecta al ordenador que esta haciendo de host (5 s de margen). */
    public static NetworkPeer connect(String ip, int port) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(ip, port), 5000);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
        return new NetworkPeer(socket);
    }

    /** El host avisa al cliente de los minutos por bando para que los dos relojes coincidan. */
    public void sendStart(int minutes) {
        out.println("START " + minutes);
    }

    public int readStart() throws IOException {
        String line = in.readLine();
        if (line == null) throw new IOException("El host ha cerrado la conexion");
        String[] parts = line.trim().split("\\s+");
        if (parts.length != 2 || !parts[0].equals("START")) throw new IOException("Mensaje no valido: " + line);
        try {
            return Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new IOException("Mensaje no valido: " + line);
        }
    }

    /**
     * Direcciones IPv4 de este ordenador en la red local (las que hay que decirle al otro jugador),
     * separadas por " o " si hay varias (adaptadores virtuales, VPN...), o null si no hay ninguna.
     */
    public static String localAddress() {
        List<String> found = new ArrayList<>();
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback()) continue;
                for (InetAddress addr : Collections.list(nic.getInetAddresses())) {
                    if (addr instanceof Inet4Address && !addr.isLinkLocalAddress()
                            && !addr.isAnyLocalAddress() && !addr.isMulticastAddress()) {
                        found.add(addr.getHostAddress());
                    }
                }
            }
        } catch (SocketException ignored) { }
        return found.isEmpty() ? null : String.join(" o ", found);
    }

    public void sendMove(Game game, List<int[]> cells) {
        StringBuilder line = new StringBuilder("MOVE");
        for (int[] cell : cells) {
            line.append(' ').append(game.idFromView(cell[0], cell[1]));
        }
        out.println(line);   // autoflush activado
    }

    /** Bloquea hasta recibir la jugada del rival. Lanza IOException si se desconecta o el mensaje es invalido. */
    public List<int[]> readMove(Game game) throws IOException {
        String line = in.readLine();
        if (line == null) throw new IOException("El rival se ha desconectado");

        String[] parts = line.trim().split("\\s+");
        if (parts.length < 2 || !parts[0].equals("MOVE")) {
            throw new IOException("Mensaje no valido: " + line);
        }
        List<int[]> cells = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            int[] cell;
            try {
                cell = game.viewFromId(parts[i]);
            } catch (RuntimeException e) {
                throw new IOException("Celda no valida: " + parts[i]);
            }
            if (cell == null) throw new IOException("Celda no valida: " + parts[i]);
            cells.add(cell);
        }
        return cells;
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
