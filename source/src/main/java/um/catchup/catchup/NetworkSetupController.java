package um.catchup.catchup;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import um.catchup.catchup.backend.board.NetworkPeer;

import java.io.IOException;
import java.net.ServerSocket;

/**
 * Controller for {@code network-view.fxml}. One player hosts (White) and shows the address to tell
 * the other; the other types it and joins (Black). Once connected it reports through
 * {@link #setOnConnected}.
 */
public class NetworkSetupController {

    static final int PORT = 5000;
    private static final int MIN_MINUTES = 1;
    private static final int MAX_MINUTES = 30;

    @FXML private RadioButton aiRadio;
    @FXML private Label minutesLabel;
    @FXML private Button hostButton;
    @FXML private Button joinButton;
    @FXML private TextField addressField;
    @FXML private Label hostInfoLabel;
    @FXML private Label statusLabel;

    private int minutes = 10;
    private ServerSocket server;     // not null while waiting for a rival
    private boolean joining = false;
    private ConnectedListener onConnected = (peer, color, minutes, ai) -> { };
    private Runnable onBack = () -> { };

    @FXML
    private void initialize() {
        minutesLabel.setText(String.valueOf(minutes));
    }

    public void setOnConnected(ConnectedListener listener) {
        this.onConnected = listener;
    }

    public void setOnBack(Runnable action) {
        this.onBack = action;
    }

    @FXML
    private void onMinutesUp() {
        minutes = Math.min(MAX_MINUTES, minutes + 1);
        minutesLabel.setText(String.valueOf(minutes));
    }

    @FXML
    private void onMinutesDown() {
        minutes = Math.max(MIN_MINUTES, minutes - 1);
        minutesLabel.setText(String.valueOf(minutes));
    }

    @FXML
    private void onBack() {
        stopHosting();
        onBack.run();
    }

    // ------------------------------------------------------------------
    // Host
    // ------------------------------------------------------------------

    @FXML
    private void onHost() {
        if (server != null) {              // the button is "Cancel" while waiting
            stopHosting();
            return;
        }
        if (joining) return;

        ServerSocket socket;
        try {
            socket = new ServerSocket(PORT);
        } catch (IOException e) {
            showStatus("Could not open port " + PORT + ": " + e.getMessage());
            return;
        }
        server = socket;

        String ip = NetworkPeer.localAddress();
        hostInfoLabel.setText("Tell the other player this address: " + (ip != null ? ip : "(not found, are you on the Wi-Fi?)")
                + "\nWaiting for them to join...");
        hostInfoLabel.setManaged(true);
        hostInfoLabel.setVisible(true);
        hostInfoLabel.getScene().getWindow().sizeToScene();
        hostButton.setText("Cancel");
        joinButton.setDisable(true);
        hideStatus();

        int chosenMinutes = minutes;
        boolean localIsAi = aiRadio.isSelected();
        Thread thread = new Thread(() -> {
            try {
                NetworkPeer peer = NetworkPeer.accept(socket);
                peer.sendStart(chosenMinutes);
                Platform.runLater(() -> {
                    stopHosting();
                    onConnected.onConnected(peer, 1, chosenMinutes, localIsAi);
                });
            } catch (IOException e) {
                Platform.runLater(() -> {
                    if (server == socket) {    // not a cancel made by the user
                        stopHosting();
                        showStatus("Connection failed: " + e.getMessage());
                    }
                });
            }
        }, "catchup-host-thread");
        thread.setDaemon(true);
        thread.start();
    }

    private void stopHosting() {
        if (server != null) {
            try {
                server.close();
            } catch (IOException ignored) { }
            server = null;
        }
        hostInfoLabel.setManaged(false);
        hostInfoLabel.setVisible(false);
        hostButton.setText("Host a game");
        joinButton.setDisable(false);
    }

    // ------------------------------------------------------------------
    // Join
    // ------------------------------------------------------------------

    @FXML
    private void onJoin() {
        if (joining || server != null) return;

        String address = addressField.getText().trim();
        if (address.isEmpty()) {
            showStatus("Type the address the host is showing.");
            return;
        }

        joining = true;
        joinButton.setDisable(true);
        hostButton.setDisable(true);
        showStatus("Connecting to " + address + "...");

        boolean localIsAi = aiRadio.isSelected();
        Thread thread = new Thread(() -> {
            try {
                NetworkPeer peer = NetworkPeer.connect(address, PORT);
                int hostMinutes = peer.readStart();
                Platform.runLater(() -> {
                    finishJoining();
                    onConnected.onConnected(peer, 2, hostMinutes, localIsAi);
                });
            } catch (IOException e) {
                Platform.runLater(() -> {
                    finishJoining();
                    showStatus("Could not connect: " + e.getMessage()
                            + "\nIs the host waiting, and are both on the same Wi-Fi?");
                });
            }
        }, "catchup-join-thread");
        thread.setDaemon(true);
        thread.start();
    }

    private void finishJoining() {
        joining = false;
        joinButton.setDisable(false);
        hostButton.setDisable(false);
        hideStatus();
    }

    private void showStatus(String text) {
        statusLabel.setText(text);
        statusLabel.setManaged(true);
        statusLabel.setVisible(true);
        statusLabel.getScene().getWindow().sizeToScene();
    }

    private void hideStatus() {
        statusLabel.setManaged(false);
        statusLabel.setVisible(false);
    }

    public interface ConnectedListener {
        /** {@code localColor}: 1 (host, White) or 2 (guest, Black). {@code minutes}: AI time per side. */
        void onConnected(NetworkPeer peer, int localColor, int minutes, boolean localIsAi);
    }
}
