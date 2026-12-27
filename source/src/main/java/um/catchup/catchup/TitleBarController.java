package um.catchup.catchup;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.stage.Stage;

/**
 * Controller for {@code title-bar.fxml}: the retro title bar drawn inside the
 * window. Its three buttons act on the real stage (minimise, maximise, close).
 */
public class TitleBarController {

    @FXML
    private void onMinimize(ActionEvent e) {
        stageOf(e).setIconified(true);
    }

    @FXML
    private void onMaximize(ActionEvent e) {
        Stage stage = stageOf(e);
        stage.setMaximized(!stage.isMaximized());
    }

    @FXML
    private void onClose(ActionEvent e) {
        stageOf(e).close();
    }

    private static Stage stageOf(ActionEvent e) {
        return (Stage) ((Node) e.getSource()).getScene().getWindow();
    }
}
