package com.bsbeconomy.client;

import com.bsbeconomy.Money;
import java.time.LocalTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Scoreboard im Desktop-Widget-Stil mit Gilden-Badge, kombiniertem Gilden-Geld und Gefaengnis-Sperre. */
public final class EconomyHud {
    private EconomyHud() {}

    private static final int W = 158, MARGIN = 6;
    private static double shownBalance = -1;
    private static long lastNano = 0L;
    private static long flashUntil = 0L;
    private static int flashColor = Theme.GREEN;

    private static String tr(String key, Object... args) {
        return Component.translatable("bsbeconomy." + key, args).getString();
    }

    public static int height() {
        int h = 66;
        if (ClientGuildBridge.debt > 0) h += 12;
        if (ClientGuildBridge.jailed) h += 14;
        return h;
    }

    public static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ClientGuildBridge.initClientReceivers();
        ClientSettings.load(mc);

        // Wenn im Gefaengnis: auch ein eventuell offenes Menue sofort schliessen
        if (ClientGuildBridge.jailed && mc.gui.screen() != null) {
            mc.gui.setScreen(null);
        }

        if (!ClientSettings.scoreboard && !ClientGuildBridge.jailed) return;
        if (mc.gui.screen() instanceof EconomyScreen) return;

        long now = System.currentTimeMillis();
        long target = ClientEconomyState.balance;
        if (shownBalance < 0) shownBalance = target;
        long nano = System.nanoTime();
        float dt = lastNano == 0 ? 0.016f : Math.min(0.1f, (nano - lastNano) / 1_000_000_000f);
        lastNano = nano;
        if (Math.round(shownBalance) != target) {
            flashColor = target > shownBalance ? Theme.GREEN : Theme.HEALTH;
            flashUntil = now + 450;
            double diff = target - shownBalance;
            shownBalance += Math.abs(diff) < 1.5 ? diff : diff * Math.min(1f, dt * 7f);
        }

        int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
        int corner = ClientSettings.scoreboardCorner;
        int h = height();
        int px = (corner == 0 || corner == 2) ? MARGIN : sw - W - MARGIN;
        int py = (corner <= 1) ? MARGIN : sh - h - MARGIN - 22;
        draw(g, mc, px, py, now);
    }

    public static void draw(GuiGraphicsExtractor g, Minecraft mc, int px, int py, long now) {
        int accent = ClientGuildBridge.jailed ? Theme.HEALTH : Theme.accent();
        int h = height();
        Theme.card(g, px, py, px + W, py + h, 0,
                Theme.alpha(Theme.card(), 0.94f),
                Theme.alpha(accent, 0.70f));
        Theme.pill(g, px, py, px + 3, py + h, accent);

        // Kopfzeile + Gilden-Badge
        String name = ClientEconomyState.displayName;
        int rightCursor = px + W - 6;

        if (ClientGuildBridge.guildName != null && !ClientGuildBridge.guildName.isEmpty()) {
            String badge = "[" + fit(mc, ClientGuildBridge.guildName, 56) + "]";
            int bw = mc.font.width(badge) + 6;
            int bx = rightCursor - bw;
            Theme.card(g, bx, py + 4, rightCursor, py + 15, 0,
                    Theme.alpha(accent, 0.20f), Theme.alpha(accent, 0.85f));
            g.text(mc.font, badge, bx + 3, py + 6, accent, true);
            rightCursor = bx - 4;
        }

        if (ClientEconomyState.rank > 0) {
            String r = tr(ClientEconomyState.rank >= 2 ? "rank.owner" : "rank.admin").toUpperCase();
            int rw = mc.font.width(r);
            if (rightCursor - rw > px + 46) {
                g.text(mc.font, r, rightCursor - rw, py + 6,
                        ClientEconomyState.rank >= 2 ? 0xFFFFC857 : accent, true);
                rightCursor -= (rw + 4);
            }
        }

        g.text(mc.font, fit(mc, name, Math.max(36, rightCursor - (px + 8))), px + 8, py + 6, accent, true);

        // Kontostand
        boolean flash = now < flashUntil;
        String money = Money.format(Math.round(shownBalance < 0 ? ClientEconomyState.balance : shownBalance));
        g.text(mc.font, money, px + 8, py + 18, flash ? flashColor : Theme.TEXT, true);

        int cursorY = py + 30;
        // Bei aktiver Schulden-Deadline: kombiniertes Geld aller Gildenmitglieder anzeigen
        if (ClientGuildBridge.debt > 0) {
            String poolText = tr("hud.guild_pool", Money.format(ClientGuildBridge.combinedMoney), Money.format(ClientGuildBridge.debt));
            g.text(mc.font, fit(mc, poolText, W - 14), px + 8, cursorY, 0xFFFFC857, true);
            cursorY += 12;
        }

        // Level + XP-Balken
        String lv = tr("hud.level", ClientEconomyState.level);
        g.text(mc.font, lv, px + 8, cursorY, Theme.CYAN, true);
        int bx = px + 8 + mc.font.width(lv) + 6, bw = px + W - 8 - bx;
        float prog = ClientEconomyState.xpNeeded <= 0 ? 0f : Math.max(0f, Math.min(1f, ClientEconomyState.xp / (float) ClientEconomyState.xpNeeded));
        Theme.pill(g, bx, cursorY + 2, bx + bw, cursorY + 7, Theme.alpha(Theme.TEXT, 0.16f));
        int fillW = (int) (bw * prog);
        if (fillW >= 2) {
            Theme.pill(g, bx, cursorY + 2, bx + fillW, cursorY + 7, Theme.CYAN);
        }
        cursorY += 12;

        // Serie / Tagesbelohnung
        String streak = tr("hud.streak", ClientEconomyState.streak);
        g.text(mc.font, streak, px + 8, cursorY, Theme.MUTED, false);
        if (ClientEconomyState.canClaim) {
            float pulse = 0.55f + 0.45f * (float) Math.sin(now / 220.0);
            String claim = tr("hud.bonus_ready");
            g.text(mc.font, claim, px + W - 7 - mc.font.width(claim), cursorY, Theme.alpha(Theme.GREEN, pulse), true);
        }
        cursorY += 11;

        // Position + Uhrzeit
        var pl = mc.player;
        String pos = pl.getBlockX() + " " + pl.getBlockY() + " " + pl.getBlockZ();
        g.text(mc.font, pos, px + 8, cursorY, Theme.MUTED, false);
        LocalTime t = LocalTime.now();
        String time = String.format("%02d:%02d", t.getHour(), t.getMinute());
        g.text(mc.font, time, px + W - 7 - mc.font.width(time), cursorY, Theme.MUTED, false);
        cursorY += 11;

        // Gefaengnis-Sperre im Scoreboard
        if (ClientGuildBridge.jailed) {
            String jailLabel = tr("hud.jailed", ClientGuildBridge.jailSecondsLeft);
            g.text(mc.font, fit(mc, jailLabel, W - 14), px + 8, cursorY + 1, Theme.HEALTH, true);
        }
    }

    private static String fit(Minecraft mc, String s, int width) {
        if (mc.font.width(s) <= width) return s;
        String cut = s;
        while (cut.length() > 1 && mc.font.width(cut + "..") > width) cut = cut.substring(0, cut.length() - 1);
        return cut + "..";
    }

    public static int width() { return W; }
}
