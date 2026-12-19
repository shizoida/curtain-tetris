package ge.shizo.curtaintetris;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Shows the game on the phone screen (same picture as on the curtain, but bigger). */
public final class BoardView extends View {
    private final TetrisGame game;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[][] snap;

    public BoardView(Context c, TetrisGame game) {
        super(c);
        this.game = game;
        this.snap = new int[game.rows][game.cols];
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float cell = Math.min(h / game.rows, (w * 0.62f) / game.cols);
        float ox = 8f;
        float oy = (h - cell * game.rows) / 2f;
        canvas.drawColor(0xFF101014);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF1C1C24);
        canvas.drawRect(ox, oy, ox + cell * game.cols, oy + cell * game.rows, paint);

        game.snapshot(snap);
        for (int y = 0; y < game.rows; y++) {
            for (int x = 0; x < game.cols; x++) {
                int code = game.over ? 5 : snap[y][x];
                if (code == 0) continue;
                paint.setColor(Palette.argb(code));
                canvas.drawRect(ox + x * cell + 1, oy + y * cell + 1,
                        ox + (x + 1) * cell - 1, oy + (y + 1) * cell - 1, paint);
            }
        }

        float sx = ox + cell * game.cols + 24f;
        paint.setColor(0xFFFFFFFF);
        paint.setTextSize(cell * 0.85f);
        canvas.drawText("Score", sx, oy + cell * 1.2f, paint);
        canvas.drawText(String.valueOf(game.score), sx, oy + cell * 2.3f, paint);
        canvas.drawText("Level " + game.level, sx, oy + cell * 4.0f, paint);
        canvas.drawText("Lines " + game.lines, sx, oy + cell * 5.1f, paint);
        canvas.drawText("Next", sx, oy + cell * 7.0f, paint);
        if (game.next != 0 && !game.over) {
            int[][] c = game.cells(game.next, 0);
            paint.setColor(Palette.argb(game.next));
            float s = cell * 0.8f;
            for (int[] cc : c) {
                float x0 = sx + cc[0] * s;
                float y0 = oy + cell * 7.6f + cc[1] * s;
                canvas.drawRect(x0, y0, x0 + s - 1, y0 + s - 1, paint);
            }
        }
        if (game.over) {
            paint.setColor(0xFFFFFFFF);
            paint.setTextSize(cell * 1.2f);
            canvas.drawText("GAME OVER", sx, oy + cell * 13f, paint);
        }
    }
}
