package um.catchup.catchup;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.util.Duration;
import um.catchup.catchup.backend.board.CatchUpAI;
import um.catchup.catchup.backend.board.Game;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Controller for {@code board-view.fxml}. Connects {@link Game} (model) with
 * {@link HexBoardView} (view): turns clicks into moves and redraws the board,
 * the score header and the status bar after every turn.
 * <p>
 * Usage:
 * <pre>{@code
 * FXMLLoader loader = new FXMLLoader(getClass().getResource("board-view.fxml"));
 * Parent root = loader.load();
 * BoardController ui = loader.getController();
 *
 * ui.setGame(new Game());
 * ui.setOnGoBack(() -> showMainMenu());
 * ui.startGame();
 * }</pre>
 */
public class BoardController {

    private static final Color WHITE_STONE = Color.WHITE;
    private static final Color BLACK_STONE = Color.BLACK;
    private static final int DEFAULT_AI_MINUTES = 10;

    @FXML private HexBoardView boardView;
    @FXML private Button goBackButton;
    @FXML private Button confirmButton;
    @FXML private Button undoButton;
    @FXML private Button newGameButton;
    @FXML private SmileyFace face;
    @FXML private SevenSegmentDisplay whiteScore;
    @FXML private SevenSegmentDisplay blackScore;
    @FXML private Polygon whiteTurnMark;
    @FXML private Polygon blackTurnMark;
    @FXML private Label helpBox;
    @FXML private Label statusLabel;
    @FXML private Label statusRightLabel;
    @FXML private Label clockLabel;
    @FXML private HBox thinkingDots;
    @FXML private Circle turnDot;
    @FXML private ListView<String> historyList;

    private Runnable onGoBack = () -> { };
    private Consumer<List<int[]>> onMovePlayed = move -> { };
    /** True in a network game: no undo, no new game. */
    private boolean networkMode = false;

    private Game game;
    /** Cells chosen this turn, not yet confirmed, as {row, col} pairs. */
    private final List<int[]> pendingCells = new ArrayList<>();
    private List<int[]> lastAiMove = List.of();   // stones of the AI's last turn, ringed on the board

    /** aiEngines[1] = white's engine, aiEngines[2] = black's engine; null if a human plays that colour. */
    private final CatchUpAI[] aiEngines = new CatchUpAI[3];
    /** Thinking time each AI side has for the whole game. It only runs while that AI is searching. */
    private long aiTimeMs = DEFAULT_AI_MINUTES * 60_000L;
    /** True while an AI search is running on the background thread. */
    private boolean aiThinking = false;
    /** Which colour is searching, and since when (System.nanoTime), so its clock can tick live. */
    private int thinkingColor = 0;
    private long thinkingSinceNanos = 0;
    private long thinkingRemainingAtStartMs = 0;
    /** Redraws the clocks a few times a second while the AI is searching. */
    private final Timeline clockTimer = new Timeline(new KeyFrame(Duration.millis(200), e -> refreshClock()));
    /** True while the mouse is held down on the board (the face goes "ooh"). */
    private boolean boardPressed = false;

    private final List<Timeline> dotAnimations = new ArrayList<>();

    @FXML
    private void initialize() {
        boardView.setCellClickListener(this::handleCellClick);
        boardView.addEventHandler(MouseEvent.MOUSE_PRESSED, e -> setBoardPressed(true));
        boardView.addEventHandler(MouseEvent.MOUSE_RELEASED, e -> setBoardPressed(false));
        boardView.addEventHandler(MouseEvent.MOUSE_EXITED, e -> setBoardPressed(false));

        // the three "..." after "AI thinking" blink one after another
        for (int i = 0; i < thinkingDots.getChildren().size(); i++) {
            Node dot = thinkingDots.getChildren().get(i);
            dot.setOpacity(0);
            Timeline blink = new Timeline(
                    new KeyFrame(Duration.ZERO, new KeyValue(dot.opacityProperty(), 0)),
                    new KeyFrame(Duration.millis(600), new KeyValue(dot.opacityProperty(), 1)),
                    new KeyFrame(Duration.millis(1200), new KeyValue(dot.opacityProperty(), 0)));
            blink.setCycleCount(Animation.INDEFINITE);
            blink.setDelay(Duration.millis(200 * i));
            dotAnimations.add(blink);
        }
        showThinkingDots(false);
        clockTimer.setCycleCount(Animation.INDEFINITE);
    }

    @FXML
    private void onGoBack() {
        onGoBack.run();
    }

