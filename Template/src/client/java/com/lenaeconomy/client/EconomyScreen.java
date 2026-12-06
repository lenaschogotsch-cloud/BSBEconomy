package com.lenaeconomy.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Hauptmenue mit Seitenleiste. Etappe 1+2: Design, Tabs, Account-Seite. */
public class EconomyScreen extends Screen {

    private enum Tab {
        ACCOUNT("account", false),
        ECONOMY("economy", false),
        SETTINGS("settings", false),
        ADMIN("admin", true);

        final String key;
        final boolean adminOnly;

        Tab(String key, boolean adminOnly) {
            this.key = key;
            this.adminOnly = adminOnly;
        }

        String label() {
            return Component.translatable("lenaeconomy.tab." + key).getString();
        }
    }

    private static final int W = 380, H = 230, SIDEBAR_W = 96, TAB_H = 26, TAB_GAP = 4;
    private static final long OPEN_MS = 220;

    private Tab current = Tab.ACCOUNT;
    private long openedAt;
    private int left, top;

    public EconomyScreen() {
        super(Component.translatable("lenaeconomy.title"));
    }

    @Override
    protected void init() {
        openedAt = System.currentTimeMillis();
    }

    @Override
    public boolean isPauseScreen() {
        return false; // Auf dem Server soll das Spiel weiterlaufen.
    }

    /** TODO Etappe 5: vom Server pruefen lassen (Owner-UUID / Admin-Rechte). */
    private boolean isAdmin() {
        return false;
    }

    private float progress() {
        float t = Math.min(1f, (System.currentTimeMillis() - openedAt) / (float) OPEN_MS);
        return 1f - (1f - t) * (1f - t); // ease-out
    }

    private int tabX() { return left + 8; }
    private int tabW() { return SIDEBAR_W - 16; }
    private int tabY(int i) { return top + 46 + i * (TAB_H + TAB_GAP); }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);

        float p = progress();
        left = (this.width - W) / 2;
        top = (this.height - H) / 2 + (int) ((1f - p) * 14f);

        // Panel + Seitenleiste
        Theme.round(g, left, top, left + W, top + H, Theme.alpha(Theme.BG, p));
        Theme.round(g, left, top, left + SIDEBAR_W, top + H, Theme.alpha(Theme.SIDEBAR, p));

        // Logo
        g.text(this.font, "LenaEconomy", left + 12, top + 14, Theme.alpha(Theme.ORANGE, p), true);
        g.fill(left + 12, top + 28, left + SIDEBAR_W - 12, top + 29, Theme.alpha(Theme.HOVER, p));

        // Tabs
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            int x = tabX(), y = tabY(i), w = tabW();
            boolean hover = inside(mouseX, mouseY, x, y, w, TAB_H);
            boolean selected = t == current;
            boolean locked = t.adminOnly && !isAdmin();

            if (selected) {
                Theme.round(g, x, y, x + w, y + TAB_H, Theme.alpha(Theme.CARD, p));
                g.fill(x, y + 4, x + 2, y + TAB_H - 4, Theme.alpha(Theme.ORANGE, p));
            } else if (hover && !locked) {
                Theme.round(g, x, y, x + w, y + TAB_H, Theme.alpha(Theme.HOVER, p));
            }

            int color = locked ? Theme.MUTED : (selected ? Theme.TEXT : Theme.MUTED);
            String label = t.label() + (locked ? "  \u2022" : "");
            g.text(this.font, label, x + 10, y + (TAB_H - this.font.lineHeight) / 2, Theme.alpha(color, p), false);
        }

        // Inhalt
        int cx = left + SIDEBAR_W + 14;
        int cy = top + 14;
        int cw = W - SIDEBAR_W - 28;

        g.text(this.font, current.label(), cx, cy, Theme.alpha(Theme.TEXT, p), true);
        g.fill(cx, cy + 14, cx + 28, cy + 16, Theme.alpha(Theme.ORANGE, p));

        switch (current) {
            case ACCOUNT -> renderAccount(g, cx, cy + 26, cw, p);
            default -> renderPlaceholder(g, cx, cy + 26, cw, p);
        }
    }

    private void renderAccount(GuiGraphicsExtractor g, int x, int y, int w, float p) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) return;

        // Karte: Name
        Theme.round(g, x, y, x + w, y + 44, Theme.alpha(Theme.CARD, p));
        g.text(this.font, player.getName().getString(), x + 12, y + 10, Theme.alpha(Theme.TEXT, p), true);
        String level = Component.translatable("lenaeconomy.account.level", player.experienceLevel).getString();
        g.text(this.font, level, x + 12, y + 26, Theme.alpha(Theme.MUTED, p), false);

        // Karte: Leben + Hunger
        int by = y + 52;
        Theme.round(g, x, by, x + w, by + 62, Theme.alpha(Theme.CARD, p));
        float maxHealth = Math.max(1f, player.getMaxHealth());
        bar(g, x + 12, by + 10, w - 24,
                Component.translatable("lenaeconomy.account.health").getString(),
                String.format("%.0f / %.0f", player.getHealth(), maxHealth),
                player.getHealth() / maxHealth, Theme.HEALTH, p);
        int food = player.getFoodData().getFoodLevel();
        bar(g, x + 12, by + 34, w - 24,
                Component.translatable("lenaeconomy.account.hunger").getString(),
                food + " / 20", food / 20f, Theme.FOOD, p);

        // Karte: Geld (Platzhalter bis Etappe 3)
        int my = by + 70;
        Theme.round(g, x, my, x + w, my + 40, Theme.alpha(Theme.CARD, p));
        g.text(this.font, Component.translatable("lenaeconomy.account.balance").getString(),
                x + 12, my + 8, Theme.alpha(Theme.MUTED, p), false);
        g.text(this.font, "0 \u00A4", x + 12, my + 21, Theme.alpha(Theme.GREEN, p), true);
    }

    private void bar(GuiGraphicsExtractor g, int x, int y, int w, String label, String value,
                     float fraction, int color, float p) {
        g.text(this.font, label, x, y, Theme.alpha(Theme.MUTED, p), false);
        int vw = this.font.width(value);
        g.text(this.font, value, x + w - vw, y, Theme.alpha(Theme.TEXT, p), false);
        int by = y + 11;
        Theme.round(g, x, by, x + w, by + 6, Theme.alpha(Theme.HOVER, p));
        int fw = (int) (w * Math.max(0f, Math.min(1f, fraction)));
        if (fw >= 4) {
            Theme.round(g, x, by, x + fw, by + 6, Theme.alpha(color, p));
        }
    }

    private void renderPlaceholder(GuiGraphicsExtractor g, int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 44, Theme.alpha(Theme.CARD, p));
        g.text(this.font, Component.translatable("lenaeconomy.soon").getString(),
                x + 12, y + 18, Theme.alpha(Theme.MUTED, p), false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            Tab[] tabs = Tab.values();
            for (int i = 0; i < tabs.length; i++) {
                if (inside(event.x(), event.y(), tabX(), tabY(i), tabW(), TAB_H)) {
                    Tab t = tabs[i];
                    if (!(t.adminOnly && !isAdmin())) {
                        current = t;
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
