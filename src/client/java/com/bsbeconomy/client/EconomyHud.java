package com.bsbeconomy.client;

import com.bsbeconomy.Money;
import java.time.LocalTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Scoreboard: Konto, Level, XP, Serie, Position und Uhrzeit. Ecke und An/Aus sind in den Einstellungen waehlbar. */
public final class EconomyHud {
    private EconomyHud() {}

    private static final int W = 138, MARGIN = 6;
    private static double shownBalance = -1;
    private static long lastNano = 0L;
    private static long flashUntil = 0L;
    private static int flashColor = Theme.GREEN;

    private static String tr(String s) { return s; }

    /** Hoehe haengt von den angezeigten Zeilen ab. */
    public static int height() { return 62; }

    public static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ClientSettings.load(mc);
        if (!ClientSettings.scoreboard) return;
        // Waehrend des Menues zeichnet das Menue selbst, sonst wuerde das Scoreboard doppelt erscheinen.
        if (mc.gui.screen() instanceof EconomyScreen) return;

        long now = System.currentTimeMillis();
        // Kontostand zaehlt sanft hoch/runter (Animation) und blitzt kurz bei Aenderung.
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
        int py = (corner <= 1) ? MARGIN : sh - h - MARGIN - 22; // unten: Platz fuer die Hotbar-Hoehe lassen
        // Einblenden von der Seite
        draw(g, mc, px, py, now);
    }

    /** Wird auch vom Menue benutzt (Vorschau in den Einstellungen). */
    public static void draw(GuiGraphicsExtractor g, Minecraft mc, int px, int py, long now) {
        int accent = Theme.accent();
        int h = height();
        Theme.round(g, px, py, px + W, py + h, Theme.alpha(Theme.BG, 0.88f));
        g.fill(px + 1, py + 6, px + 3, py + h - 6, accent);

        // Kopfzeile
        String name = ClientEconomyState.displayName;
        g.text(mc.font, fit(mc, name, W - 40), px + 8, py + 5, accent, true);
        if (ClientEconomyState.rank > 0) {
            String r = ClientEconomyState.rank >= 2 ? "OWNER" : "ADMIN";
            g.text(mc.font, r, px + W - 6 - mc.font.width(r), py + 5, ClientEconomyState.rank >= 2 ? 0xFFFFC857 : accent, true);
        }

        // Konto
        boolean flash = now < flashUntil;
        String money = Money.format(Math.round(shownBalance < 0 ? ClientEconomyState.balance : shownBalance));
        g.text(mc.font, money, px + 8, py + 17, flash ? flashColor : Theme.TEXT, true);

        // Level + XP
        String lv = "Lv. " + ClientEconomyState.level;
        g.text(mc.font, lv, px + 8, py + 29, Theme.CYAN, true);
        int bx = px + 8 + mc.font.width(lv) + 5, bw = px + W - 8 - bx;
        float prog = ClientEconomyState.xpNeeded <= 0 ? 0f : Math.max(0f, Math.min(1f, ClientEconomyState.xp / (float) ClientEconomyState.xpNeeded));
        g.fill(bx, py + 32, bx + bw, py + 36, Theme.alpha(Theme.TEXT, 0.18f));
        g.fill(bx, py + 32, bx + (int) (bw * prog), py + 36, Theme.CYAN);

        // Serie / Tagesbelohnung
        String streak = "Serie " + ClientEconomyState.streak + " T";
        g.text(mc.font, streak, px + 8, py + 41, Theme.MUTED, false);
        if (ClientEconomyState.canClaim) {
            float pulse = 0.55f + 0.45f * (float) Math.sin(now / 220.0);
            String claim = "Bonus bereit!";
            g.text(mc.font, claim, px + W - 8 - mc.font.width(claim), py + 41, Theme.alpha(Theme.GREEN, pulse), true);
        }

        // Position + Uhrzeit
        var pl = mc.player;
        String pos = pl.getBlockX() + " " + pl.getBlockY() + " " + pl.getBlockZ();
        g.text(mc.font, pos, px + 8, py + 52, Theme.MUTED, false);
        LocalTime t = LocalTime.now();
        String time = String.format("%02d:%02d", t.getHour(), t.getMinute());
        g.text(mc.font, time, px + W - 8 - mc.font.width(time), py + 52, Theme.MUTED, false);
    }

    private static String fit(Minecraft mc, String s, int width) {
        if (mc.font.width(s) <= width) return s;
        String cut = s;
        while (cut.length() > 1 && mc.font.width(cut + "..") > width) cut = cut.substring(0, cut.length() - 1);
        return cut + "..";
    }

    public static int width() { return W; }
}