    @FXML
    private void onToggleHelp() {
        boolean show = !helpBox.isVisible();
        helpBox.setVisible(show);
        helpBox.setManaged(show);
        helpBox.getScene().getWindow().sizeToScene();
    }

    @FXML
    private void onToggleLabels() {
        boardView.setShowLabels(!boardView.isShowLabels());
    }

    @FXML
    private void onConfirmTurn() {
        confirmTurn();
    }

    @FXML
    private void onUndo() {
        undo();
    }

    @FXML
    private void onNewGame() {
        newGame();
    }

    // ------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------

    /** The board component. Use it to recolour cells and to listen for clicks. */
    public HexBoardView getBoardView() {
        return boardView;
    }

    /** What the "Game" menu does. Passing {@code null} makes it a no-op. */
    public void setOnGoBack(Runnable action) {
        this.onGoBack = (action != null) ? action : () -> { };
    }

    /** Text shown in the status bar (turn indicator, messages, ...). */
    public void setStatusText(String text) {
        statusLabel.setText(text);
    }

    /** Enable/disable the "Game" menu. */
    public void setGoBackEnabled(boolean enabled) {
        goBackButton.setDisable(!enabled);
    }

    /** Sets the game to be played. Call before {@link #startGame()}. */
    public void setGame(Game game) {
        this.game = game;
    }

    /**
     * Decides, per colour, whether the AI or a human plays it. Any combination
     * works: only white, only black, or both (the AI plays itself from start
     * to finish). Call before {@link #startGame()}.
     */
    public void setAiPlayers(boolean whiteIsAi, boolean blackIsAi) {
        aiEngines[1] = whiteIsAi ? new CatchUpAI(1) : null;
        aiEngines[2] = blackIsAi ? new CatchUpAI(2) : null;
        applyAiTime();
    }

    /**
     * Thinking time each AI side has for the whole game (default 10). There is no
     * fixed search depth any more: the AI searches as deep as its clock allows.
     * Call before {@link #startGame()}.
     */
    public void setAiTimeMinutes(int minutes) {
        this.aiTimeMs = minutes * 60_000L;
        applyAiTime();
    }

    /**
     * Network game: {@code engine} (a {@code RemoteAI}) stands in for the opponent's colour. Undo and
     * "new game" are switched off, since they would leave the two computers out of sync.
     */
    public void setRemoteEngine(int color, CatchUpAI engine) {
        aiEngines[color] = engine;
        networkMode = true;
        applyAiTime();
    }

    /** Called with the stones of every move played on this board (by anyone), right after it is played. */
    public void setOnMovePlayed(Consumer<List<int[]>> listener) {
        this.onMovePlayed = (listener != null) ? listener : move -> { };
    }

    private void applyAiTime() {
        for (CatchUpAI engine : aiEngines) {
            if (engine != null) engine.setTotalMs(aiTimeMs);
        }
    }

    /** Starts/restarts the view from the current state of {@link #getGame()}. */
    public void startGame() {
        pendingCells.clear();
        lastAiMove = List.of();
        refreshAll();
        maybeTriggerAiMove();
    }

    public Game getGame() {
        return game;
    }

    // ------------------------------------------------------------------
    // Turn logic
    // ------------------------------------------------------------------

    private void handleCellClick(int row, int col) {
        if (game == null || game.isGameOver() || aiThinking) return;
        if (aiEngines[game.currentPlayer()] != null) return; // AI's turn, ignore clicks

        if (game.getColor(row, col) != 0) return; // cell already taken, ignore the click

        int pendingIndex = indexOfPending(row, col);
        if (pendingIndex >= 0) {
            pendingCells.remove(pendingIndex); // click again -> take the stone back
        } else if (pendingCells.size() < game.stonesAllowedThisTurn()) {
            pendingCells.add(new int[]{row, col});
        }

        refreshBoard();
        refreshStatus();
    }

    /**
     * Index of {@code (row, col)} inside {@link #pendingCells}, or -1 if absent.
     * {@code int[]} doesn't compare by content, so this loop is needed instead
     * of calling {@code List.contains}/{@code List.remove} directly.
     */
    private int indexOfPending(int row, int col) {
        for (int i = 0; i < pendingCells.size(); i++) {
            int[] cell = pendingCells.get(i);
            if (cell[0] == row && cell[1] == col) return i;
        }
        return -1;
    }

    private void confirmTurn() {
        if (game == null || pendingCells.isEmpty() || aiThinking) return;

        List<int[]> move = new ArrayList<>(pendingCells);
        game.play(move);
        pendingCells.clear();
        onMovePlayed.accept(move);

        refreshAll();
        maybeTriggerAiMove();
    }

