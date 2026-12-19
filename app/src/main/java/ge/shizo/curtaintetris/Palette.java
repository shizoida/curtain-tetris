package ge.shizo.curtaintetris;

import android.graphics.Color;

/** Colour per code: 0 off, 1..7 pieces (I O T S Z J L), 8 border, 9 level bar. */
public final class Palette {
    public static final int COUNT = 10;
    public static final int[] HUE = {0, 180, 60, 280, 120, 0, 240, 30, 0, 200};
    public static final int[] SAT = {0, 100, 100, 100, 100, 100, 100, 100, 0, 60};
    public static final int[] VAL = {0, 100, 100, 100, 100, 100, 100, 100, 12, 35};

    private Palette() {
    }

    /** Colour for the phone screen. */
    public static int argb(int code) {
        if (code == 0) return 0xFF1C1C24;
        float v = Math.max(VAL[code], 30) / 100f;
        return Color.HSVToColor(new float[]{HUE[code], SAT[code] / 100f, v});
    }
}
