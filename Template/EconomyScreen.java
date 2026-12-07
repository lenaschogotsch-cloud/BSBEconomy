package com.bsbeconomy.client;

import com.bsbeconomy.Money;
import com.bsbeconomy.Packets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Hauptmenue: Account, Economy (Pay), Shop (Kaufen/Verkaufen), Belohnungen, Einstellungen, Admin. */
public class EconomyScreen extends Screen {

    private enum Tab {
        ACCOUNT("account", false),
        ECONOMY("economy", false),
        SHOP("shop", false),
        REWARDS("rewards", false),
        SETTINGS("settings", false),
        ADMIN("admin", true);

        final String key;
        final boolean adminOnly;

        Tab(String key, boolean adminOnly) {
            this.key = key;
            this.adminOnly = adminOnly;
        }

        String label() {
            return tr("tab." + key);
        }
    }

    private enum Mode { LIST, AMOUNT, CONFIRM }

    private record Btn(int x, int y, int w, int h, Runnable action) {}

    private static final String[] ACHIEVEMENT_IDS = {
            "first_sale", "trader", "rich", "generous", "streak3", "streak7", "level5", "level10"
    };
    private static final List<String> CATEGORIES = List.of("all", "blocks", "ores", "food", "farm", "mobs");

    private static final int W = 430, H = 246, SIDEBAR_W = 100, TAB_H = 24, TAB_GAP = 3;
    private static final int PAY_ROWS = 4, SHOP_ROWS = 5;
    private static final long OPEN_MS = 220;

    private final List<Btn> buttons = new ArrayList<>();

    private Tab current = Tab.ACCOUNT;

    // Economy / Pay
    private Mode mode = Mode.LIST;
    private Packets.PlayerEntry target;
    private long amount;
    private String amountText = "";
    private int page = 0;
    private EditBox amountBox;

    // Shop
    private boolean sellMode = false;
    private String category = "all";
    private int shopPage = 0;

    private long openedAt;
    private int left, top;

    public EconomyScreen() {
        super(Component.translatable("bsbeconomy.title"));
    }

    private static String tr(String key) {
        return Component.translatable("bsbeconomy." + key).getString();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("bsbeconomy." + key, args).getString();
    }

    @Override
    protected void init() {
        openedAt = System.currentTimeMillis();

        amountBox = new EditBox(this.font, 0, 0, 120, 16, Component.empty());
        amountBox.setBordered(false);
        amountBox.setMaxLength(12);
        amountBox.setFilter(s -> s.matches("\\d*"));
        amountBox.setValue(amountText);
        if (mode == Mode.AMOUNT && current == Tab.ECONOMY) {
            this.addWidget(amountBox);
            this.setFocused(amountBox);
        }

        requestSync();
    }

    @Override
    public boolean isPauseScreen() {
        return false; // Auf dem Server soll das Spiel weiterlaufen.
    }

    /** TODO naechste Etappe: vom Server pruefen lassen (Owner-UUID / Admin-Rechte). */
    private boolean isAdmin() {
        return false;
    }

    private void requestSync() {
        ClientPlayNetworking.send(Packets.RequestSync.INSTANCE);
    }

    private float progress() {
        float t = Math.min(1f, (System.currentTimeMillis() - openedAt) / (float) OPEN_MS);
        return 1f - (1f - t) * (1f - t); // ease-out
    }

    private int tabX() { return left + 8; }
    private int tabW() { return SIDEBAR_W - 16; }
    private int tabY(int i) { return top + 44 + i * (TAB_H + TAB_GAP); }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ------------------------------------------------------------------ Zustandswechsel

    private void selectTab(Tab t) {
        leaveAmountInput();
        current = t;
        mode = Mode.LIST;
        page = 0;
        shopPage = 0;
        requestSync();
    }

    private void startPay(Packets.PlayerEntry entry) {
        target = entry;
        amountText = "";
        amountBox.setValue("");
        mode = Mode.AMOUNT;
        this.addWidget(amountBox);
        this.setFocused(amountBox);
    }

    private void leaveAmountInput() {
        this.removeWidget(amountBox);
        this.setFocused(null);
    }

    private void backToList() {
        leaveAmountInput();
        mode = Mode.LIST;
        target = null;
        requestSync();
    }

