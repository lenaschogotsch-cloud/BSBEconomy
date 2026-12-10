package com.bsbeconomy.client;

import java.time.LocalDate;
import java.time.Month;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Modernes, abgerundetes UI-Design (ohne Pixel-Look) mit automatischer Echtzeit-Saison-Anpassung
 * (Weihnachten, Winter, Fruehling, Sommer, Herbst, Halloween).
 */
public final class Theme {
    private Theme() {}

    public enum Season {
        NEUTRAL(1, "neutral", 0xFF14161C, 0xFF0E1015, 0xFF1E212B, 0xFF262A36, 0x33FFFFFF, 0xFFFF8A1F, 0xFF55D6E8),
        CHRISTMAS(2, "christmas", 0xFF0E1816, 0xFF091210, 0xFF162521, 0xFF20352F, 0x44FFD166, 0xFFE63946, 0xFFFFD166),
        WINTER(3, "winter", 0xFF0E1420, 0xFF090E17, 0xFF172133, 0xFF213049, 0x447CD4FF, 0xFF56CCF2, 0xFFB8E8FF),
        SPRING(4, "spring", 0xFF131A1D, 0xFF0D1316, 0xFF1D272B, 0xFF27353B, 0x44F4A6C8, 0xFFF48FB1, 0xFF6EE7B7),
        SUMMER(5, "summer", 0xFF111824, 0xFF0B1019, 0xFF1B2435, 0xFF253249, 0x44FFB703, 0xFFFFB703, 0xFF2EC4B6),
        AUTUMN(6, "autumn", 0xFF191311, 0xFF120D0C, 0xFF261D1A, 0xFF342823, 0x44F4845F, 0xFFF4722B, 0xFFFFC857),
        HALLOWEEN(7, "halloween", 0xFF14101C, 0xFF0E0B14, 0xFF211A2E, 0xFF2E2440, 0x44FF7A00, 0xFFFF7A00, 0xFFA78BFA);

        public final int modeIndex;
        public final String key;
        public final int bg;
        public final int sidebar;
        public final int card;
        public final int hover;
        public final int border;
        public final int accent;
        public final int secondary;

        Season(int modeIndex, String key, int bg, int sidebar, int card, int hover, int border, int accent, int secondary) {
            this.modeIndex = modeIndex;
            this.key = key;
            this.bg = bg;
            this.sidebar = sidebar;
            this.card = card;
            this.hover = hover;
            this.border = border;
            this.accent = accent;
            this.secondary = secondary;
        }
    }

    // Fallback-Konstanten fuer neutrale Stellen
    public static final int BG      = 0xFF14161C;
    public static final int SIDEBAR = 0xFF0E1015;
    public static final int CARD    = 0xFF1E212B;
    public static final int HOVER   = 0xFF262A36;
    public static final int RED     = 0xFFE5484D;
    public static final int TEXT    = 0xFFEDEFF4;
    public static final int MUTED   = 0xFF8A90A0;
    public static final int HEALTH  = 0xFFE5484D;
    public static final int FOOD    = 0xFFF5A524;
    public static final int GREEN   = 0xFF3DD68C;
    public static final int CYAN    = 0xFF55D6E8;

    /** Ermittelt die aktuelle Saison anhand von Einstellungen oder Echtzeit-Datum. */
    public static Season season() {
        return switch (ClientSettings.seasonMode) {
            case 1 -> Season.NEUTRAL;
            case 2 -> Season.CHRISTMAS;
            case 3 -> Season.WINTER;
            case 4 -> Season.SPRING;
            case 5 -> Season.SUMMER;
            case 6 -> Season.AUTUMN;
            case 7 -> Season.HALLOWEEN;
            default -> realLifeSeason();
        };
    }

    public static Season realLifeSeason() {
        LocalDate d = LocalDate.now();
        Month m = d.getMonth();
        int day = d.getDayOfMonth();
        if (m == Month.DECEMBER && day <= 26) return Season.CHRISTMAS;
        if (m == Month.DECEMBER || m == Month.JANUARY || m == Month.FEBRUARY) return Season.WINTER;
        if (m == Month.MARCH || m == Month.APRIL || m == Month.MAY) return Season.SPRING;
        if (m == Month.JUNE || m == Month.JULY || m == Month.AUGUST) return Season.SUMMER;
        if ((m == Month.OCTOBER && day >= 25) || (m == Month.NOVEMBER && day <= 2)) return Season.HALLOWEEN;
        return Season.AUTUMN;
    }

    public static int bg()        { return season().bg; }
    public static int sidebar()   { return season().sidebar; }
    public static int card()      { return season().card; }
    public static int hover()     { return season().hover; }
    public static int border()    { return season().border; }
    public static int secondary() { return season().secondary; }

    public static int accent() {
        Season s = season();
        if (ClientSettings.seasonalAccent && s != Season.NEUTRAL) {
            return s.accent;
        }
        return ClientSettings.COLORS[ClientSettings.menuColor];
    }

