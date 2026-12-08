package com.bsbeconomy.client;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Eigenes, nicht-vanillaartiges Benachrichtigungs-Overlay unten rechts. */
public final class EconomyNotifications {
    private EconomyNotifications() {}
    private record Notice(String title, String message, String sender, boolean player, long created) {}
    private static final Deque<Notice> QUEUE = new ArrayDeque<>();
    private static final long LIFE_MS = 5200L;

    public static synchronized void self(String title, String message) { add(title, message, "", false); }
    public static synchronized void player(String sender, String message) { add("Nachricht", message, sender, true); }
    private static void add(String title, String message, String sender, boolean player) {
        QUEUE.addFirst(new Notice(title, message, sender, player, System.currentTimeMillis()));
        while (QUEUE.size() > 4) QUEUE.removeLast();
    }
    private static String fit(Minecraft mc, String value, int width) {
        String s = value == null ? "" : value.replace('\n', ' ');
        while (!s.isEmpty() && mc.font.width(s) > width) s = s.substring(0, s.length() - 1);
        return s;
    }
    public static synchronized void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        long now = System.currentTimeMillis();
        QUEUE.removeIf(n -> now - n.created() > LIFE_MS);
        int index = 0;
        for (Notice n : QUEUE) {
            float life = Math.max(0f, 1f - (now - n.created()) / (float)LIFE_MS);
            float slide = Math.min(1f, (now - n.created()) / 180f);
            int x = mc.getWindow().getGuiScaledWidth() - 206 + (int)((1f - slide) * 205f);
            int y = mc.getWindow().getGuiScaledHeight() - 58 - index * 48;
            int alpha = (int)(238 * Math.min(1f, life * 5f));
            int bg = (alpha << 24) | 0x151925;
            int card = (alpha << 24) | 0x252B3A;
            int accent = (alpha << 24) | (n.player() ? 0x65D6C5 : 0xA78BFA);
            Theme.round(g, x, y, x + 198, y + 42, bg);
            Theme.round(g, x + 1, y + 1, x + 197, y + 41, card);
            g.fill(x + 1, y + 7, x + 3, y + 35, accent);
            Theme.round(g, x + 9, y + 9, x + 34, y + 34, accent);
            String badge = n.player() ? (n.sender().isEmpty() ? "?" : n.sender().substring(0, 1).toUpperCase()) : "!";
            g.text(mc.font, badge, x + 17 - mc.font.width(badge) / 2, y + 17 - mc.font.lineHeight / 2, 0xFFFFFFFF, true);
            String heading = n.player() ? n.sender() : n.title();
            g.text(mc.font, fit(mc, heading, 154), x + 42, y + 8, 0xFFF2F4FA, true);
            g.text(mc.font, fit(mc, n.message(), 154), x + 42, y + 23, 0xFFB8C0D4, false);
            index++;
        }
    }
}
