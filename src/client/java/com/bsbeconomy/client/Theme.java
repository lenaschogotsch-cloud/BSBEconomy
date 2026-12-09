package com.bsbeconomy.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Farben und kleine Zeichenhilfen fuer den eigenen (Nicht-Vanilla-)Look. */
public final class Theme {
    private Theme() {}

    public static final int BG        = 0xFF14161C;
    public static final int SIDEBAR   = 0xFF0E1015;
    public static final int CARD      = 0xFF1E212B;
    public static final int HOVER     = 0xFF262A36;
    /** Akzentfarbe (vom Spieler waehlbar). Frueher fest Orange. */
    public static int accent() { return ClientSettings.COLORS[ClientSettings.menuColor]; }
    /** Hellere Variante fuer Hover. */
    public static int accentHover() { return mix(accent(), 0xFFFFFFFF, 0.28f); }
    public static final int RED       = 0xFFE5484D;
    public static final int TEXT      = 0xFFEDEFF4;
    public static final int MUTED     = 0xFF8A90A0;
    public static final int HEALTH    = 0xFFE5484D;
    public static final int FOOD      = 0xFFF5A524;
    public static final int GREEN     = 0xFF3DD68C;
    public static final int CYAN      = 0xFF55D6E8;

    /** Mischt zwei Farben (t = Anteil von b). */
    public static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, aa = a >>> 24;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255, ba = b >>> 24;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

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
