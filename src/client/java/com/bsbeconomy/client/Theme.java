package com.bsbeconomy.client;

import java.time.LocalDate;
import java.time.Month;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Modernes Computer-Programm-Theme: flache Fensterflaechen, feine 1px-Rahmen,
 * System-Statusleisten und klare Geometrie ohne Pixel-Look.
 */
public final class Theme {
    private Theme() {}

    public enum Season {
        NEUTRAL, SPRING, SUMMER, AUTUMN, WINTER, CHRISTMAS
    }

    public static final int TEXT = 0xFFE6EDF3;
    public static final int MUTED = 0xFF8B949E;
    public static final int GREEN = 0xFF3FB950;
    public static final int HEALTH = 0xFFF85149;
    public static final int FOOD = 0xFFD29922;
    public static final int CYAN = 0xFF58A6FF;

    public static int bg() {
        return 0xFF0D1117;
    }

    public static int sidebar() {
        return 0xFF161B22;
    }

    public static int card() {
        return 0xFF1C2128;
    }

    public static int hover() {
        return 0xFF262C36;
    }

    public static int border() {
        return 0xFF30363D;
    }

    public static int accent() {
        if (ClientSettings.seasonalAccent) {
            return switch (season()) {
                case SPRING -> 0xFF3FB950;
                case SUMMER -> 0xFF39C5CF;
                case AUTUMN -> 0xFFE38B3D;
                case WINTER -> 0xFF58A6FF;
                case CHRISTMAS -> 0xFFF85149;
                case NEUTRAL -> baseColor();
            };
        }
        return baseColor();
    }

    public static int accentHover() {
        return mix(accent(), 0xFFFFFFFF, 0.16f);
    }

    private static int baseColor() {
        int idx = Math.max(0, Math.min(ClientSettings.COLORS.length - 1, ClientSettings.menuColor));
        return ClientSettings.COLORS[idx];
    }

    public static int alpha(int argb, float factor) {
        float clamped = Math.max(0f, Math.min(1f, factor));
        int baseAlpha = (argb >>> 24) & 0xFF;
        int outAlpha = Math.round(baseAlpha * clamped);
        return (outAlpha << 24) | (argb & 0x00FFFFFF);
    }

    public static int mix(int c1, int c2, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >>> 16) & 0xFF, g2 = (c2 >>> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * k);
        int r = Math.round(r1 + (r2 - r1) * k);
        int g = Math.round(g1 + (g2 - g1) * k);
        int b = Math.round(b1 + (b2 - b1) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Saubere, flache Fensterflaeche im Computer-Programm-Stil (ohne Pixel-Ecken). */
    public static void round(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int radius, int fill) {
        g.fill(x0, y0, x1, y1, fill);
    }

    public static void round(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int fill) {
        g.fill(x0, y0, x1, y1, fill);
    }

    /** Modul-Container mit flacher Fuellung und feinem 1px-Rahmen. */
    public static void card(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int radius, int fill, int outline) {
        g.fill(x0, y0, x1, y1, fill);
        if (x1 - x0 >= 2 && y1 - y0 >= 2) {
            g.fill(x0, y0, x1, y0 + 1, outline);
            g.fill(x0, y1 - 1, x1, y1, outline);
            g.fill(x0, y0 + 1, x0 + 1, y1 - 1, outline);
            g.fill(x1 - 1, y0 + 1, x1, y1 - 1, outline);
        }
    }

    /** Lineare Fortschritts- oder Trennleiste im System-Stil. */
    public static void pill(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int fill) {
        g.fill(x0, y0, x1, y1, fill);
    }

    /** Dezenter Status-Indikator als klares System-Quadrat. */
    public static void circle(GuiGraphicsExtractor g, int cx, int cy, float radius, int fill) {
        int r = Math.max(2, Math.round(radius));
        g.fill(cx - r, cy - r, cx + r, cy + r, fill);
    }

    public static void ring(GuiGraphicsExtractor g, int cx, int cy, float radius, float thickness, int fill) {
        int outer = Math.max(1, Math.round(radius));
        int inner = Math.max(0, Math.round(radius - thickness));
        for (int y = -outer; y <= outer; y++) {
            int outerX = (int) Math.sqrt(outer * outer - y * y);
            int innerX = Math.abs(y) < inner ? (int) Math.sqrt(inner * inner - y * y) : 0;
            if (Math.abs(y) >= inner) {
                g.fill(cx - outerX, cy + y, cx + outerX + 1, cy + y + 1, fill);
            } else {
                g.fill(cx - outerX, cy + y, cx - innerX, cy + y + 1, fill);
                g.fill(cx + innerX + 1, cy + y, cx + outerX + 1, cy + y + 1, fill);
            }
        }
    }

    /** Feines technisches Arbeitsbereich-Raster im Hintergrund. */
    public static void renderSeasonBackdrop(GuiGraphicsExtractor g, int w, int h, int sidebarW, long now, float p) {
        int gridColor = alpha(border(), 0.22f * p);
        int step = 28;
        for (int gx = sidebarW + step; gx < w; gx += step) {
            g.fill(gx, 0, gx + 1, h, gridColor);
        }
        for (int gy = step; gy < h; gy += step) {
            g.fill(sidebarW, gy, w, gy + 1, gridColor);
        }
    }

    public static Season season() {
        int mode = ClientSettings.seasonMode;
        if (mode == 1) return Season.SPRING;
        if (mode == 2) return Season.SUMMER;
        if (mode == 3) return Season.AUTUMN;
        if (mode == 4) return Season.WINTER;
        if (mode == 5) return Season.CHRISTMAS;
        LocalDate d = LocalDate.now();
        if (d.getMonth() == Month.DECEMBER && d.getDayOfMonth() >= 15) return Season.CHRISTMAS;
        return switch (d.getMonth()) {
            case MARCH, APRIL, MAY -> Season.SPRING;
            case JUNE, JULY, AUGUST -> Season.SUMMER;
            case SEPTEMBER, OCTOBER, NOVEMBER -> Season.AUTUMN;
            case DECEMBER, JANUARY, FEBRUARY -> Season.WINTER;
        };
    }

    public static String seasonBadgeLabel() {
        return Component.translatable("bsbeconomy.season." + season().name().toLowerCase()).getString();
    }
}
