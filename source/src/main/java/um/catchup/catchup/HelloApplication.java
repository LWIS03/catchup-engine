package um.catchup.catchup;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.stage.Stage;
import um.catchup.catchup.backend.board.Game;
import um.catchup.catchup.backend.board.NetworkPeer;
import um.catchup.catchup.backend.board.RemoteAI;

import java.io.IOException;

public class HelloApplication extends Application {

    private Stage stage;

    @Override
    public void start(Stage stage) throws IOException {
        this.stage = stage;
        stage.setTitle("Catch-Up");
        showSetup();
        stage.show();
    }

    /** First screen: choose who plays each colour before starting. */
    private void showSetup() throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(HelloApplication.class.getResource("setup-view.fxml"));
        Scene scene = new Scene(fxmlLoader.load());

        SetupController setup = fxmlLoader.getController();
        setup.setOnStart((whiteIsAi, blackIsAi, minutes) -> {
            try {
                showBoard(whiteIsAi, blackIsAi, minutes);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });

        // the "Network game..." button has no handler in SetupController: it is wired here
        ((Button) scene.lookup("#networkButton")).setOnAction(e -> {
            try {
                showNetworkSetup();
            } catch (IOException ex) {
                throw new RuntimeException(ex);
            }
        });

        setScene(scene);
    }

    /** Host / join screen for playing against another computer. */
    private void showNetworkSetup() throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(HelloApplication.class.getResource("network-view.fxml"));
        Scene scene = new Scene(fxmlLoader.load());

        NetworkSetupController network = fxmlLoader.getController();
        network.setOnBack(() -> {
            try {
                showSetup();
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        network.setOnConnected((peer, localColor, minutes, localIsAi) -> {
            try {
                showNetworkBoard(peer, localColor, minutes, localIsAi);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });

        setScene(scene);
    }

    /** The board for a network game: my colour is played by me (or my AI), the other by the remote player. */
    private void showNetworkBoard(NetworkPeer peer, int localColor, int minutes, boolean localIsAi) throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(HelloApplication.class.getResource("board-view.fxml"));
        Scene scene = new Scene(fxmlLoader.load());

        int remoteColor = 3 - localColor;
        Game game = new Game();
        BoardController ui = fxmlLoader.getController();
        ui.setGame(game);
        ui.setAiTimeMinutes(minutes);
        ui.setAiPlayers(localColor == 1 && localIsAi, localColor == 2 && localIsAi);
        ui.setRemoteEngine(remoteColor, new RemoteAI(remoteColor, peer));
        // every move played here goes to the other computer, except the ones that came from it
        ui.setOnMovePlayed(move -> {
            int mover = 3 - game.currentPlayer();   // play() has already passed the turn
            if (mover == localColor) peer.sendMove(game, move);
        });
        ui.setOnGoBack(() -> {
            try {
                peer.close();
                showSetup();
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        ui.startGame();

        setScene(scene);
    }

    /** The game itself, with the choices from {@link #showSetup()} applied. */
    private void showBoard(boolean whiteIsAi, boolean blackIsAi, int aiMinutes) throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(HelloApplication.class.getResource("board-view.fxml"));
        Scene scene = new Scene(fxmlLoader.load());

        BoardController ui = fxmlLoader.getController();
        ui.setGame(new Game());
        ui.setAiTimeMinutes(aiMinutes);
        ui.setAiPlayers(whiteIsAi, blackIsAi);
        ui.setOnGoBack(() -> {
            try {
                showSetup();
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        ui.startGame();

        setScene(scene);
    }

    /** Each screen sizes the window to fit its content, like a classic dialog. */
    private void setScene(Scene scene) {
        stage.setScene(scene);
        if (!stage.isMaximized()) {
            stage.sizeToScene();
            stage.centerOnScreen();
        }
    }
}
