package com.bsbeconomy.client;

import com.bsbeconomy.Packets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Benachrichtigungs-Overlay im Desktop-Stil inkl. Ja/Nein-Buttons fuer Gilden-Einladungen. */
public final class EconomyNotifications {
    private EconomyNotifications() {}

    private record Notice(Component title, Component message, String sender, boolean player, long created) {}

    private static final Deque<Notice> QUEUE = new ArrayDeque<>();
    private static final long LIFE_MS = 5600L;
    private static final int W = 224;
    private static final int MIN_H = 44;
    private static final int GAP = 5;
    private static final int MARGIN = 8;
    private static final int TEXT_LEFT = 36;
    private static final int TEXT_RIGHT_PAD = 10;
    private static boolean prevMouseDown = false;

    public static synchronized void self(String title, String message) {
        add(Component.literal(title == null ? "" : title), Component.literal(message == null ? "" : message), "", false);
    }

    public static synchronized void self(Component title, Component message) {
        add(title == null ? Component.empty() : title, message == null ? Component.empty() : message, "", false);
    }

    public static synchronized void player(String sender, String message) {
        add(Component.translatable("bsbeconomy.notify.dm_title"),
                Component.literal(message == null ? "" : message),
                sender == null ? "" : sender, true);
    }

    private static void add(Component title, Component message, String sender, boolean player) {
        QUEUE.addFirst(new Notice(title, message, sender, player, System.currentTimeMillis()));
        while (QUEUE.size() > 4) QUEUE.removeLast();
    }

    private static String fit(Font font, String value, int width) {
        String s = value == null ? "" : value.replace('\n', ' ').trim();
        if (font.width(s) <= width) return s;
        while (s.length() > 1 && font.width(s + "..") > width) s = s.substring(0, s.length() - 1);
        return s + "..";
    }

    private static List<String> wrap(Font font, String raw, int maxWidth) {
        List<String> out = new ArrayList<>();
        String normalized = raw == null ? "" : raw.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (normalized.isEmpty()) {
            out.add("");
            return out;
        }
        for (String paragraph : normalized.split("\n")) {
            String p = paragraph.trim();
            if (p.isEmpty()) {
                out.add("");
                continue;
            }
            String[] words = p.split(" ");
            StringBuilder line = new StringBuilder();
            for (String word : words) {
                if (word.isEmpty()) continue;
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (font.width(candidate) <= maxWidth) {
                    line = new StringBuilder(candidate);
                } else {
                    if (!line.isEmpty()) {
                        out.add(line.toString());
                        line = new StringBuilder();
                    }
                    if (font.width(word) > maxWidth) {
                        StringBuilder part = new StringBuilder();
                        for (int i = 0; i < word.length(); i++) {
                            char ch = word.charAt(i);
                            if (!part.isEmpty() && font.width(part.toString() + ch) > maxWidth) {
                                out.add(part.toString());
                                part = new StringBuilder();
                            }
                            part.append(ch);
                        }
                        if (!part.isEmpty()) line.append(part);
                    } else {
                        line.append(word);
                    }
                }
            }
            if (!line.isEmpty()) out.add(line.toString());
        }
        if (out.isEmpty()) out.add("");
        return out;
    }

    public static synchronized void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ClientGuildBridge.initClientReceivers();
        ClientSettings.load(mc);

        long now = System.currentTimeMillis();
        QUEUE.removeIf(n -> now - n.created() > LIFE_MS);

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int base = MARGIN + (ClientEconomyState.tpaFrom != null ? TpaHud.HEIGHT + GAP + 2 : 0);
        int yCursor = sh - base;
        int maxTextW = W - TEXT_LEFT - TEXT_RIGHT_PAD;
        int lineStep = mc.font.lineHeight + 2;

