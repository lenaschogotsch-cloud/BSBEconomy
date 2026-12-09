package com.bsbeconomy.client;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Eigenes Benachrichtigungs-Overlay unten rechts (gleitet von rechts ein, Restzeit-Balken). */
public final class EconomyNotifications {
    private EconomyNotifications() {}
    private record Notice(String title, String message, String sender, boolean player, long created) {}
    private static final Deque<Notice> QUEUE = new ArrayDeque<>();
    private static final long LIFE_MS = 5200L;
    private static final int W = 206, H = 44, GAP = 4, MARGIN = 8;

    public static synchronized void self(String title, String message) { add(title, message, "", false); }
    public static synchronized void player(String sender, String message) { add("Nachricht", message, sender, true); }
    private static void add(String title, String message, String sender, boolean player) {
        QUEUE.addFirst(new Notice(title, message, sender, player, System.currentTimeMillis()));
        while (QUEUE.size() > 4) QUEUE.removeLast();
    }
    private static String fit(Minecraft mc, String value, int width) {
        String s = value == null ? "" : value.replace('\n', ' ');
        if (mc.font.width(s) <= width) return s;
        while (s.length() > 1 && mc.font.width(s + "..") > width) s = s.substring(0, s.length() - 1);
        return s + "..";
    }

    public static synchronized void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ClientSettings.load(mc);
        long now = System.currentTimeMillis();
        QUEUE.removeIf(n -> now - n.created() > LIFE_MS);
        int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
        // Liegt das TPA-Popup unten rechts, werden die Meldungen darueber gestapelt (nichts ueberlappt).
        int base = MARGIN + (ClientEconomyState.tpaFrom != null ? TpaHud.HEIGHT + GAP + 2 : 0);
        int index = 0;
        for (Notice n : QUEUE) {
            long age = now - n.created();
            float life = Math.max(0f, 1f - age / (float) LIFE_MS);
            float t = Math.min(1f, age / 260f);
            float ease = 1f - (1f - t) * (1f - t) * (1f - t);           // easeOutCubic
            float fade = Math.min(1f, life * 6f);
            int x = sw - W - MARGIN + (int) ((1f - ease) * (W + MARGIN + 6));
            int y = sh - base - H - index * (H + GAP);
            int accent = n.player() ? 0xFF65D6C5 : Theme.accent();

            Theme.round(g, x, y, x + W, y + H, Theme.alpha(0xFF151925, 0.94f * fade));
            Theme.round(g, x + 1, y + 1, x + W - 1, y + H - 1, Theme.alpha(0xFF222838, 0.94f * fade));
            g.fill(x + 1, y + 7, x + 3, y + H - 7, Theme.alpha(accent, fade));
            // Badge mit kleinem Puls beim Erscheinen
            int pulse = age < 400 ? (int) (Math.sin(age / 400.0 * Math.PI) * 2) : 0;
            Theme.round(g, x + 9 - pulse, y + 10 - pulse, x + 34 + pulse, y + 35 + pulse, Theme.alpha(accent, fade));
            String badge = n.player() ? (n.sender().isEmpty() ? "?" : n.sender().substring(0, 1).toUpperCase()) : "!";
            g.text(mc.font, badge, x + 21 - mc.font.width(badge) / 2, y + 18, Theme.alpha(0xFF10131B, fade), false);
            String heading = n.player() ? n.sender() : n.title();
            g.text(mc.font, fit(mc, heading, W - 52), x + 42, y + 9, Theme.alpha(0xFFF2F4FA, fade), true);
            g.text(mc.font, fit(mc, n.message(), W - 52), x + 42, y + 23, Theme.alpha(0xFFB8C0D4, fade), false);
            // Restzeit-Balken
            int bw = (int) ((W - 14) * life);
            g.fill(x + 7, y + H - 4, x + 7 + bw, y + H - 3, Theme.alpha(accent, 0.8f * fade));
            index++;
        }
    }
}
