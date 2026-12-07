package com.bsbeconomy.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Farben und kleine Zeichenhilfen fuer den eigenen (Nicht-Vanilla-)Look. */
public final class Theme {
    private Theme() {}

    public static final int BG        = 0xFF14161C;
    public static final int SIDEBAR   = 0xFF0E1015;
    public static final int CARD      = 0xFF1E212B;
    public static final int HOVER     = 0xFF262A36;
    public static final int ORANGE    = 0xFFFF8A1F;
    public static final int TEXT      = 0xFFEDEFF4;
    public static final int MUTED     = 0xFF8A90A0;
    public static final int HEALTH    = 0xFFE5484D;
    public static final int FOOD      = 0xFFF5A524;
    public static final int GREEN     = 0xFF3DD68C;
    public static final int CYAN      = 0xFF55D6E8;

    /** Multipliziert die Transparenz einer ARGB-Farbe mit p (0..1). */
    public static int alpha(int argb, float p) {
        int a = (int) ((argb >>> 24) * Math.max(0f, Math.min(1f, p)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /** Rechteck mit leicht abgerundeten Ecken (ohne ueberlappende Flaechen, damit Transparenz sauber bleibt). */
    public static void round(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1 + 2, y1,     x2 - 2, y1 + 1, color);
        g.fill(x1 + 1, y1 + 1, x2 - 1, y1 + 2, color);
        g.fill(x1,     y1 + 2, x2,     y2 - 2, color);
        g.fill(x1 + 1, y2 - 2, x2 - 1, y2 - 1, color);
        g.fill(x1 + 2, y2 - 1, x2 - 2, y2,     color);
    }
}