    private long parsedAmount() {
        String s = amountBox.getValue();
        if (s.isEmpty()) return 0;
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ Zeichen-Helfer

    private void text(GuiGraphicsExtractor g, String s, int x, int y, int color, float p) {
        g.text(this.font, s, x, y, Theme.alpha(color, p), false);
    }

    private void textRight(GuiGraphicsExtractor g, String s, int rightX, int y, int color, float p) {
        g.text(this.font, s, rightX - this.font.width(s), y, Theme.alpha(color, p), false);
    }

    private String fit(String s, int maxWidth) {
        if (this.font.width(s) <= maxWidth) return s;
        String cut = s;
        while (cut.length() > 1 && this.font.width(cut + "..") > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "..";
    }

    private void button(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int h,
                        String label, boolean primary, float p, Runnable action) {
        buttonEx(g, mx, my, x, y, w, h, label, primary, true, p, action);
    }

    private void buttonEx(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int h,
                          String label, boolean primary, boolean enabled, float p, Runnable action) {
        boolean hover = enabled && inside(mx, my, x, y, w, h);
        int bg;
        int fg;
        if (!enabled) {
            bg = Theme.HOVER;
            fg = Theme.MUTED;
        } else if (primary) {
            bg = hover ? 0xFFFFA64D : Theme.ORANGE;
            fg = 0xFF14161C;
        } else {
            bg = hover ? 0xFF30354A : Theme.HOVER;
            fg = Theme.TEXT;
        }
        Theme.round(g, x, y, x + w, y + h, Theme.alpha(bg, p));
        int tx = x + (w - this.font.width(label)) / 2;
        int ty = y + (h - this.font.lineHeight) / 2;
        g.text(this.font, label, tx, ty, Theme.alpha(fg, p), false);
        if (enabled) {
            buttons.add(new Btn(x, y, w, h, action));
        }
    }

    // ------------------------------------------------------------------ Hauptzeichnung

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        buttons.clear();

        float p = progress();
        left = (this.width - W) / 2;
        top = (this.height - H) / 2 + (int) ((1f - p) * 14f);

        Theme.round(g, left, top, left + W, top + H, Theme.alpha(Theme.BG, p));
        Theme.round(g, left, top, left + SIDEBAR_W, top + H, Theme.alpha(Theme.SIDEBAR, p));

        g.text(this.font, fit(ClientEconomyState.displayName, SIDEBAR_W - 20), left + 12, top + 14,
                Theme.alpha(Theme.ORANGE, p), true);
        g.fill(left + 12, top + 28, left + SIDEBAR_W - 12, top + 29, Theme.alpha(Theme.HOVER, p));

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

        int cx = left + SIDEBAR_W + 14;
        int cy = top + 14;
        int cw = W - SIDEBAR_W - 28;

        g.text(this.font, current.label(), cx, cy, Theme.alpha(Theme.TEXT, p), true);
        g.fill(cx, cy + 14, cx + 28, cy + 16, Theme.alpha(Theme.ORANGE, p));

        switch (current) {
            case ACCOUNT -> renderAccount(g, cx, cy + 26, cw, p);
            case ECONOMY -> renderEconomy(g, mouseX, mouseY, delta, cx, cy + 26, cw, p);
            case SHOP -> renderShop(g, mouseX, mouseY, cx, cy + 26, cw, p);
            case REWARDS -> renderRewards(g, mouseX, mouseY, cx, cy + 26, cw, p);
            default -> renderPlaceholder(g, cx, cy + 26, cw, p);
        }
    }

    // ------------------------------------------------------------------ Account

    private void renderAccount(GuiGraphicsExtractor g, int x, int y, int w, float p) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) return;

        Theme.round(g, x, y, x + w, y + 44, Theme.alpha(Theme.CARD, p));
        g.text(this.font, player.getName().getString(), x + 12, y + 10, Theme.alpha(Theme.TEXT, p), true);
        text(g, tr("account.level", ClientEconomyState.level), x + 12, y + 26, Theme.MUTED, p);

        int by = y + 52;
        Theme.round(g, x, by, x + w, by + 62, Theme.alpha(Theme.CARD, p));
        float maxHealth = Math.max(1f, player.getMaxHealth());
        bar(g, x + 12, by + 10, w - 24, tr("account.health"),
                String.format("%.0f / %.0f", player.getHealth(), maxHealth),
                player.getHealth() / maxHealth, Theme.HEALTH, p);
        int food = player.getFoodData().getFoodLevel();
        bar(g, x + 12, by + 34, w - 24, tr("account.hunger"), food + " / 20", food / 20f, Theme.FOOD, p);