    private void undo() {
        if (game == null || aiThinking) return;

        // stones placed this turn but not confirmed yet are taken back one by one first
        if (!pendingCells.isEmpty()) {
            pendingCells.removeLast();
            refreshBoard();
            refreshStatus();
            return;
        }
        if (networkMode || !game.canUndo()) return;

        game.undo();
        // with exactly one human side, their "undo" must also skip the AI's
        // reply, otherwise the human just watches the AI play the exact same
        // move again. With both AIs on (or both off) a single undo already
        // leaves the turn where it should be, so this extra step doesn't apply.
        boolean oneHumanSide = (aiEngines[1] == null) != (aiEngines[2] == null);
        if (oneHumanSide && aiEngines[game.currentPlayer()] != null && game.canUndo()) {
            game.undo();
        }

        lastAiMove = List.of();
        refreshAll();
        maybeTriggerAiMove(); // in case undoing leaves us right on the AI's turn
    }

    /**
     * If it's the AI's turn, computes its move on a separate thread (so the UI
     * doesn't freeze) and applies it when done. While it thinks, everything
     * that could touch {@link #game} at the same time is blocked, since neither
     * {@code Game} nor {@code CatchUpAI} is thread-safe.
     * If the next turn is also the AI's (both-AI mode), it triggers again by
     * itself, chaining until the game ends or it's a human's turn.
     */
    private void maybeTriggerAiMove() {
        if (game == null || game.isGameOver()) return;
        CatchUpAI ai = aiEngines[game.currentPlayer()];
        if (ai == null) return;

        thinkingColor = game.currentPlayer();
        thinkingSinceNanos = System.nanoTime();
        thinkingRemainingAtStartMs = ai.remainingMs();
        setAiThinking(true);

        Task<List<int[]>> task = new Task<>() {
            @Override
            protected List<int[]> call() {
                // the clock runs only inside bestMoveTime: the human's time, and the time spent
                // typing in a remote opponent's stones, is never charged to anybody
                return ai.bestMoveTime(game);
            }
        };

        task.setOnSucceeded(e -> {
            List<int[]> move = task.getValue();
            game.play(move);
            onMovePlayed.accept(move);
            lastAiMove = move;
            setAiThinking(false);
            maybeTriggerAiMove();
        });

        task.setOnFailed(e -> {
            setAiThinking(false);
            setStatusText("AI error: " + task.getException());
        });

        Thread thread = new Thread(task, "catchup-ai-thread");
        thread.setDaemon(true);
        thread.start();
    }

    private void setAiThinking(boolean thinking) {
        aiThinking = thinking;
        boardView.setDisable(thinking);
        if (thinking) clockTimer.play(); else clockTimer.stop();
        refreshAll();
    }

    private void setBoardPressed(boolean pressed) {
        if (boardPressed == pressed) return;
        boardPressed = pressed;
        refreshFace();
    }

    private void newGame() {
        if (game == null || aiThinking || networkMode) return;

        game.newGame();
        lastAiMove = List.of();
        for (CatchUpAI engine : aiEngines) {
            if (engine != null) engine.resetClock();   // every game starts with the full time again
        }
        startGame();
    }

    // ------------------------------------------------------------------
    // Drawing
    // ------------------------------------------------------------------

    private void refreshAll() {
        refreshBoard();
        refreshStatus();
        refreshHistory();
    }

    private void refreshBoard() {
        if (game == null) return;

        Color pendingColor = colorFor(game.currentPlayer());
        for (int row = 0; row < boardView.getRowCount(); row++) {
            for (int col = 0; col < boardView.getColumnCount(row); col++) {
                boolean pending = indexOfPending(row, col) >= 0;
                boardView.setCellColor(row, col, pending ? pendingColor : colorFor(game.getColor(row, col)));
                boardView.setCellSelected(row, col, pending);
                boardView.setCellLastMove(row, col, isLastAiStone(row, col));
            }
        }
    }

    private boolean isLastAiStone(int row, int col) {
        for (int[] cell : lastAiMove) {
            if (cell[0] == row && cell[1] == col) return true;
        }
        return false;
    }

    private Color colorFor(int color) {
        return switch (color) {
            case 1 -> WHITE_STONE;
            case 2 -> BLACK_STONE;
            default -> null; // empty -> no stone
        };
    }

    private static String nameOf(int color) {
        return color == 1 ? "White" : "Black";
    }

