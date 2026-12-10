package com.bsbeconomy.client;

import com.bsbeconomy.Money;
import java.time.LocalTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Scoreboard: Konto, Level, XP, Serie, Position und Uhrzeit. Ecke und An/Aus sind in den Einstellungen waehlbar. */
public final class EconomyHud {
    private EconomyHud() {}

    private static final int W = 144, MARGIN = 6;
    private static double shownBalance = -1;
    private static long lastNano = 0L;
    private static long flashUntil = 0L;
    private static int flashColor = Theme.GREEN;

    private static String tr(String key, Object... args) {
        return Component.translatable("bsbeconomy." + key, args).getString();
    }

    /** Hoehe haengt von den angezeigten Zeilen ab. */
    public static int height() { return 64; }

    public static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ClientSettings.load(mc);
        if (!ClientSettings.scoreboard) return;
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

    /** Wird auch vom Menue benutzt (Vorschau in den Einstellungen). */
    public static void draw(GuiGraphicsExtractor g, Minecraft mc, int px, int py, long now) {
        int accent = Theme.accent();
        int h = height();
        Theme.card(g, px, py, px + W, py + h, 9,
                Theme.alpha(Theme.card(), 0.90f),
                Theme.alpha(Theme.border(), 0.6f));
        Theme.pill(g, px + 3, py + 7, px + 5, py + h - 7, accent);

        // Kopfzeile
        String name = ClientEconomyState.displayName;
        g.text(mc.font, fit(mc, name, W - 46), px + 9, py + 6, accent, true);
        if (ClientEconomyState.rank > 0) {
            String r = tr(ClientEconomyState.rank >= 2 ? "rank.owner" : "rank.admin").toUpperCase();
            g.text(mc.font, r, px + W - 7 - mc.font.width(r), py + 6,
                    ClientEconomyState.rank >= 2 ? 0xFFFFC857 : accent, true);
        }

        // Konto
        boolean flash = now < flashUntil;
        String money = Money.format(Math.round(shownBalance < 0 ? ClientEconomyState.balance : shownBalance));
        g.text(mc.font, money, px + 9, py + 18, flash ? flashColor : Theme.TEXT, true);

        // Level + XP (weicher Pill-Balken)
        String lv = tr("hud.level", ClientEconomyState.level);
        g.text(mc.font, lv, px + 9, py + 30, Theme.CYAN, true);
        int bx = px + 9 + mc.font.width(lv) + 6, bw = px + W - 9 - bx;
        float prog = ClientEconomyState.xpNeeded <= 0 ? 0f : Math.max(0f, Math.min(1f, ClientEconomyState.xp / (float) ClientEconomyState.xpNeeded));
        Theme.pill(g, bx, py + 32, bx + bw, py + 37, Theme.alpha(Theme.TEXT, 0.16f));
        int fillW = (int) (bw * prog);
        if (fillW >= 4) {
            Theme.pill(g, bx, py + 32, bx + fillW, py + 37, Theme.CYAN);
        }

        // Serie / Tagesbelohnung
        String streak = tr("hud.streak", ClientEconomyState.streak);
        g.text(mc.font, streak, px + 9, py + 42, Theme.MUTED, false);
        if (ClientEconomyState.canClaim) {
            float pulse = 0.55f + 0.45f * (float) Math.sin(now / 220.0);
            String claim = tr("hud.bonus_ready");
            g.text(mc.font, claim, px + W - 8 - mc.font.width(claim), py + 42, Theme.alpha(Theme.GREEN, pulse), true);
        }

        // Position + Uhrzeit
        var pl = mc.player;
        String pos = pl.getBlockX() + " " + pl.getBlockY() + " " + pl.getBlockZ();
        g.text(mc.font, pos, px + 9, py + 53, Theme.MUTED, false);
        LocalTime t = LocalTime.now();
        String time = String.format("%02d:%02d", t.getHour(), t.getMinute());
        g.text(mc.font, time, px + W - 8 - mc.font.width(time), py + 53, Theme.MUTED, false);
    }

    private static String fit(Minecraft mc, String s, int width) {
        if (mc.font.width(s) <= width) return s;
        String cut = s;
        while (cut.length() > 1 && mc.font.width(cut + "..") > width) cut = cut.substring(0, cut.length() - 1);
        return cut + "..";
    }

    public static int width() { return W; }
}
