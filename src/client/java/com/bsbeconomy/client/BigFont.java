package com.bsbeconomy.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Kleine 3x5-Pixelschrift fuer grosse Zahlen (Glücksrad, Spielstand). Keine Schriftart noetig, immer scharf. */
public final class BigFont {
    private BigFont() {}

    private static final Map<Character, String[]> G = new HashMap<>();
    private static void def(char c, String... rows) { G.put(c, rows); }
    static {
        def('0', "###", "#.#", "#.#", "#.#", "###");
        def('1', ".#.", "##.", ".#.", ".#.", "###");
        def('2', "###", "..#", "###", "#..", "###");
        def('3', "###", "..#", "###", "..#", "###");
        def('4', "#.#", "#.#", "###", "..#", "..#");
        def('5', "###", "#..", "###", "..#", "###");
        def('6', "###", "#..", "###", "#.#", "###");
        def('7', "###", "..#", "..#", "..#", "..#");
        def('8', "###", "#.#", "###", "#.#", "###");
        def('9', "###", "#.#", "###", "..#", "###");
        def('+', "...", ".#.", "###", ".#.", "...");
        def('-', "...", "...", "###", "...", "...");
        def('.', "...", "...", "...", "...", ".#.");
        def(' ', "...", "...", "...", "...", "...");
        def('J', "..#", "..#", "..#", "#.#", "###");
        def('A', ".#.", "#.#", "###", "#.#", "#.#");
        def('C', "###", "#..", "#..", "#..", "###");
        def('K', "#.#", "#.#", "##.", "#.#", "#.#");
        def('P', "###", "#.#", "###", "#..", "#..");
        def('O', "###", "#.#", "#.#", "#.#", "###");
        def('T', "###", ".#.", ".#.", ".#.", ".#.");
        def('M', "#.#", "###", "###", "#.#", "#.#");
        def('I', "###", ".#.", ".#.", ".#.", "###");
        def('/', "..#", "..#", ".#.", "#..", "#..");
    }

    public static int width(String s, int scale) {
        return s.isEmpty() ? 0 : s.length() * 4 * scale - scale;
    }

    public static int height(int scale) { return 5 * scale; }

    /** Zeichnet Text mit Schatten; x ist die linke Kante. */
    public static void draw(GuiGraphicsExtractor g, String s, int x, int y, int scale, int color) {
        draw(g, s, x + scale, y + scale, scale, 0xAA000000, false);
        draw(g, s, x, y, scale, color, true);
    }

    private static void draw(GuiGraphicsExtractor g, String s, int x, int y, int scale, int color, boolean main) {
        int cx = x;
        for (int i = 0; i < s.length(); i++) {
            String[] rows = G.get(Character.toUpperCase(s.charAt(i)));
            if (rows != null) {
                for (int r = 0; r < 5; r++) {
                    for (int c = 0; c < 3; c++) {
                        if (rows[r].charAt(c) == '#') g.fill(cx + c * scale, y + r * scale, cx + (c + 1) * scale, y + (r + 1) * scale, color);
                    }
                }
            }
            cx += 4 * scale;
        }
    }

    public static void drawCentered(GuiGraphicsExtractor g, String s, int centerX, int y, int scale, int color) {
        draw(g, s, centerX - width(s, scale) / 2, y, scale, color);
    }

    /** 1234567 -> "1.234.567" */
    public static String number(long v) {
        String raw = Long.toString(Math.abs(v));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            if (i > 0 && (raw.length() - i) % 3 == 0) sb.append('.');
            sb.append(raw.charAt(i));
        }
        return (v < 0 ? "-" : "") + sb;
    }
}