    private void refreshStatus() {
        if (game == null) return;

        boolean over = game.isGameOver();
        int player = game.currentPlayer();
        int winner = over ? game.winner() : 0;
        boolean humanTurn = !over && !aiThinking && aiEngines[player] == null;

        whiteScore.setValue(game.score(1));
        blackScore.setValue(game.score(2));
        setActive(whiteTurnMark, !over && player == 1);
        setActive(blackTurnMark, !over && player == 2);

        // status bar dot: whose turn it is, or who won
        int dotColor = over ? (winner == 2 ? 2 : 1) : player;
        turnDot.getStyleClass().setAll("status-stone", dotColor == 1 ? "white" : "black");

        if (over) {
            setStatusText(winner == 0 ? "Draw" : nameOf(winner) + " wins!");
            statusRightLabel.setText(game.score(1) + " – " + game.score(2));
        } else {
            setStatusText(aiThinking ? "AI (" + nameOf(player) + ") thinking" : nameOf(player) + "'s turn");
            statusRightLabel.setText("Stones " + pendingCells.size() + "/" + game.stonesAllowedThisTurn());
        }
        showThinkingDots(aiThinking);
        refreshClock();

        // in a network game undo only takes back stones not yet confirmed
        undoButton.setDisable(aiThinking || (pendingCells.isEmpty() && (networkMode || !game.canUndo())));
        confirmButton.setDisable(!humanTurn || pendingCells.isEmpty());
        newGameButton.setDisable(aiThinking || networkMode);

        refreshFace();
    }

    /** "○ 9:41  ● --:--": time left of each AI side; a human side has no clock. */
    private void refreshClock() {
        clockLabel.setText("○ " + clockOf(1) + "  ● " + clockOf(2));
    }

    private String clockOf(int color) {
        CatchUpAI engine = aiEngines[color];
        if (engine == null) return "--:--";

        long left = engine.remainingMs();
        // the engine only books its time when a search ends, so while it runs the clock is
        // "what was left when it started" minus the elapsed time (no double counting at the end)
        if (aiThinking && thinkingColor == color) {
            left = thinkingRemainingAtStartMs - (System.nanoTime() - thinkingSinceNanos) / 1_000_000;
        }
        long seconds = Math.max(0, left) / 1000;
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private void refreshFace() {
        if (game == null) return;

        SmileyFace.Kind kind;
        if (game.isGameOver()) {
            boolean whiteHuman = aiEngines[1] == null;
            boolean blackHuman = aiEngines[2] == null;
            if (whiteHuman != blackHuman) {
                int human = whiteHuman ? 1 : 2;
                kind = game.winner() == human ? SmileyFace.Kind.WIN : SmileyFace.Kind.LOSE;
            } else {
                kind = SmileyFace.Kind.WIN;
            }
        } else if (aiThinking) {
            kind = SmileyFace.Kind.THINKING;
        } else if (boardPressed && aiEngines[game.currentPlayer()] == null) {
            kind = SmileyFace.Kind.OOH;
        } else {
            kind = SmileyFace.Kind.HAPPY;
        }
        face.setKind(kind);
    }

    private static void setActive(Node node, boolean active) {
        if (active) {
            if (!node.getStyleClass().contains("active")) node.getStyleClass().add("active");
        } else {
            node.getStyleClass().remove("active");
        }
    }

    private void showThinkingDots(boolean show) {
        thinkingDots.setVisible(show);
        thinkingDots.setManaged(show);
        for (Timeline blink : dotAnimations) {
            if (show && blink.getStatus() != Animation.Status.RUNNING) blink.play();
            if (!show) blink.stop();
        }
    }

    /** Newest move first, e.g. {@code " 3. ● E4 E5"}. */
    private void refreshHistory() {
        if (game == null) return;

        historyList.getItems().clear();
        List<List<int[]>> history = game.getHistory();
        for (int i = history.size() - 1; i >= 0; i--) {
            // move i was played by white if i is even (white opens the game)
            String stone = (i % 2 == 0) ? "○" : "●";
            historyList.getItems().add(String.format("%2d. %s %s", i + 1, stone, labelsFor(history.get(i))));
        }
    }

    /** Turns a move (coordinates) into readable text for the history, e.g. "E4 E5". */
    private String labelsFor(List<int[]> move) {
        List<String> labels = new ArrayList<>();
        for (int[] cell : move) {
            labels.add(game.idFromView(cell[0], cell[1]));
        }
        return String.join(" ", labels);
    }
}
