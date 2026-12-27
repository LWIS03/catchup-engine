package um.catchup.catchup;

import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Paint;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

import java.util.HashMap;
import java.util.Map;

/**
 * Pure UI component: a Catch-Up "hex-hex" board drawn in a Windows 95 style,
 * with raised grey cells (like unopened Minesweeper squares) that turn flat
 * once a stone is placed on them.
 * <p>
 * There is <b>no game logic and no board data structure here</b> — this class
 * only draws the cells and lets you place/clear stones or listen for clicks.
 * Plug your own model in through {@link #setCellClickListener(CellClickListener)},
 * {@link #setCellColor(int, int, Color)} and {@link #setCellSelected(int, int, boolean)}.
 * <p>
 * Cells are addressed by {@code (row, col)}:
 * <ul>
 *   <li>{@code row} : {@code 0 .. getRowCount() - 1}          (top to bottom)</li>
 *   <li>{@code col} : {@code 0 .. getColumnCount(row) - 1}    (left to right in that row)</li>
 * </ul>
 * For a board of side {@code S} there are {@code 2*S - 1} rows; the row widths
 * grow from {@code S} up to {@code 2*S - 1} and back down to {@code S}.
 */
public class HexBoardView extends Pane {

    /** Callback fired when the user clicks a cell. Wire your backend here. */
    public interface CellClickListener {
        void onCellClick(int row, int col);
    }

    private static final double CELL_WIDTH  = 40;                                   // flat-to-flat, in px
    private static final double CELL_HEIGHT = CELL_WIDTH * 2 / Math.sqrt(3);         // point-to-point
    private static final double STONE_SIZE  = Math.round(CELL_WIDTH * 0.64);
    private static final double PENDING_DOT = 4;