        // Gilden-Einladungs-Box mit zwei klickbaren Knoepfen: "Ja, ich will" / "Nein"
        if (ClientGuildBridge.hasActiveInvite()) {
            int boxH = 62;
            int x = sw - W - MARGIN;
            int y = yCursor - boxH;
            yCursor = y - GAP;

            int accent = Theme.accent();
            Theme.card(g, x, y, x + W, y + boxH, 0,
                    Theme.alpha(Theme.card(), 0.96f),
                    Theme.alpha(accent, 0.85f));
            Theme.pill(g, x, y, x + 3, y + boxH, accent);

            String title = Component.translatable("bsbeconomy.guild.invite_title").getString();
            String msg = Component.translatable("bsbeconomy.guild.invite_msg",
                    ClientGuildBridge.pendingInviteFrom, ClientGuildBridge.pendingInviteGuildName).getString();
            g.text(mc.font, fit(mc.font, title, W - 16), x + 10, y + 7, accent, true);
            g.text(mc.font, fit(mc.font, msg, W - 16), x + 10, y + 19, Theme.TEXT, false);

            int btnY = y + 36;
            int btnW = (W - 26) / 2;
            int yesX = x + 10;
            int noX = yesX + btnW + 6;

            double rawMx = mc.mouseHandler.xpos() * sw / Math.max(1, mc.getWindow().getScreenWidth());
            double rawMy = mc.mouseHandler.ypos() * sh / Math.max(1, mc.getWindow().getScreenHeight());
            boolean hoverYes = rawMx >= yesX && rawMx < yesX + btnW && rawMy >= btnY && rawMy < btnY + 18;
            boolean hoverNo = rawMx >= noX && rawMx < noX + btnW && rawMy >= btnY && rawMy < btnY + 18;

            Theme.card(g, yesX, btnY, yesX + btnW, btnY + 18, 0,
                    hoverYes ? Theme.GREEN : Theme.alpha(Theme.GREEN, 0.80f), Theme.GREEN);
            String yesLabel = Component.translatable("bsbeconomy.guild.invite_yes").getString();
            g.text(mc.font, fit(mc.font, yesLabel, btnW - 6),
                    yesX + (btnW - mc.font.width(fit(mc.font, yesLabel, btnW - 6))) / 2, btnY + 5, 0xFF0D1117, false);

            Theme.card(g, noX, btnY, noX + btnW, btnY + 18, 0,
                    hoverNo ? Theme.HEALTH : Theme.hover(), Theme.border());
            String noLabel = Component.translatable("bsbeconomy.guild.invite_no").getString();
            g.text(mc.font, fit(mc.font, noLabel, btnW - 6),
                    noX + (btnW - mc.font.width(fit(mc.font, noLabel, btnW - 6))) / 2, btnY + 5, Theme.TEXT, false);

            long win = mc.getWindow().getWindow();
            boolean mouseDown = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            if (mouseDown && !prevMouseDown) {
                if (hoverYes) {
                    ClientPlayNetworking.send(new Packets.GuildInviteRespond(true));
                    ClientGuildBridge.clearInvite();
                } else if (hoverNo) {
                    ClientPlayNetworking.send(new Packets.GuildInviteRespond(false));
                    ClientGuildBridge.clearInvite();
                }
            }
            prevMouseDown = mouseDown;
        }

        if (QUEUE.isEmpty()) return;

        for (Notice n : QUEUE) {
            long age = now - n.created();
            float life = Math.max(0f, 1f - age / (float) LIFE_MS);
            float t = Math.min(1f, age / 220f);
            float ease = 1f - (1f - t) * (1f - t) * (1f - t);
            float fade = Math.min(1f, life * 6f);

            List<String> lines = wrap(mc.font, n.message().getString(), maxTextW);
            int contentH = 8 + 13 + lines.size() * lineStep + 8;
            int boxH = Math.max(MIN_H, contentH);
            int x = sw - W - MARGIN + (int) ((1f - ease) * (W + MARGIN + 8));
            int y = yCursor - boxH;
            yCursor = y - GAP;
            if (y < 4) break;

            int accent = n.player() ? 0xFF58A6FF : Theme.accent();
            Theme.card(g, x, y, x + W, y + boxH, 0,
                    Theme.alpha(Theme.card(), 0.94f * fade),
                    Theme.alpha(Theme.mix(Theme.border(), accent, 0.45f), 0.8f * fade));
            Theme.pill(g, x, y, x + 3, y + boxH, Theme.alpha(accent, fade));

            int badgeX = x + 10;
            int badgeY = y + boxH / 2 - 8;
            Theme.card(g, badgeX, badgeY, badgeX + 16, badgeY + 16, 0,
                    Theme.alpha(accent, fade), Theme.alpha(accent, fade));
            String badge = n.player() ? (n.sender().isEmpty() ? "?" : n.sender().substring(0, 1).toUpperCase()) : "!";
            g.text(mc.font, badge, badgeX + 8 - mc.font.width(badge) / 2, badgeY + 4,
                    Theme.alpha(0xFF0D1117, fade), false);

            String heading = n.player() ? n.sender() : n.title().getString();
            g.text(mc.font, fit(mc.font, heading, maxTextW), x + TEXT_LEFT, y + 8, Theme.alpha(Theme.TEXT, fade), true);

            int textY = y + 21;
            for (String line : lines) {
                g.text(mc.font, line, x + TEXT_LEFT, textY, Theme.alpha(0xFFB8C0D4, fade), false);
                textY += lineStep;
            }

            int bw = Math.max(2, (int) ((W - 6) * life));
            Theme.pill(g, x + 3, y + boxH - 2, x + 3 + bw, y + boxH, Theme.alpha(accent, 0.85f * fade));
        }
    }
}
