package ge.shizo.curtaintetris;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Plain Tetris engine, configurable field size. Piece codes: 1=I 2=O 3=T 4=S 5=Z 6=J 7=L. */
public final class TetrisGame {
    private static final int[][][] BASE = {
            {{0, 1}, {1, 1}, {2, 1}, {3, 1}}, // I
            {{0, 0}, {1, 0}, {0, 1}, {1, 1}}, // O
            {{1, 0}, {0, 1}, {1, 1}, {2, 1}}, // T
            {{1, 0}, {2, 0}, {0, 1}, {1, 1}}, // S
            {{0, 0}, {1, 0}, {1, 1}, {2, 1}}, // Z
            {{0, 0}, {0, 1}, {1, 1}, {2, 1}}, // J
            {{2, 0}, {0, 1}, {1, 1}, {2, 1}}  // L
    };
    private static final int[] SIZE = {4, 2, 3, 3, 3, 3, 3};
    private static final int[] LINE_SCORE = {0, 100, 300, 500, 800};

    public final int cols;
    public final int rows;
    public final int[][] board;
    public int score;
    public int lines;
    public int level = 1;
    public boolean over;
    public int cur;
    public int rot;
    public int px;
    public int py;
    public int next;
    public int lastCleared;

    private final List<Integer> bag = new ArrayList<>();
    private final Random rnd = new Random();

    public TetrisGame(int cols, int rows) {
        this.cols = cols;
        this.rows = rows;
        this.board = new int[rows][cols];
        reset();
    }

    public void reset() {
        for (int[] row : board) java.util.Arrays.fill(row, 0);
        score = 0;
        lines = 0;
        level = 1;
        over = false;
        lastCleared = 0;
        bag.clear();
        next = draw();
        spawn();
    }

    private int draw() {
        if (bag.isEmpty()) {
            for (int i = 1; i <= 7; i++) bag.add(i);
            Collections.shuffle(bag, rnd);
        }
        return bag.remove(bag.size() - 1);
    }

    public int[][] cells(int type, int r) {
        int size = SIZE[type - 1];
        int[][] c = new int[4][2];
        for (int i = 0; i < 4; i++) {
            int x = BASE[type - 1][i][0];
            int y = BASE[type - 1][i][1];
            for (int k = 0; k < (r & 3); k++) {
                int nx = size - 1 - y;
                int ny = x;
                x = nx;
                y = ny;
            }
            c[i][0] = x;
            c[i][1] = y;
        }
        return c;
    }

    private boolean fits(int type, int r, int x0, int y0) {
        int[][] c = cells(type, r);
        for (int[] cell : c) {
            int x = x0 + cell[0];
            int y = y0 + cell[1];
            if (x < 0 || x >= cols || y >= rows) return false;
            if (y >= 0 && board[y][x] != 0) return false;
        }
        return true;
    }

    private void spawn() {
        cur = next;
        next = draw();
        rot = 0;
        px = (cols - SIZE[cur - 1]) / 2;
        py = (cur == 1) ? -1 : 0;
        if (!fits(cur, rot, px, py)) {
            over = true;
        }
    }

    public void move(int dx) {
        if (over) return;
        if (fits(cur, rot, px + dx, py)) px += dx;
    }

    public void rotate() {
        if (over) return;
        int nr = (rot + 1) & 3;
        int[] kicks = {0, -1, 1, -2, 2};
        for (int dy = 0; dy >= -1; dy--) {
            for (int k : kicks) {
                if (fits(cur, nr, px + k, py + dy)) {
                    rot = nr;
                    px += k;
                    py += dy;
                    return;
                }
            }
        }
    }

    /** One gravity step. Locks the piece when it cannot move down. */
    public void step() {
        if (over) return;
        lastCleared = 0;
        if (fits(cur, rot, px, py + 1)) {
            py++;
        } else {
            lock();
        }
    }

    public void softDrop() {
        if (over) return;
        if (fits(cur, rot, px, py + 1)) {
            py++;
            score += 1;
        }
    }

    public void hardDrop() {
        if (over) return;
        lastCleared = 0;
        while (fits(cur, rot, px, py + 1)) {
            py++;
            score += 2;
        }
        lock();
    }

    private void lock() {
        int[][] c = cells(cur, rot);
        for (int[] cell : c) {
            int x = px + cell[0];
            int y = py + cell[1];
            if (y < 0) {
                over = true;
                return;
            }
            board[y][x] = cur;
        }
        int cleared = 0;
        for (int y = rows - 1; y >= 0; ) {
            boolean full = true;
            for (int x = 0; x < cols; x++) {
                if (board[y][x] == 0) {
                    full = false;
                    break;
                }
            }
            if (full) {
                for (int yy = y; yy > 0; yy--) {
                    System.arraycopy(board[yy - 1], 0, board[yy], 0, cols);
                }
                java.util.Arrays.fill(board[0], 0);
                cleared++;
            } else {
                y--;
            }
        }
        lastCleared = cleared;
        score += LINE_SCORE[cleared] * level;
        lines += cleared;
        level = 1 + lines / 5;
        spawn();
    }

    public int intervalMs() {
        return Math.max(120, 800 - (level - 1) * 70);
    }

    /** Board with the active piece drawn in. out must be rows x cols. */
    public void snapshot(int[][] out) {
        for (int y = 0; y < rows; y++) System.arraycopy(board[y], 0, out[y], 0, cols);
        if (over || cur == 0) return;
        int[][] c = cells(cur, rot);
        for (int[] cell : c) {
            int x = px + cell[0];
            int y = py + cell[1];
            if (y >= 0 && y < rows && x >= 0 && x < cols) out[y][x] = cur;
        }
    }
}
