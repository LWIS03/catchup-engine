package um.catchup.catchup;

import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/**
 * Three red seven-segment digits, like the counters in the corners of the
 * classic Minesweeper window. Shows any value in {@code 0..999}.
 */
public class SevenSegmentDisplay extends HBox {

    private static final Color ON  = Color.web("#ff0000");
    private static final Color OFF = Color.web("#3c0000");
    private static final int DIGITS = 3;

    /** Lit segments per digit, using the usual a..g naming (a top, going clockwise, g middle). */
    private static final String[] SEGMENTS = {
            "abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "abcdfg"
    };

    /** {x, y, width, height} of segments a..g inside a 13x23 digit cell. */
    private static final double[][] SEGMENT_RECTS = {
            {2, 0, 9, 3},   // a
            {10, 2, 3, 9},  // b
            {10, 12, 3, 9}, // c
            {2, 20, 9, 3},  // d
            {0, 12, 3, 9},  // e
            {0, 2, 3, 9},   // f
            {2, 10, 9, 3},  // g
    };

    private final Rectangle[][] segments = new Rectangle[DIGITS][7];

    public SevenSegmentDisplay() {
        setSpacing(2);
        getStyleClass().add("led-box");
        for (int d = 0; d < DIGITS; d++) {
            Pane digit = new Pane();
            digit.setMinSize(13, 23);
            digit.setPrefSize(13, 23);
            digit.setMaxSize(13, 23);
            for (int s = 0; s < 7; s++) {
                double[] r = SEGMENT_RECTS[s];
                Rectangle rect = new Rectangle(r[0], r[1], r[2], r[3]);
                segments[d][s] = rect;
                digit.getChildren().add(rect);
            }
            getChildren().add(digit);
        }
        setValue(0);
    }

    public void setValue(int value) {
        String text = String.format("%03d", Math.max(0, Math.min(999, value)));
        for (int d = 0; d < DIGITS; d++) {
            String lit = SEGMENTS[text.charAt(d) - '0'];
            for (int s = 0; s < 7; s++) {
                segments[d][s].setFill(lit.indexOf('a' + s) >= 0 ? ON : OFF);
            }
        }
    }
}