        int my = by + 70;
        Theme.round(g, x, my, x + w, my + 40, Theme.alpha(Theme.CARD, p));
        text(g, tr("account.balance"), x + 12, my + 8, Theme.MUTED, p);
        g.text(this.font, Money.format(ClientEconomyState.balance), x + 12, my + 21, Theme.alpha(Theme.GREEN, p), true);
    }

    private void bar(GuiGraphicsExtractor g, int x, int y, int w, String label, String value,
                     float fraction, int color, float p) {
        text(g, label, x, y, Theme.MUTED, p);
        textRight(g, value, x + w, y, Theme.TEXT, p);
        int by = y + 11;
        Theme.round(g, x, by, x + w, by + 6, Theme.alpha(Theme.HOVER, p));
        int fw = (int) (w * Math.max(0f, Math.min(1f, fraction)));
        if (fw >= 4) {
            Theme.round(g, x, by, x + fw, by + 6, Theme.alpha(color, p));
        }
    }

    private void renderPlaceholder(GuiGraphicsExtractor g, int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 44, Theme.alpha(Theme.CARD, p));
        text(g, tr("soon"), x + 12, y + 18, Theme.MUTED, p);
    }

    // ------------------------------------------------------------------ Economy (Pay)

    private void renderEconomy(GuiGraphicsExtractor g, int mx, int my, float delta, int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 34, Theme.alpha(Theme.CARD, p));
        text(g, tr("account.balance"), x + 12, y + 6, Theme.MUTED, p);
        g.text(this.font, Money.format(ClientEconomyState.balance), x + 12, y + 18, Theme.alpha(Theme.GREEN, p), true);

        int y0 = y + 42;
        switch (mode) {
            case LIST -> renderPlayerList(g, mx, my, x, y0, w, p);
            case AMOUNT -> renderAmount(g, mx, my, delta, x, y0, w, p);
            case CONFIRM -> renderConfirm(g, mx, my, x, y0, w, p);
        }
    }

    private List<Packets.PlayerEntry> otherPlayers() {
        List<Packets.PlayerEntry> list = new ArrayList<>(ClientEconomyState.players);
        if (this.minecraft.player != null) {
            list.removeIf(e -> e.id().equals(this.minecraft.player.getUUID()));
        }
        list.sort(Comparator.comparing(e -> e.name().toLowerCase()));
        return list;
    }

    private void renderPlayerList(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        List<Packets.PlayerEntry> players = otherPlayers();
        text(g, tr("economy.players_online") + " (" + players.size() + ")", x, y, Theme.MUTED, p);

        if (players.isEmpty()) {
            Theme.round(g, x, y + 14, x + w, y + 44, Theme.alpha(Theme.CARD, p));
            text(g, tr("economy.no_players"), x + 12, y + 25, Theme.MUTED, p);
            return;
        }

        int pages = (players.size() + PAY_ROWS - 1) / PAY_ROWS;
        if (page >= pages) page = pages - 1;

        int ry = y + 14;
        for (int i = page * PAY_ROWS; i < Math.min(players.size(), (page + 1) * PAY_ROWS); i++) {
            Packets.PlayerEntry entry = players.get(i);
            Theme.round(g, x, ry, x + w, ry + 22, Theme.alpha(Theme.CARD, p));
            text(g, fit(entry.name(), w - 70), x + 12, ry + 7, Theme.TEXT, p);
            button(g, mx, my, x + w - 48, ry + 3, 42, 16, tr("economy.pay"), true, p, () -> startPay(entry));
            ry += 26;
        }

        if (pages > 1) {
            renderPager(g, mx, my, x, w, y + 14 + PAY_ROWS * 26 + 2, page, pages, p,
                    () -> { if (page > 0) page--; }, () -> { if (page < pages - 1) page++; });
        }
    }

    private void renderPager(GuiGraphicsExtractor g, int mx, int my, int x, int w, int py,
                             int currentPage, int pages, float p, Runnable prev, Runnable next) {
        String label = (currentPage + 1) + " / " + pages;
        textRight(g, label, x + w - 40, py + 3, Theme.MUTED, p);
        button(g, mx, my, x + w - 36, py, 16, 14, "<", false, p, prev);
        button(g, mx, my, x + w - 18, py, 16, 14, ">", false, p, next);
    }

    private void renderAmount(GuiGraphicsExtractor g, int mx, int my, float delta, int x, int y, int w, float p) {
        amountText = amountBox.getValue();
        text(g, tr("economy.pay_to", target.name()), x, y, Theme.TEXT, p);

        int iy = y + 16;
        Theme.round(g, x, iy, x + w, iy + 22, Theme.alpha(Theme.CARD, p));
        amountBox.setX(x + 8);
        amountBox.setY(iy + 3);
        amountBox.setWidth(w - 16);
        amountBox.extractRenderState(g, mx, my, delta);
        if (amountBox.getValue().isEmpty()) {
            text(g, tr("economy.amount_hint"), x + 8, iy + 7, Theme.MUTED, p);
        }

        long value = parsedAmount();
        boolean tooMuch = value > ClientEconomyState.balance;
        if (tooMuch) {
            text(g, tr("economy.not_enough"), x, iy + 28, Theme.HEALTH, p);
        }

        int by = iy + 46;
        boolean valid = value > 0 && !tooMuch;
        buttonEx(g, mx, my, x, by, 90, 18, tr("economy.pay"), true, valid, p, () -> {
            long v = parsedAmount();
            if (v > 0 && v <= ClientEconomyState.balance) {
                amount = v;
                leaveAmountInput();
                mode = Mode.CONFIRM;
            }
        });
        button(g, mx, my, x + 98, by, 90, 18, tr("economy.cancel"), false, p, this::backToList);
    }

    private void renderConfirm(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 56, Theme.alpha(Theme.CARD, p));
        text(g, tr("economy.confirm_q", Money.format(amount)), x + 12, y + 12, Theme.TEXT, p);
        text(g, tr("economy.confirm_to", target.name()), x + 12, y + 28, Theme.MUTED, p);

        int by = y + 66;
        button(g, mx, my, x, by, 90, 18, tr("economy.yes"), true, p, () -> {
            ClientPlayNetworking.send(new Packets.PayRequest(target.id(), amount));
            backToList();
        });
        button(g, mx, my, x + 98, by, 90, 18, tr("economy.no"), false, p, this::backToList);
    }

    // ------------------------------------------------------------------ Shop (Kaufen / Verkaufen)

    private List<Packets.ShopEntry> shopList() {
        List<Packets.ShopEntry> out = new ArrayList<>();
        for (Packets.ShopEntry e : ClientEconomyState.shop) {
            if (!category.equals("all") && !e.category().equals(category)) continue;
            if (sellMode) {
                if (e.sell() <= 0 || haveCount(e.item()) <= 0) continue;
            } else if (e.buy() <= 0) {
                continue;
            }
            out.add(e);
        }
        return out;
    }

    private int haveCount(String itemId) {
        if (this.minecraft.player == null) return 0;
        return ItemIcons.count(this.minecraft.player.getInventory(), itemId);
    }

    private void renderShop(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        // Kaufen / Verkaufen
        button(g, mx, my, x, y, 72, 16, tr("shop.buy_tab"), !sellMode, p, () -> { sellMode = false; shopPage = 0; });
        button(g, mx, my, x + 76, y, 72, 16, tr("shop.sell_tab"), sellMode, p, () -> { sellMode = true; shopPage = 0; });
        textRight(g, Money.format(ClientEconomyState.balance), x + w, y + 4, Theme.GREEN, p);

        // Kategorien
        int chipW = (w - 5 * 3) / 6;
        int cy = y + 22;
        for (int i = 0; i < CATEGORIES.size(); i++) {
            String cat = CATEGORIES.get(i);
            button(g, mx, my, x + i * (chipW + 3), cy, chipW, 14, tr("cat." + cat), cat.equals(category), p,
                    () -> { category = cat; shopPage = 0; });
        }

        List<Packets.ShopEntry> list = shopList();
        int ly = y + 42;

        if (list.isEmpty()) {
            Theme.round(g, x, ly, x + w, ly + 30, Theme.alpha(Theme.CARD, p));
            text(g, tr(sellMode ? "shop.nothing_to_sell" : "shop.empty"), x + 12, ly + 11, Theme.MUTED, p);
            return;
        }

        int pages = (list.size() + SHOP_ROWS - 1) / SHOP_ROWS;
        if (shopPage >= pages) shopPage = pages - 1;

        int ry = ly;
        for (int i = shopPage * SHOP_ROWS; i < Math.min(list.size(), (shopPage + 1) * SHOP_ROWS); i++) {
            Packets.ShopEntry e = list.get(i);
            renderShopRow(g, mx, my, e, x, ry, w, p);
            ry += 24;
        }

        if (pages > 1) {
            renderPager(g, mx, my, x, w, ly + SHOP_ROWS * 24 + 2, shopPage, pages, p,
                    () -> { if (shopPage > 0) shopPage--; }, () -> { if (shopPage < pages - 1) shopPage++; });
        }
    }

    private void renderShopRow(GuiGraphicsExtractor g, int mx, int my, Packets.ShopEntry e,
                               int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 22, Theme.alpha(Theme.CARD, p));
        ItemIcons.draw(g, e.item(), x + 4, y + 3);
        text(g, fit(ItemIcons.name(e.item()), 98), x + 26, y + 7, Theme.TEXT, p);

        if (!sellMode) {
            text(g, Money.format(e.buy()), x + 128, y + 7, Theme.GREEN, p);
            int bx = x + w - 90;
            int[] amounts = {1, 16, 64};
            for (int i = 0; i < amounts.length; i++) {
                int n = amounts[i];
                boolean affordable = ClientEconomyState.balance >= e.buy() * n;
                buttonEx(g, mx, my, bx + i * 30, y + 3, 28, 16, "x" + n, true, affordable, p,
                        () -> ClientPlayNetworking.send(new Packets.BuyRequest(e.item(), n)));
            }
        } else {
            int have = haveCount(e.item());
            text(g, Money.format(e.sell()), x + 128, y + 7, Theme.GREEN, p);
            text(g, "\u00d7" + have, x + 184, y + 7, Theme.MUTED, p);
            int bx = x + w - 78;
            button(g, mx, my, bx, y + 3, 28, 16, "x1", false, p,
                    () -> ClientPlayNetworking.send(new Packets.SellRequest(e.item(), 1)));
            button(g, mx, my, bx + 30, y + 3, 46, 16, tr("shop.sell_all"), true, p,
                    () -> ClientPlayNetworking.send(new Packets.SellRequest(e.item(), -1)));
        }
    }

    // ------------------------------------------------------------------ Belohnungen

    private void renderRewards(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        // Level + XP
        Theme.round(g, x, y, x + w, y + 44, Theme.alpha(Theme.CARD, p));
        g.text(this.font, tr("rewards.level", ClientEconomyState.level), x + 12, y + 8,
                Theme.alpha(Theme.TEXT, p), true);
        float frac = ClientEconomyState.xpNeeded <= 0 ? 0f
                : (float) ClientEconomyState.xp / (float) ClientEconomyState.xpNeeded;
        bar(g, x + 12, y + 20, w - 24, tr("rewards.xp"),
                ClientEconomyState.xp + " / " + ClientEconomyState.xpNeeded, frac, Theme.ORANGE, p);

        // Tagesbelohnung
        int sy = y + 50;
        Theme.round(g, x, sy, x + w, sy + 44, Theme.alpha(Theme.CARD, p));
        g.text(this.font, tr("rewards.streak", ClientEconomyState.streak), x + 12, sy + 8,
                Theme.alpha(Theme.TEXT, p), true);
        text(g, tr("rewards.next", Money.format(ClientEconomyState.nextReward)), x + 12, sy + 26, Theme.MUTED, p);
        boolean can = ClientEconomyState.canClaim;
        buttonEx(g, mx, my, x + w - 104, sy + 13, 92, 18,
                tr(can ? "rewards.claim" : "rewards.claimed"), true, can, p,
                () -> ClientPlayNetworking.send(Packets.ClaimDaily.INSTANCE));

        // Erfolge
        int ay = sy + 52;
        int unlocked = 0;
        for (String id : ACHIEVEMENT_IDS) {
            if (ClientEconomyState.achievements.contains(id)) unlocked++;
        }
        text(g, tr("rewards.achievements") + " (" + unlocked + "/" + ACHIEVEMENT_IDS.length + ")",
                x, ay, Theme.MUTED, p);

        int colW = (w - 8) / 2;
        for (int i = 0; i < ACHIEVEMENT_IDS.length; i++) {
            String id = ACHIEVEMENT_IDS[i];
            boolean done = ClientEconomyState.achievements.contains(id);
            int cx = x + (i % 2) * (colW + 8);
            int cy = ay + 14 + (i / 2) * 18;
            Theme.round(g, cx, cy, cx + colW, cy + 16, Theme.alpha(Theme.CARD, p));
            g.fill(cx + 6, cy + 5, cx + 12, cy + 11, Theme.alpha(done ? Theme.GREEN : Theme.HOVER, p));
            text(g, fit(tr("ach." + id), colW - 24), cx + 18, cy + 4, done ? Theme.TEXT : Theme.MUTED, p);
        }
    }

    // ------------------------------------------------------------------ Eingaben

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            for (Btn b : buttons) {
                if (inside(event.x(), event.y(), b.x(), b.y(), b.w(), b.h())) {
                    b.action().run();
                    return true;
                }
            }
            Tab[] tabs = Tab.values();
            for (int i = 0; i < tabs.length; i++) {
                if (inside(event.x(), event.y(), tabX(), tabY(i), tabW(), TAB_H)) {
                    Tab t = tabs[i];
                    if (!(t.adminOnly && !isAdmin())) {
                        selectTab(t);
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