    public static int accentHover() { return mix(accent(), 0xFFFFFFFF, 0.25f); }

    public static String seasonBadgeLabel() {
        return Component.translatable("bsbeconomy.season.badge." + season().key).getString();
    }

    /** Mischt zwei Farben (t = Anteil von b). */
    public static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, aa = a >>> 24;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255, ba = b >>> 24;
        return ((int) (aa + (ba - aa) * t) << 24)
                | ((int) (ar + (br - ar) * t) << 16)
                | ((int) (ag + (bg - ag) * t) << 8)
                | (int) (ab + (bb - ab) * t);
    }

    /** Multipliziert die Transparenz einer ARGB-Farbe mit p (0..1). */
    public static int alpha(int argb, float p) {
        int a = (int) ((argb >>> 24) * Math.max(0f, Math.min(1f, p)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /** Abgerundetes Rechteck mit Standard-Radius (weiche, runde Ecken ohne Pixel-Treppen). */
    public static void round(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        round(g, x1, y1, x2, y2, 7, color);
    }

    /** Pill-Form (maximale Rundung fuer kleine Badges, Knoepfe und Fortschrittsbalken). */
    public static void pill(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        int r = Math.max(1, Math.min(x2 - x1, y2 - y1) / 2);
        round(g, x1, y1, x2, y2, r, color);
    }

    /**
     * Zeichnet ein glattes, abgerundetes Rechteck mit Anti-Aliasing-Kanten (kein Pixel-Stil).
     * Scanline-Verfahren ohne ueberlappende Pixel, sodass Alpha-Transparenz sauber bleibt.
     */
    public static void round(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int radius, int color) {
        int w = x2 - x1;
        int h = y2 - y1;
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r <= 1) {
            g.fill(x1, y1, x2, y2, color);
            return;
        }
        // Mittelteil ohne Ecken in einem einzigen Fill
        if (h > 2 * r) {
            g.fill(x1, y1 + r, x2, y2 - r, color);
        }
        // Obere & untere abgerundete Zeilen mit Subpixel-Deckung an den Aussenkanten
        for (int row = 0; row < r; row++) {
            double dy = r - row - 0.5;
            double dx = Math.sqrt(Math.max(0.0, (double) r * r - dy * dy));
            int inset = (int) Math.ceil(r - dx);
            float cov = (float) Math.max(0.0, Math.min(1.0, dx - (r - inset)));
            int lx = x1 + inset;
            int rx = x2 - inset;
            if (lx < rx) {
                g.fill(lx, y1 + row, rx, y1 + row + 1, color);
                g.fill(lx, y2 - row - 1, rx, y2 - row, color);
            }
            if (cov > 0.04f && inset > 0 && lx - 1 < rx + 1) {
                int edge = alpha(color, cov);
                g.fill(lx - 1, y1 + row, lx, y1 + row + 1, edge);
                g.fill(rx, y1 + row, rx + 1, y1 + row + 1, edge);
                g.fill(lx - 1, y2 - row - 1, lx, y2 - row, edge);
                g.fill(rx, y2 - row - 1, rx + 1, y2 - row, edge);
            }
        }
    }

    /** Moderne Karte mit weichem Schatten/Rahmen und runden Ecken. */
    public static void card(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int radius, int fillColor, int borderColor) {
        if ((borderColor >>> 24) > 0) {
            round(g, x1 - 1, y1 - 1, x2 + 1, y2 + 1, radius + 1, borderColor);
        }
        round(g, x1, y1, x2, y2, radius, fillColor);
    }

    /** Glatter gefuellter Kreis mit weichen Kanten (kein quadratischer Punkt). */
    public static void circle(GuiGraphicsExtractor g, int cx, int cy, float radius, int color) {
        if (radius <= 0f || (color >>> 24) == 0) return;
        int ir = (int) Math.ceil(radius);
        for (int dy = -ir; dy <= ir; dy++) {
            double yOff = dy + 0.5;
            if (Math.abs(yOff) >= radius) continue;
            double dx = Math.sqrt(radius * radius - yOff * yOff);
            int half = (int) Math.floor(dx);
            float cov = (float) Math.max(0.0, Math.min(1.0, dx - half));
            int py = cy + dy;
            if (half > 0) {
                g.fill(cx - half, py, cx + half + 1, py + 1, color);
            } else {
                g.fill(cx, py, cx + 1, py + 1, color);
            }
            if (cov > 0.05f) {
                int edge = alpha(color, cov);
                g.fill(cx - half - 1, py, cx - half, py + 1, edge);
                g.fill(cx + half + 1, py, cx + half + 2, py + 1, edge);
            }
        }
    }

    /** Glatter Ring (z. B. fuer Live-Karte oder Markierungen). */
    public static void ring(GuiGraphicsExtractor g, int cx, int cy, float radius, float thickness, int color) {
        if (radius <= 0f || thickness <= 0f || (color >>> 24) == 0) return;
        float rIn = Math.max(0f, radius - thickness);
        int ir = (int) Math.ceil(radius) + 1;
        for (int dy = -ir; dy <= ir; dy++) {
            for (int dx = -ir; dx <= ir; dx++) {
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d >= rIn - 0.7f && d <= radius + 0.7f) {
                    float outerCov = Math.max(0f, Math.min(1f, radius + 0.5f - d));
                    float innerCov = rIn <= 0f ? 1f : Math.max(0f, Math.min(1f, d - (rIn - 0.5f)));
                    float cov = Math.min(outerCov, innerCov);
                    if (cov > 0.05f) {
                        g.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, alpha(color, cov));
                    }
                }
            }
        }
    }

    /** Dezente saisonale Partikel und Lichtstimmung im Hintergrund des Menues. */
    public static void renderSeasonBackdrop(GuiGraphicsExtractor g, int w, int h, int sidebarW, long now, float alphaScale) {
        Season s = season();
        if (s == Season.NEUTRAL || alphaScale <= 0.05f) return;

        // Sanfter Farbverlauf am oberen Rand passend zur Jahreszeit
        int topGlow = switch (s) {
            case CHRISTMAS -> 0x26E63946;
            case WINTER -> 0x2456CCF2;
            case SPRING -> 0x22F48FB1;
            case SUMMER -> 0x26FFB703;
            case AUTUMN -> 0x24F4722B;
            case HALLOWEEN -> 0x28A78BFA;
            default -> 0x00000000;
        };
        g.fillGradient(sidebarW, 0, w, Math.min(110, h / 3), alpha(topGlow, alphaScale), 0x00000000);

        // Weihnachtliche Lichterkette dezent oben im Inhaltsbereich
        if (s == Season.CHRISTMAS) {
            int[] lights = {0xFFE63946, 0xFFFFD166, 0xFF3DD68C, 0xFF56CCF2};
            int step = 28;
            for (int lx = sidebarW + 18, idx = 0; lx < w - 18; lx += step, idx++) {
                int ly = 2 + (int) (Math.sin(idx * 0.9) * 1.5 + 1.5);
                float twinkle = 0.45f + 0.55f * (float) (0.5 + 0.5 * Math.sin(now / 380.0 + idx * 1.3));
                int col = lights[idx % lights.length];
                circle(g, lx, ly, 3.2f, alpha(col, 0.22f * twinkle * alphaScale));
                circle(g, lx, ly, 1.5f, alpha(col, 0.85f * twinkle * alphaScale));
            }
        }

        // Weiche schwebende Partikel (Schnee, Blueten, Gluehwuermchen, Herbstlaub)
        int count = 20;
        int spanW = Math.max(100, w - sidebarW);
        for (int i = 0; i < count; i++) {
            double t = (now / 1000.0);
            double seedX = ((i * 73 + 19) % 100) / 100.0;
            double seedY = ((i * 41 + 7) % 100) / 100.0;
            double speed = 0.035 + (i % 5) * 0.012;
            int px;
            int py;
            if (s == Season.SUMMER || s == Season.HALLOWEEN) {
                // Gluehwuermchen / Irrlichter schweben sanft aufwaerts
                px = sidebarW + (int) ((seedX * spanW + Math.sin(t * 0.9 + i) * 18 + spanW) % spanW);
                py = h - 10 - (int) (((seedY + t * speed * 0.65) % 1.0) * (h - 20));
            } else {
                // Schnee / Blueten / Blaetter rieseln sanft herab
                px = sidebarW + (int) ((seedX * spanW + Math.sin(t * 0.8 + i * 1.1) * 16 + spanW) % spanW);
                py = (int) (((seedY + t * speed) % 1.0) * h);
            }
            int col = switch (s) {
                case CHRISTMAS, WINTER -> (i % 3 == 0 ? 0xFFB8E8FF : 0xFFFFFFFF);
                case SPRING -> (i % 2 == 0 ? 0xFFF9A8D4 : 0xFFFDE68A);
                case SUMMER -> (i % 2 == 0 ? 0xFFFFD166 : 0xFF4CC9F0);
                case AUTUMN -> switch (i % 3) {
                    case 0 -> 0xFFF4722B;
                    case 1 -> 0xFFFFB703;
                    default -> 0xFFE0533C;
                };
                case HALLOWEEN -> (i % 2 == 0 ? 0xFFFF8800 : 0xFFB589FF);
                default -> 0xFFFFFFFF;
            };
            float pulse = s == Season.SUMMER || s == Season.HALLOWEEN
                    ? (0.3f + 0.55f * (float) (0.5 + 0.5 * Math.sin(t * 2.2 + i * 1.7)))
                    : (0.28f + 0.16f * (i % 3));
            float r = (s == Season.AUTUMN || s == Season.SPRING) ? 2.2f : 1.7f;
            circle(g, px, py, r, alpha(col, pulse * alphaScale));
        }
    }
}
