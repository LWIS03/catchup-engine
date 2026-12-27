package um.catchup.catchup;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/**
 * The little yellow face on the "new game" button. Its expression follows the
 * game: happy while waiting, "ooh" while a stone is being pressed, thinking
 * while the AI searches, and sunglasses / crossed eyes when the game ends.
 */
public class SmileyFace extends Pane {

    public enum Kind { HAPPY, OOH, THINKING, WIN, LOSE }

    private static final double SIZE = 24;

    /** Features are drawn in the 22x22 area inside the 1px outline. */
    private final Group features = new Group();
    private Kind kind;
    private Timeline tilt;
    private Timeline look;

    public SmileyFace() {
        setMinSize(SIZE, SIZE);
        setPrefSize(SIZE, SIZE);
        setMaxSize(SIZE, SIZE);
        setMouseTransparent(true);

        Circle head = new Circle(SIZE / 2, SIZE / 2, SIZE / 2 - 0.5);
        head.setFill(Color.web("#ffff00"));
        head.setStroke(Color.BLACK);
        features.setLayoutX(1);
        features.setLayoutY(1);
        getChildren().addAll(head, features);

        setKind(Kind.HAPPY);
    }

    public Kind getKind() {
        return kind;
    }

    public void setKind(Kind kind) {
        if (kind == this.kind) return;
        this.kind = kind;
        stopAnimations();
        features.getChildren().clear();

        switch (kind) {
            case HAPPY -> features.getChildren().addAll(block(6, 7, 3, 3), block(13, 7, 3, 3), smile());
            case OOH -> {
                Circle mouth = new Circle(11, 15, 2);
                mouth.setFill(null);
                mouth.setStroke(Color.BLACK);
                mouth.setStrokeWidth(2);
                features.getChildren().addAll(block(6, 6, 3, 3), block(13, 6, 3, 3), mouth);
            }
            case THINKING -> buildThinking();
            case WIN -> {
                Rectangle leftLens = block(4, 6, 6, 5);
                Rectangle rightLens = block(12, 6, 6, 5);
                leftLens.setArcWidth(3);
                leftLens.setArcHeight(3);
                rightLens.setArcWidth(3);
                rightLens.setArcHeight(3);
                features.getChildren().addAll(block(2, 6, 18, 2), leftLens, rightLens, smile());
            }
            case LOSE -> {
                for (double[] eye : new double[][]{{7.5, 8.75}, {14.5, 8.75}}) {
                    for (int angle : new int[]{45, -45}) {
                        Rectangle stroke = block(eye[0] - 3, eye[1] - 0.75, 6, 1.5);
                        stroke.setRotate(angle);
                        features.getChildren().add(stroke);
                    }
                }
                Arc frown = new Arc(11, 19, 5, 4.5, 0, 180);
                styleLine(frown);
                features.getChildren().add(frown);
            }
        }
    }

    private void buildThinking() {
        Rectangle brow = block(12, 3, 6, 2);
        brow.setRotate(-18);

        Group eyes = new Group(block(6, 8, 3, 3), block(13, 7, 3, 3));

        Rectangle mouth = block(9, 15, 7, 2);
        mouth.setRotate(-14);

        Rectangle hand = new Rectangle(2.5, 16.5, 6, 4);
        hand.setFill(Color.web("#e6c800"));
        hand.setStroke(Color.BLACK);
        hand.setArcWidth(5);
        hand.setArcHeight(5);

        features.getChildren().addAll(brow, eyes, mouth, hand);

        // eyes glance around, the whole head tilts
        Interpolator ease = Interpolator.EASE_BOTH;
        look = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(eyes.translateXProperty(), 0, ease), new KeyValue(eyes.translateYProperty(), 0, ease)),
                new KeyFrame(Duration.millis(600), new KeyValue(eyes.translateXProperty(), 2, ease), new KeyValue(eyes.translateYProperty(), -1, ease)),
                new KeyFrame(Duration.millis(1200), new KeyValue(eyes.translateXProperty(), 2, ease), new KeyValue(eyes.translateYProperty(), -1, ease)),
                new KeyFrame(Duration.millis(1800), new KeyValue(eyes.translateXProperty(), -2, ease), new KeyValue(eyes.translateYProperty(), -1, ease)),
                new KeyFrame(Duration.millis(2400), new KeyValue(eyes.translateXProperty(), 0, ease), new KeyValue(eyes.translateYProperty(), 0, ease)));
        look.setCycleCount(Animation.INDEFINITE);
        look.play();

        tilt = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(rotateProperty(), 0, ease)),
                new KeyFrame(Duration.millis(900), new KeyValue(rotateProperty(), -10, ease)),
                new KeyFrame(Duration.millis(1800), new KeyValue(rotateProperty(), 0, ease)));
        tilt.setCycleCount(Animation.INDEFINITE);
        tilt.play();
    }

    private void stopAnimations() {
        if (tilt != null) tilt.stop();
        if (look != null) look.stop();
        tilt = null;
        look = null;
        setRotate(0);
    }

    private static Node smile() {
        Arc smile = new Arc(11, 12, 5.5, 4, 200, 140);
        styleLine(smile);
        return smile;
    }

    private static void styleLine(Arc arc) {
        arc.setType(ArcType.OPEN);
        arc.setFill(null);
        arc.setStroke(Color.BLACK);
        arc.setStrokeWidth(2);
    }

    private static Rectangle block(double x, double y, double w, double h) {
        Rectangle r = new Rectangle(x, y, w, h);
        r.setFill(Color.BLACK);
        return r;
    }
}
