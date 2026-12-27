package um.catchup.catchup;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;

/**
 * Controller for {@code setup-view.fxml}. Lets the user choose, for each
 * colour, whether a human or the AI plays it, plus the thinking time each AI
 * side gets for the whole game, and reports the choice through
 * {@link #setOnStart} when "Play" is pressed.
 */
public class SetupController {

    private static final int MIN_MINUTES = 1;
    private static final int MAX_MINUTES = 30;
    private static final int DEFAULT_MINUTES = 10;

    @FXML private RadioButton whiteAiRadio;
    @FXML private RadioButton blackAiRadio;
    @FXML private Label minutesLabel;

    private int minutes = DEFAULT_MINUTES;
    private StartListener onStart = (whiteIsAi, blackIsAi, minutes) -> { };

    @FXML
    private void initialize() {
        refreshMinutes();
    }

    /** Callback with the chosen options when "Play" is pressed. */
    public void setOnStart(StartListener onStart) {
        this.onStart = (onStart != null) ? onStart : (whiteIsAi, blackIsAi, minutes) -> { };
    }

    @FXML
    private void onMinutesUp() {
        minutes = Math.min(MAX_MINUTES, minutes + 1);
        refreshMinutes();
    }

    @FXML
    private void onMinutesDown() {
        minutes = Math.max(MIN_MINUTES, minutes - 1);
        refreshMinutes();
    }

    private void refreshMinutes() {
        minutesLabel.setText(String.valueOf(minutes));
    }

    @FXML
    private void onPlay() {
        onStart.onStart(whiteAiRadio.isSelected(), blackAiRadio.isSelected(), minutes);
    }

    public interface StartListener {
        /** {@code minutes}: thinking time each AI side has for the whole game. */
        void onStart(boolean whiteIsAi, boolean blackIsAi, int minutes);
    }
}