    /** Empty cell: raised bevel, light on the top-left, dark on the bottom-right. */
    private static final Paint RAISED_EDGE = new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
            new Stop(0.49, Color.WHITE), new Stop(0.51, Color.web("#7b7b7b")));
    private static final Paint FLAT_EDGE   = Color.web("#808080");
    private static final Paint RAISED_FACE = Color.web("#c0c0c0");
    private static final Paint FLAT_FACE   = Color.web("#bdbdbd");
    private static final double RAISED_INSET = 3;
    private static final double FLAT_INSET   = 1;

    private static final Paint WHITE_STONE = new RadialGradient(0, 0, 0.35, 0.30, 0.75, true, CycleMethod.NO_CYCLE,
            new Stop(0, Color.WHITE), new Stop(0.6, Color.web("#d6d6d6")), new Stop(1, Color.web("#8a8a8a")));
    private static final Paint BLACK_STONE = new RadialGradient(0, 0, 0.35, 0.30, 0.75, true, CycleMethod.NO_CYCLE,
            new Stop(0, Color.web("#6a6a6a")), new Stop(0.6, Color.web("#111111")), new Stop(1, Color.BLACK));

    private final int side;                                        // Catch-Up default = 5
    private final int rows;
    private final Map<Long, Cell> cells = new HashMap<>();
    private CellClickListener clickListener = (r, c) -> { };
    private boolean showLabels;

    /** Standard Catch-Up board (side 5). */
    public HexBoardView() {
        this(5);
    }

    /** Board with a custom hex-hex side length. */
    public HexBoardView(int side) {
        if (side < 2) throw new IllegalArgumentException("side must be >= 2");
        this.side = side;
        this.rows = side * 2 - 1;
        setStyle("-fx-background-color: transparent;");
        buildBoard();
    }

    // ------------------------------------------------------------------
    // Public UI API — call these from your backend
    // ------------------------------------------------------------------

    /** Hex-hex side length (Catch-Up uses 5). */
    public int getSide() {
        return side;
    }

    /** Number of rows on the board ({@code 2 * side - 1}). */
    public int getRowCount() {
        return rows;
    }

    /** Number of cells in the given row. */
    public int getColumnCount(int row) {
        checkRow(row);
        return columnCount(row);
    }

    /** Register the click handler. Passing {@code null} disables click callbacks. */
    public void setCellClickListener(CellClickListener listener) {
        this.clickListener = (listener != null) ? listener : (r, c) -> { };
    }

    /**
     * Place (or clear) the stone piece on a cell. Light colours are drawn as a
     * white stone, dark colours as a black one.
     *
     * @param color the stone colour, or {@code null} to leave the cell empty.
     */
    public void setCellColor(int row, int col, Color color) {
        Cell cell = requireCell(row, col);
        cell.color = color;
        if (color != null) {
            cell.stone.setFill(color.getBrightness() > 0.5 ? WHITE_STONE : BLACK_STONE);
        }
        cell.refresh();
    }

    /**
     * Convenience overload: accepts any CSS colour string,
     * e.g. {@code "white"}, {@code "#000000"}, {@code "rgb(0,0,0)"}.
     */
    public void setCellColor(int row, int col, String cssColor) {
        setCellColor(row, col, (cssColor == null) ? null : Color.web(cssColor));
    }

    /** Current stone colour of a cell ({@code null} if empty). */
    public Color getCellColor(int row, int col) {
        return requireCell(row, col).color;
    }

    /** Restore a single cell to empty. */
    public void clearCellColor(int row, int col) {
        setCellColor(row, col, (Color) null);
    }

    /** Empty every cell and clear every selection mark. */
    public void resetColors() {
        for (Cell cell : cells.values()) {
            cell.color = null;
            cell.selected = false;
            cell.lastMove = false;
            cell.refresh();
        }
    }

    /**
     * Toggle the "pending move" mark (a small red square on the stone) — used
     * for a stone the player picked this turn but hasn't confirmed yet.
     */
    public void setCellSelected(int row, int col, boolean selected) {
        Cell cell = requireCell(row, col);
        cell.selected = selected;
        cell.refresh();
    }

    /** Toggle the orange ring that highlights a stone of the last move made by the AI. */
    public void setCellLastMove(int row, int col, boolean lastMove) {
        Cell cell = requireCell(row, col);
        cell.lastMove = lastMove;
        cell.refresh();
    }

    /** Show or hide the cell names (A1, E5...) drawn on top of every cell. */
    public void setShowLabels(boolean show) {
        showLabels = show;
        for (Cell cell : cells.values()) {
            cell.label.setVisible(show);
        }
    }

    public boolean isShowLabels() {
        return showLabels;
    }

    /** {@code true} if {@code (row, col)} is a real cell on this board. */
    public boolean hasCell(int row, int col) {
        return cells.containsKey(key(row, col));
    }

    // ------------------------------------------------------------------
    // Board construction
    // ------------------------------------------------------------------

    private void buildBoard() {
        double vStep = CELL_HEIGHT * 0.75;                               // vertical distance between rows
        double boardWidth = columnCount(rows / 2) * CELL_WIDTH;

        for (int row = 0; row < rows; row++) {
            int cols = columnCount(row);
            double xStart = (boardWidth - cols * CELL_WIDTH) / 2.0;
            double y = row * vStep;

            for (int col = 0; col < cols; col++) {
                Cell cell = new Cell(xStart + col * CELL_WIDTH, y, row, col);
                final int fRow = row;
                final int fCol = col;
                cell.group.setOnMouseClicked(e -> clickListener.onCellClick(fRow, fCol));
                cells.put(key(row, col), cell);
                getChildren().add(cell.group);
            }
        }

        double boardHeight = CELL_HEIGHT + (rows - 1) * vStep;
        setPrefSize(boardWidth, boardHeight);
        setMinSize(boardWidth, boardHeight);
        setMaxSize(boardWidth, boardHeight);
    }

    /** Pointy-top hexagon filling the box {@code (x, y, w, h)}. */
    private static Polygon hexagon(double x, double y, double w, double h) {
        return new Polygon(
                x + w / 2, y,
                x + w,     y + h / 4,
                x + w,     y + h * 3 / 4,
                x + w / 2, y + h,
                x,         y + h * 3 / 4,
                x,         y + h / 4);
    }

    /** The nodes that make up one cell, and its current state. */
    private static final class Cell {
        final Group group = new Group();
        final Polygon edge;
        final Polygon raisedFace;
        final Polygon flatFace;
        final Circle stone;
        final Circle lastMoveRing;
        final Rectangle pendingDot;
        final Text label;
        Color color;
        boolean selected;
        boolean lastMove;

        Cell(double x, double y, int row, int col) {
            edge = hexagon(x, y, CELL_WIDTH, CELL_HEIGHT);
            raisedFace = hexagon(x + RAISED_INSET, y + RAISED_INSET,
                    CELL_WIDTH - 2 * RAISED_INSET, CELL_HEIGHT - 2 * RAISED_INSET);
            raisedFace.setFill(RAISED_FACE);
            flatFace = hexagon(x + FLAT_INSET, y + FLAT_INSET,
                    CELL_WIDTH - 2 * FLAT_INSET, CELL_HEIGHT - 2 * FLAT_INSET);
            flatFace.setFill(FLAT_FACE);

            double cx = x + CELL_WIDTH / 2;
            double cy = y + CELL_HEIGHT / 2;
            stone = new Circle(cx, cy, STONE_SIZE / 2 - 0.5);
            stone.setStroke(Color.BLACK);
            lastMoveRing = new Circle(cx, cy, STONE_SIZE / 2 + 2);
            lastMoveRing.setFill(Color.TRANSPARENT);
            lastMoveRing.setStroke(Color.web("#ff9800"));
            lastMoveRing.setStrokeWidth(2.5);
            lastMoveRing.setMouseTransparent(true);
            pendingDot = new Rectangle(cx - PENDING_DOT / 2, cy - PENDING_DOT / 2, PENDING_DOT, PENDING_DOT);
            pendingDot.setFill(Color.RED);

            // same naming as the history: row -> letter, col -> number (A1, E5...)
            label = new Text("" + (char) ('A' + row) + (col + 1));
            label.setFont(Font.font("System", 9));
            label.setMouseTransparent(true);
            label.setVisible(false);
            label.setX(cx - label.getLayoutBounds().getWidth() / 2);
            label.setY(cy + label.getLayoutBounds().getHeight() / 4);

            group.getChildren().addAll(edge, raisedFace, flatFace, stone, lastMoveRing, pendingDot, label);
            refresh();
        }

        void refresh() {
            boolean hasStone = color != null;
            edge.setFill(hasStone ? FLAT_EDGE : RAISED_EDGE);
            raisedFace.setVisible(!hasStone);
            flatFace.setVisible(hasStone);
            stone.setVisible(hasStone);
            lastMoveRing.setVisible(hasStone && lastMove);
            pendingDot.setVisible(hasStone && selected);
            label.setFill(hasStone && color.getBrightness() <= 0.5 ? Color.WHITE : Color.BLACK);
            // empty cells can be clicked to place, pending ones to take the stone back
            group.setCursor(!hasStone || selected ? Cursor.HAND : Cursor.DEFAULT);
        }
    }

    /** Cells in a row: {@code (2*side - 1) - |row - middleRow|}. */
    private int columnCount(int row) {
        return (side * 2 - 1) - Math.abs(row - rows / 2);
    }

    private Cell requireCell(int row, int col) {
        Cell cell = cells.get(key(row, col));
        if (cell == null) {
            throw new IndexOutOfBoundsException("No cell at (" + row + ", " + col + ")");
        }
        return cell;
    }

    private void checkRow(int row) {
        if (row < 0 || row >= rows) {
            throw new IndexOutOfBoundsException("row " + row + " out of 0.." + (rows - 1));
        }
    }

    private static long key(int row, int col) {
        return (((long) row) << 32) | (col & 0xffffffffL);
    }
}
