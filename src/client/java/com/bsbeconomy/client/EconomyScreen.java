package com.bsbeconomy.client;

import com.bsbeconomy.BSBEconomy;
import com.bsbeconomy.Money;
import com.bsbeconomy.Packets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;

/** Hauptmenue (Vollbild): Account, Economy, Shop (inkl. Spielerangebote), Kurse, Homes, Belohnungen, Soziales, Spiele, Einstellungen, Admin. */
public class EconomyScreen extends Screen {

    private enum Tab {
        ACCOUNT("account", false),
        ECONOMY("economy", false),
        SHOP("shop", false),
        STOCK("stock", false),
        HOMES("homes", false),
        LIVEMAP("livemap", false),
        REWARDS("rewards", false),
        SOCIAL("social", false),
        GAMES("games", false),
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

    private enum Sub { FRIENDS, ONLINE, IGNORED, INBOX }

    private enum ShopMode { BUY, SELL, OFFER, BOARD }

    private record Btn(int x, int y, int w, int h, Runnable action) {}

    private static final String[] ACHIEVEMENT_IDS = {
            "first_sale", "trader", "rich", "generous", "streak3", "streak7", "level5", "level10"
    };
    private static final List<String> CATEGORIES = List.of("all", "blocks", "ores", "food", "farm", "mobs");
    private static final Map<String, String> NAME_LOWER = new HashMap<>();

    private static final int TAB_GAP = 2;
    private int SIDEBAR_W = 128;
    private boolean compact;
    private static final int GOLD = 0xFFFFC857;
    private static final long OPEN_MS = 260;
    private static final int MAX_HOMES = 8;

    private static Tab lastTab = Tab.ACCOUNT;

    private final List<Btn> buttons = new ArrayList<>();

    private Tab current = lastTab;

    // Layout (Vollbild)
    private int W, H;
    private int left, top;
    private int payRows = 4, shopRows = 5, socRows = 4, homeRows = 4, boardRows = 4;
    private float selY = -1f;
    private long tabChangedAt = System.currentTimeMillis();
    private final LiveMapView liveMap = new LiveMapView();
    private int lastContentX, lastContentY, lastContentW;

    // Economy / Pay
    private Mode mode = Mode.LIST;
    private Packets.PlayerEntry target;
    private long amount;
    private String amountText = "";
    private int page = 0;
    private EditBox amountBox;

    // Shop
    private ShopMode shopMode = ShopMode.BUY;
    private String category = "all";
    private int shopPage = 0;
    private EditBox searchBox;
    private EditBox marketPriceBox;
    private EditBox marketAmountBox;
    private String marketPriceText = "100";
    private String marketAmountText = "1";
    private String selectedMarketItem = "";
    private int boardPage = 0;
    private int offerGridX, offerGridY;
    private List<Packets.ShopEntry> shopCache = List.of();
    private String shopCacheKey = "";

    // Soziales / Admin
    private Sub sub = Sub.FRIENDS;
    private int socPage = 0;
    private int composeKind = 0; // 0 = aus, 1 = Direktnachricht, 2 = Ankuendigung
    private Packets.PlayerEntry dmTarget;
    private EditBox msgBox;
    private String msgText = "";

    // Homes
    private int homePage = 0;

    // Spiele
    private int gameSub = 0;
    private EditBox lottoNumberBox;
    private String lottoNumberText = "7";

    private long openedAt;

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
        ClientSettings.load(this.minecraft);

        amountBox = new EditBox(this.font, 0, 0, 120, 16, Component.empty());
        amountBox.setBordered(false);
        amountBox.setMaxLength(12);
        amountBox.setValue(amountText);
        if (mode == Mode.AMOUNT && current == Tab.ECONOMY) {
            this.addWidget(amountBox);
            this.setFocused(amountBox);
        }

        msgBox = new EditBox(this.font, 0, 0, 120, 16, Component.empty());
        msgBox.setBordered(false);
        msgBox.setMaxLength(100);
        msgBox.setValue(msgText);
        if (composeKind != 0) {
            this.addWidget(msgBox);
            this.setFocused(msgBox);
        }

        searchBox = new EditBox(this.font, 0, 0, 120, 16, Component.empty());
        searchBox.setBordered(false);
        searchBox.setMaxLength(32);
        marketPriceBox = new EditBox(this.font, 0, 0, 100, 16, Component.empty());
        marketPriceBox.setBordered(false);
        marketPriceBox.setMaxLength(12);
        marketPriceBox.setValue(marketPriceText);
        marketAmountBox = new EditBox(this.font, 0, 0, 48, 16, Component.empty());
        marketAmountBox.setBordered(false);
        marketAmountBox.setMaxLength(2);
        marketAmountBox.setValue(marketAmountText);
        lottoNumberBox = new EditBox(this.font, 0, 0, 38, 16, Component.empty());
        lottoNumberBox.setBordered(false);
        lottoNumberBox.setMaxLength(2);
        lottoNumberBox.setValue(lottoNumberText);
        syncWidgets();

        requestSync();
        ClientPlayNetworking.send(new Packets.MarketRequest());
    }

    /** Haengt nur die Eingabefelder ein, die im aktuellen Bereich sichtbar sind (versteckte Felder fangen keine Klicks ab). */
    private void syncWidgets() {
        this.removeWidget(searchBox);
        this.removeWidget(marketPriceBox);
        this.removeWidget(marketAmountBox);
        this.removeWidget(lottoNumberBox);
        if (current == Tab.SHOP && (shopMode == ShopMode.BUY || shopMode == ShopMode.SELL)) this.addWidget(searchBox);
        if (current == Tab.SHOP && shopMode == ShopMode.OFFER) {
            this.addWidget(marketPriceBox);
            this.addWidget(marketAmountBox);
        }
        if (current == Tab.GAMES && gameSub == 1) this.addWidget(lottoNumberBox);
    }

    @Override
    public boolean isPauseScreen() {
        return false; // Auf dem Server soll das Spiel weiterlaufen.
    }

    /** Nur Anzeige: Der Server prueft Owner/Admin bei jeder Aktion selbst noch einmal. */
    private boolean isAdmin() {
        return ClientEconomyState.rank >= 1;
    }

    private void requestSync() {
        ClientPlayNetworking.send(Packets.RequestSync.INSTANCE);
    }

    private float progress() {
        float t = Math.min(1f, (System.currentTimeMillis() - openedAt) / (float) OPEN_MS);
        return 1f - (1f - t) * (1f - t); // ease-out
    }

    /** Sekunden seit dem letzten Tab-Wechsel (fuer Einblend-Animationen). */
    private float tabT() {
        return (System.currentTimeMillis() - tabChangedAt) / 1000f;
    }

    private float easeOut(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    /** Zeilen blenden nacheinander ein. */
    private float rowP(int index, float p) {
        float t = (tabT() * 1000f - index * 45f) / 220f;
        return p * easeOut(t);
    }

    private List<Tab> visibleTabs() {
        List<Tab> list = new ArrayList<>();
        for (Tab t : Tab.values()) {
            if (t.adminOnly && !isAdmin()) continue;
            list.add(t);
        }
        return list;
    }

    private int tabH() {
        int n = Math.max(1, visibleTabs().size());
        int start = compact ? 32 : 40;
        int reserve = compact ? 8 : 30;
        return Math.max(compact ? 13 : 15, Math.min(22, (H - start - reserve) / n - TAB_GAP));
    }
    private int tabX() { return left + 8; }
    private int tabW() { return SIDEBAR_W - 16; }
    private int tabY(int i) { return top + (compact ? 32 : 40) + i * (tabH() + TAB_GAP); }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ------------------------------------------------------------------ Zustandswechsel

    public void selectTabIndex(int index) {
        List<Tab> tabs = visibleTabs();
        if (index >= 0 && index < tabs.size()) selectTab(tabs.get(index));
    }

    private void selectTab(Tab t) {
        leaveAmountInput();
        leaveCompose();
        socPage = 0;
        current = t;
        lastTab = t;
        mode = Mode.LIST;
        page = 0;
        shopPage = 0;
        homePage = 0;
        boardPage = 0;
        tabChangedAt = System.currentTimeMillis();
        syncWidgets();
        requestSync();
        if (current == Tab.SHOP) ClientPlayNetworking.send(new Packets.MarketRequest());
        if (current == Tab.LIVEMAP) liveMap.onTabOpened(this.minecraft);
    }

    private void setShopMode(ShopMode m) {
        shopMode = m;
        shopPage = 0;
        boardPage = 0;
        syncWidgets();
        if (m == ShopMode.BOARD) ClientPlayNetworking.send(new Packets.MarketRequest());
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
        g.text(this.font, s, x, y, Theme.alpha(color, p), true);
    }

    private void textRight(GuiGraphicsExtractor g, String s, int rightX, int y, int color, float p) {
        g.text(this.font, s, rightX - this.font.width(s), y, Theme.alpha(color, p), true);
    }

    private String fit(String s, int maxWidth) {
        if (s == null) return "";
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
            bg = Theme.hover();
            fg = Theme.MUTED;
        } else if (primary) {
            bg = hover ? Theme.accentHover() : Theme.accent();
            fg = 0xFF14161C;
        } else {
            bg = hover ? Theme.mix(Theme.hover(), 0xFFFFFFFF, 0.08f) : Theme.hover();
            fg = Theme.TEXT;
        }
        int rad = Math.min(8, Math.max(4, h / 2));
        if (hover) Theme.round(g, x - 1, y - 1, x + w + 1, y + h + 1, rad + 1, Theme.alpha(Theme.accent(), 0.45f * p));
        Theme.round(g, x, y, x + w, y + h, rad, Theme.alpha(bg, p));
        String shown = fit(label, w - 6);
        int tx = x + (w - this.font.width(shown)) / 2;
        int ty = y + (h - this.font.lineHeight) / 2 + 1;
        g.text(this.font, shown, tx, ty, Theme.alpha(fg, p), false);
        if (enabled) {
            buttons.add(new Btn(x, y, w, h, action));
        }
    }

    // ------------------------------------------------------------------ Hauptzeichnung

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        buttons.clear();
        long now = System.currentTimeMillis();

        float p = progress();
        W = this.width;
        H = this.height;
        left = 0;
        top = 0;
        // Kompakter Modus bei grosser GUI-Skalierung (z. B. Gui Scale 4): schmalere Sidebar, kleinere Abstaende
        compact = H < 235 || W < 420;
        SIDEBAR_W = compact ? 96 : 128;
        if (current == Tab.ADMIN && !isAdmin()) selectTab(Tab.ACCOUNT); // Admin-Bereich nur fuer Admins
        int accent = Theme.accent();

        // Vollbild-Hintergrund mit sanftem Einblenden & saisonaler Stimmung
        g.fill(0, 0, W, H, Theme.alpha(Theme.bg(), 0.96f * p));
        Theme.renderSeasonBackdrop(g, W, H, SIDEBAR_W, now, p);
        // Sidebar gleitet von links herein
        int sbx = left - (int) ((1f - p) * SIDEBAR_W);
        Theme.round(g, sbx, top, sbx + SIDEBAR_W, top + H, 0, Theme.sidebar());
        g.fill(sbx + SIDEBAR_W - 1, top, sbx + SIDEBAR_W, top + H, Theme.alpha(accent, 0.25f));

        g.text(this.font, fit(ClientEconomyState.displayName, SIDEBAR_W - 20), sbx + 12, top + 10, accent, true);
        // Akzentlinie wandert langsam hin und her
        int slide = (int) ((Math.sin(now / 900.0) * 0.5 + 0.5) * (SIDEBAR_W - 24 - 28));
        Theme.pill(g, sbx + 12, top + 24, sbx + SIDEBAR_W - 12, top + 26, Theme.alpha(Theme.hover(), p));
        Theme.pill(g, sbx + 12 + slide, top + 24, sbx + 12 + slide + 28, top + 26, Theme.alpha(accent, p));

        List<Tab> tabs = visibleTabs();
        int th = tabH();
        int selIndex = Math.max(0, tabs.indexOf(current));
        float targetY = tabY(selIndex);
        if (selY < 0) selY = targetY;
        selY += (targetY - selY) * 0.28f;
        int sy = Math.round(selY);
        Theme.round(g, sbx + 8, sy, sbx + 8 + tabW(), sy + th, 6, Theme.alpha(Theme.card(), p));
        Theme.pill(g, sbx + 10, sy + 4, sbx + 12, sy + th - 4, Theme.alpha(accent, p));

        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            int x = sbx + 8, y = tabY(i), w = tabW();
            boolean hover = inside(mouseX, mouseY, tabX(), y, w, th);
            boolean selected = t == current;
            if (!selected && hover) Theme.round(g, x, y, x + w, y + th, 6, Theme.alpha(Theme.hover(), p));
            int color = selected ? Theme.TEXT : (hover ? 0xFFC9CEDC : Theme.MUTED);
            int off = selected ? 4 : (hover ? 3 : 0);
            String key = i < 9 ? Integer.toString(i + 1) : (i == 9 ? "0" : "");
            g.text(this.font, fit(t.label(), w - (compact ? 16 : 30)), x + (compact ? 7 : 10) + off, y + (th - this.font.lineHeight) / 2 + 1, Theme.alpha(color, p), selected);
            if (!key.isEmpty() && !compact) {
                g.text(this.font, key, x + w - 4 - this.font.width(key), y + (th - this.font.lineHeight) / 2 + 1, Theme.alpha(Theme.MUTED, 0.55f * p), false);
            }
        }
        if (!compact) {
            if (Theme.season() != Theme.Season.NEUTRAL) {
                String badge = Theme.seasonBadgeLabel();
                int bw = Math.min(SIDEBAR_W - 20, this.font.width(badge) + 12);
                Theme.pill(g, sbx + 10, top + H - 30, sbx + 10 + bw, top + H - 18, Theme.alpha(Theme.card(), 0.9f * p));
                g.text(this.font, fit(badge, bw - 8), sbx + 16, top + H - 28, Theme.alpha(accent, p), false);
            }
            g.text(this.font, fit(tr("menu.esc_close"), SIDEBAR_W - 20), sbx + 12, top + H - 13, Theme.alpha(Theme.MUTED, p), false);
        }

        // Inhaltsbereich (zentriert, begrenzte Breite damit nichts auseinanderlaeuft)
        int cw = Math.max(190, Math.min(W - SIDEBAR_W - (compact ? 22 : 40), 640));
        int cx = left + SIDEBAR_W + Math.max(compact ? 9 : 14, (W - SIDEBAR_W - cw) / 2);
        int cy = top + (compact ? 8 : 14);
        float ct = easeOut(tabT() / 0.2f);
        float pc = p * ct;
        int slideX = (int) ((1f - ct) * 14f);

        // Kopf: Titel links, Kontostand rechts
        g.text(this.font, current.label(), cx + slideX, cy, Theme.alpha(Theme.TEXT, pc), true);
        int ul = (int) (28 + 40 * ct);
        Theme.pill(g, cx + slideX, cy + 13, cx + slideX + ul, cy + 15, Theme.alpha(accent, pc));
        String bal = Money.format(ClientEconomyState.balance);
        textRight(g, bal, cx + cw, cy, Theme.GREEN, pc);

        int contentY = cy + (compact ? 22 : 26);
        int availH = H - contentY - (compact ? 6 : 12);
        payRows = Math.max(2, (availH - 42 - 14 - 18) / 26);
        shopRows = Math.max(3, (availH - 64 - 18) / 24);
        socRows = Math.max(2, (availH - 24 - 18) / 26);
        homeRows = Math.max(2, (availH - 44 - 16) / 30);
        boardRows = Math.max(2, (availH - 22 - 20) / 22);

        int ccx = cx + slideX;
        lastContentX = ccx;
        lastContentY = contentY;
        lastContentW = cw;
        switch (current) {
            case ACCOUNT -> renderAccount(g, ccx, contentY, cw, pc);
            case ECONOMY -> renderEconomy(g, mouseX, mouseY, delta, ccx, contentY, cw, pc);
            case SHOP -> renderShop(g, mouseX, mouseY, ccx, contentY, cw, pc);
            case STOCK -> renderStock(g, mouseX, mouseY, ccx, contentY, cw, pc);
            case HOMES -> renderHomes(g, mouseX, mouseY, ccx, contentY, cw, pc);
            case LIVEMAP -> liveMap.render(g, this.minecraft, this.font, mouseX, mouseY, ccx, contentY, cw, availH, pc,
                    (bx, by, bw, bh, lbl, pri, act) -> button(g, mouseX, mouseY, bx, by, bw, bh, lbl, pri, pc, act));
            case REWARDS -> renderRewards(g, mouseX, mouseY, ccx, contentY, cw, pc);
            case SOCIAL -> renderSocial(g, mouseX, mouseY, delta, ccx, contentY, cw, pc);
            case GAMES -> renderGames(g, mouseX, mouseY, ccx, contentY, cw, pc);
            case SETTINGS -> renderSettings(g, mouseX, mouseY, ccx, contentY, cw, pc);
            case ADMIN -> renderAdmin(g, mouseX, mouseY, delta, ccx, contentY, cw, pc);
        }
    }

    // ------------------------------------------------------------------ Account

    private void renderAccount(GuiGraphicsExtractor g, int x, int y, int w, float p) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) return;
        float grow = easeOut(tabT() / 0.6f);

        Theme.card(g, x, y, x + w, y + 44, 8, Theme.alpha(Theme.card(), p), Theme.alpha(Theme.border(), 0.45f * p));
        Theme.pill(g, x + 3, y + 8, x + 5, y + 36, Theme.alpha(Theme.accent(), p));
        g.text(this.font, fit(player.getName().getString(), w - 120), x + 12, y + 10, Theme.alpha(Theme.TEXT, p), true);
        text(g, tr("account.level", ClientEconomyState.level), x + 12, y + 26, Theme.MUTED, p);
        if (ClientEconomyState.rank > 0) {
            boolean owner = ClientEconomyState.rank >= 2;
            String r = tr(owner ? "rank.owner" : "rank.admin");
            g.text(this.font, r, x + w - 12 - this.font.width(r), y + 10, Theme.alpha(owner ? GOLD : Theme.accent(), p), true);
        }

        int by = y + 52;
        Theme.card(g, x, by, x + w, by + 62, 8, Theme.alpha(Theme.card(), p), Theme.alpha(Theme.border(), 0.45f * p));
        float maxHealth = Math.max(1f, player.getMaxHealth());
        bar(g, x + 12, by + 10, w - 24, tr("account.health"),
                String.format("%.0f / %.0f", player.getHealth(), maxHealth),
                player.getHealth() / maxHealth * grow, Theme.HEALTH, p);
        int food = player.getFoodData().getFoodLevel();
        bar(g, x + 12, by + 34, w - 24, tr("account.hunger"), food + " / 20", food / 20f * grow, Theme.FOOD, p);

        int my = by + 70;
        if (my + 40 > H - 6) return; // Kontostand steht ohnehin oben rechts
        Theme.card(g, x, my, x + w, my + 40, 8, Theme.alpha(Theme.card(), p), Theme.alpha(Theme.border(), 0.45f * p));
        text(g, tr("account.balance"), x + 12, my + 8, Theme.MUTED, p);
        g.text(this.font, Money.format(ClientEconomyState.balance), x + 12, my + 21, Theme.alpha(Theme.GREEN, p), true);
    }

    private void bar(GuiGraphicsExtractor g, int x, int y, int w, String label, String value,
                     float fraction, int color, float p) {
        text(g, label, x, y, Theme.MUTED, p);
        textRight(g, value, x + w, y, Theme.TEXT, p);
        int by = y + 11;
        Theme.pill(g, x, by, x + w, by + 6, Theme.alpha(Theme.hover(), p));
        int fw = (int) (w * Math.max(0f, Math.min(1f, fraction)));
        if (fw >= 4) {
            Theme.pill(g, x, by, x + fw, by + 6, Theme.alpha(color, p));
        }
    }

    // ------------------------------------------------------------------ Economy (Pay)

    private void renderEconomy(GuiGraphicsExtractor g, int mx, int my, float delta, int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 34, 8, Theme.alpha(Theme.card(), p));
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
            Theme.round(g, x, y + 14, x + w, y + 44, 8, Theme.alpha(Theme.card(), p));
            text(g, fit(tr("economy.no_players"), w - 24), x + 12, y + 25, Theme.MUTED, p);
            return;
        }

        int pages = (players.size() + payRows - 1) / payRows;
        if (page >= pages) page = pages - 1;

        int ry = y + 14;
        int first = page * payRows;
        for (int i = first; i < Math.min(players.size(), (page + 1) * payRows); i++) {
            Packets.PlayerEntry entry = players.get(i);
            float rp = rowP(i - first, p);
            Theme.round(g, x, ry, x + w, ry + 22, 8, Theme.alpha(Theme.card(), rp));
            text(g, fit(entry.name(), w - 80), x + 12, ry + 7, Theme.TEXT, rp);
            button(g, mx, my, x + w - 52, ry + 3, 46, 16, tr("economy.pay"), true, rp, () -> startPay(entry));
            ry += 26;
        }

        if (pages > 1) {
            renderPager(g, mx, my, x, w, y + 14 + payRows * 26 + 2, page, pages, p,
                    () -> { if (page > 0) page--; }, () -> { if (page < pages - 1) page++; });
        }
    }

    private void renderPager(GuiGraphicsExtractor g, int mx, int my, int x, int w, int py,
                             int currentPage, int pages, float p, Runnable prev, Runnable next) {
        String label = (currentPage + 1) + " / " + pages;
        textRight(g, label, x + w - 42, py + 3, Theme.MUTED, p);
        button(g, mx, my, x + w - 38, py, 17, 14, "<", false, p, prev);
        button(g, mx, my, x + w - 19, py, 17, 14, ">", false, p, next);
    }

    private void renderAmount(GuiGraphicsExtractor g, int mx, int my, float delta, int x, int y, int w, float p) {
        amountText = amountBox.getValue();
        text(g, fit(tr("economy.pay_to", target.name()), w), x, y, Theme.TEXT, p);

        int iy = y + 16;
        Theme.round(g, x, iy, x + w, iy + 22, 8, Theme.alpha(Theme.card(), p));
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
        Theme.round(g, x, y, x + w, y + 56, 8, Theme.alpha(Theme.card(), p));
        text(g, fit(tr("economy.confirm_q", Money.format(amount)), w - 24), x + 12, y + 12, Theme.TEXT, p);
        text(g, fit(tr("economy.confirm_to", target.name()), w - 24), x + 12, y + 28, Theme.MUTED, p);

        int by = y + 66;
        button(g, mx, my, x, by, 90, 18, tr("economy.yes"), true, p, () -> {
            ClientPlayNetworking.send(new Packets.PayRequest(target.id(), amount));
            backToList();
        });
        button(g, mx, my, x + 98, by, 90, 18, tr("economy.no"), false, p, this::backToList);
    }

    // ------------------------------------------------------------------ Shop (Kaufen / Verkaufen / Anbieten / Angebote)

    private String lowerName(String id) {
        return NAME_LOWER.computeIfAbsent(id, k -> ItemIcons.name(k).toLowerCase(Locale.ROOT));
    }

    private int haveCount(String itemId) {
        if (this.minecraft.player == null) return 0;
        return ItemIcons.count(this.minecraft.player.getInventory(), itemId);
    }

    /** Gefilterte Liste wird zwischengespeichert, weil der Shop sehr viele Eintraege haben kann. */
    private List<Packets.ShopEntry> shopList() {
        String q = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        long bucket = shopMode == ShopMode.SELL ? System.currentTimeMillis() / 500L : 0L;
        String key = shopMode + "|" + category + "|" + q + "|" + ClientEconomyState.shop.size() + "|" + bucket;
        if (key.equals(shopCacheKey)) return shopCache;
        List<Packets.ShopEntry> out = new ArrayList<>();
        for (Packets.ShopEntry e : ClientEconomyState.shop) {
            if (!category.equals("all") && !e.category().equals(category)) continue;
            if (shopMode == ShopMode.SELL) {
                if (e.sell() <= 0 || haveCount(e.item()) <= 0) continue;
            } else if (e.buy() <= 0) {
                continue;
            }
            if (!q.isEmpty() && !lowerName(e.item()).contains(q) && !e.item().contains(q)) continue;
            out.add(e);
        }
        shopCache = out;
        shopCacheKey = key;
        return out;
    }

    private void renderShop(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        // Modus-Leiste: Kaufen | Verkaufen | Anbieten | Angebote
        String[] labels = {tr("shop.buy_tab"), tr("shop.sell_tab"), tr("shop.offer_tab"), tr("shop.board_tab")};
        ShopMode[] modes = ShopMode.values();
        int bw = (w - 3 * 4) / 4;
        for (int i = 0; i < modes.length; i++) {
            ShopMode m = modes[i];
            button(g, mx, my, x + i * (bw + 4), y, bw, 16, labels[i], m == shopMode, p, () -> setShopMode(m));
        }
        int y1 = y + 22;
        switch (shopMode) {
            case BUY, SELL -> renderShopList(g, mx, my, x, y1, w, p);
            case OFFER -> renderOffer(g, mx, my, x, y1, w, p);
            case BOARD -> renderBoard(g, mx, my, x, y1, w, p);
        }
    }

    private void renderShopList(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        boolean sell = shopMode == ShopMode.SELL;
        // Suchfeld
        Theme.round(g, x, y, x + w, y + 16, 8, Theme.alpha(Theme.card(), p));
        searchBox.setX(x + 22);
        searchBox.setY(y);
        searchBox.setWidth(w - 28);
        searchBox.extractRenderState(g, mx, my, 0);
        if (searchBox.getValue().isEmpty()) text(g, tr("shop.search"), x + 22, y + 4, Theme.MUTED, p);
        Theme.circle(g, x + 10, y + 7, 2.8f, Theme.alpha(Theme.MUTED, p));
        Theme.circle(g, x + 10, y + 7, 1.5f, Theme.alpha(Theme.card(), p));
        Theme.pill(g, x + 12, y + 9, x + 15, y + 11, Theme.alpha(Theme.MUTED, p));

        // Kategorien
        int chipW = (w - 5 * 3) / 6;
        int cy = y + 21;
        for (int i = 0; i < CATEGORIES.size(); i++) {
            String cat = CATEGORIES.get(i);
            button(g, mx, my, x + i * (chipW + 3), cy, chipW, 14, tr("cat." + cat), cat.equals(category), p,
                    () -> { category = cat; shopPage = 0; });
        }

        List<Packets.ShopEntry> list = shopList();
        int ly = y + 41;

        if (list.isEmpty()) {
            Theme.round(g, x, ly, x + w, ly + 30, 8, Theme.alpha(Theme.card(), p));
            text(g, fit(tr(sell ? "shop.nothing_to_sell" : "shop.empty"), w - 24), x + 12, ly + 11, Theme.MUTED, p);
            return;
        }

        int pages = (list.size() + shopRows - 1) / shopRows;
        if (shopPage >= pages) shopPage = pages - 1;

        int ry = ly;
        int first = shopPage * shopRows;
        for (int i = first; i < Math.min(list.size(), first + shopRows); i++) {
            renderShopRow(g, mx, my, list.get(i), x, ry, w, rowP(i - first, p), sell);
            ry += 24;
        }

        if (pages > 1) {
            renderPager(g, mx, my, x, w, ly + shopRows * 24 + 2, shopPage, pages, p,
                    () -> { if (shopPage > 0) shopPage--; }, () -> { if (shopPage < pages - 1) shopPage++; });
        }
    }

    private void renderShopRow(GuiGraphicsExtractor g, int mx, int my, Packets.ShopEntry e,
                               int x, int y, int w, float p, boolean sell) {
        Theme.round(g, x, y, x + w, y + 22, 8, Theme.alpha(Theme.card(), p));
        ItemIcons.draw(g, e.item(), x + 4, y + 3);
        boolean narrow = w < 280;
        int bb = narrow ? 24 : 29;
        int btnW = sell ? 78 : 3 * (bb + 2);
        int priceW = narrow ? 56 : 70;
        int nameW = Math.max(50, w - 26 - btnW - priceW - 14);
        text(g, fit(ItemIcons.name(e.item()), nameW), x + 26, y + 7, Theme.TEXT, p);
        int px = x + 26 + nameW + 4;

        if (!sell) {
            text(g, fit(Money.format(e.buy()), priceW), px, y + 7, Theme.GREEN, p);
            int bx = x + w - btnW;
            int[] amounts = {1, 16, 64};
            for (int i = 0; i < amounts.length; i++) {
                int n = amounts[i];
                boolean affordable = ClientEconomyState.balance >= e.buy() * n;
                buttonEx(g, mx, my, bx + i * (bb + 2), y + 3, bb, 16, "x" + n, true, affordable, p,
                        () -> ClientPlayNetworking.send(new Packets.BuyRequest(e.item(), n)));
            }
        } else {
            int have = haveCount(e.item());
            text(g, fit(Money.format(e.sell()), priceW), px, y + 7, Theme.GREEN, p);
            int bx = x + w - 78;
            button(g, mx, my, bx, y + 3, 28, 16, "x1", false, p,
                    () -> ClientPlayNetworking.send(new Packets.SellRequest(e.item(), 1)));
            button(g, mx, my, bx + 30, y + 3, 46, 16, tr("shop.sell_all") + " " + have, true, p,
                    () -> ClientPlayNetworking.send(new Packets.SellRequest(e.item(), -1)));
        }
    }

    /** Eigene Items aus dem Inventar mit Preis in den Shop (Spieler-Markt) stellen. */
    private void renderOffer(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        if (this.minecraft == null || this.minecraft.player == null) return;
        var inventory = this.minecraft.player.getInventory();
        Theme.round(g, x, y, x + w, y + 130, 8, Theme.alpha(Theme.card(), p));
        text(g, tr("shop.pick_item"), x + 10, y + 6, Theme.TEXT, p);
        offerGridX = x + 10;
        offerGridY = y + 20;
        for (int slot = 0; slot < 36; slot++) {
            // Hotbar liegt im Spiel unten: Reihen 1-3 = Slots 9-35, letzte Reihe = Hotbar 0-8
            int row = slot / 9, col = slot % 9;
            int invSlot = row == 3 ? col : 9 + row * 9 + col;
            int sx = offerGridX + col * 21, sy = offerGridY + row * 18;
            var stack = inventory.getItem(invSlot);
            boolean chosen = !stack.isEmpty() && !selectedMarketItem.isEmpty()
                    && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(selectedMarketItem);
            boolean hover = inside(mx, my, sx, sy, 19, 17);
            if (chosen) Theme.round(g, sx - 1, sy - 1, sx + 20, sy + 18, Theme.alpha(Theme.accent(), p));
            Theme.round(g, sx, sy, sx + 19, sy + 17, 5, Theme.alpha(hover ? Theme.hover() : Theme.bg(), p));
            if (!stack.isEmpty()) {
                g.item(stack, sx + 1, sy);
                if (stack.getCount() > 1) text(g, Integer.toString(stack.getCount()), sx + 10, sy + 10, Theme.TEXT, p);
            }
        }
        var selected = selectedMarketItem.isEmpty() ? net.minecraft.world.item.ItemStack.EMPTY : ItemIcons.stack(selectedMarketItem);
        int infoX = offerGridX + 9 * 21 + 8;
        int infoW = x + w - infoX - 8;
        if (infoW >= 60) {
            text(g, fit(selected.isEmpty() ? tr("shop.none_selected") : selected.getHoverName().getString(), infoW), infoX, y + 22, Theme.TEXT, p);
            text(g, fit(tr("shop.offer_hint"), infoW), infoX, y + 36, Theme.MUTED, p);
        }

        int fy = y + 108;
        text(g, tr("shop.amount"), x + 10, fy - 11, Theme.MUTED, p);
        text(g, tr("shop.price"), x + 66, fy - 11, Theme.MUTED, p);
        marketAmountText = marketAmountBox.getValue();
        marketPriceText = marketPriceBox.getValue();
        Theme.round(g, x + 8, fy, x + 60, fy + 18, 7, Theme.alpha(Theme.hover(), p));
        marketAmountBox.setX(x + 14); marketAmountBox.setY(fy + 1); marketAmountBox.setWidth(42);
        marketAmountBox.extractRenderState(g, mx, my, 0);
        int priceW = Math.max(70, Math.min(110, w - 66 - 100));
        Theme.round(g, x + 64, fy, x + 64 + priceW, fy + 18, 7, Theme.alpha(Theme.hover(), p));
        marketPriceBox.setX(x + 70); marketPriceBox.setY(fy + 1); marketPriceBox.setWidth(priceW - 12);
        marketPriceBox.extractRenderState(g, mx, my, 0);
        int bx = x + 64 + priceW + 6;
        buttonEx(g, mx, my, bx, fy, x + w - 8 - bx, 18, tr("shop.offer_btn"), true, !selectedMarketItem.isEmpty(), p, () -> {
            try {
                int amt = Integer.parseInt(marketAmountBox.getValue().trim());
                long price = Long.parseLong(marketPriceBox.getValue().trim());
                if (amt > 0 && amt <= 64 && price > 0) {
                    ClientPlayNetworking.send(new Packets.MarketCreate(selectedMarketItem, amt, price));
                    setShopMode(ShopMode.BOARD);
                }
            } catch (NumberFormatException ignored) { /* ungueltige Eingabe */ }
        });
    }

    private void renderBoard(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        if (this.minecraft == null || this.minecraft.player == null) return;
        text(g, tr("shop.board_title"), x, y + 3, Theme.TEXT, p);
        button(g, mx, my, x + w - 92, y, 92, 16, tr("shop.refresh"), false, p, () -> ClientPlayNetworking.send(new Packets.MarketRequest()));
        List<Packets.MarketEntry> listings = ClientEconomyState.market;
        int ly = y + 22;
        if (listings.isEmpty()) {
            Theme.round(g, x, ly, x + w, ly + 30, 8, Theme.alpha(Theme.card(), p));
            text(g, fit(tr("shop.board_empty"), w - 24), x + 12, ly + 11, Theme.MUTED, p);
            return;
        }
        int pages = Math.max(1, (listings.size() + boardRows - 1) / boardRows);
        boardPage = Math.min(boardPage, pages - 1);
        int from = boardPage * boardRows, to = Math.min(listings.size(), from + boardRows);
        for (int i = from; i < to; i++) {
            Packets.MarketEntry e = listings.get(i);
            int yy = ly + (i - from) * 22;
            float rp = rowP(i - from, p);
            Theme.round(g, x, yy, x + w, yy + 20, 8, Theme.alpha(Theme.card(), rp));
            ItemIcons.draw(g, e.item(), x + 3, yy + 2);
            boolean mine = e.seller().equals(this.minecraft.player.getUUID());
            int btnW = 52;
            int priceW = 72;
            int sellerW = Math.max(30, Math.min(70, w / 5));
            int nameW = Math.max(40, w - 24 - btnW - priceW - sellerW - 22);
            text(g, fit(ItemIcons.name(e.item()) + " x" + e.amount(), nameW), x + 24, yy + 6, Theme.TEXT, rp);
            int px = x + 24 + nameW + 4;
            text(g, fit(Money.format(e.price()), priceW), px, yy + 6, Theme.GREEN, rp);
            text(g, fit(e.sellerName(), sellerW), px + priceW + 4, yy + 6, Theme.MUTED, rp);
            if (mine) button(g, mx, my, x + w - btnW - 4, yy + 2, btnW, 16, tr("shop.remove"), false, rp, () -> ClientPlayNetworking.send(new Packets.MarketCancel(e.id())));
            else button(g, mx, my, x + w - btnW - 4, yy + 2, btnW, 16, tr("shop.buy_btn"), true, rp, () -> ClientPlayNetworking.send(new Packets.MarketBuy(e.id())));
        }
        if (pages > 1) {
            renderPager(g, mx, my, x, w, ly + boardRows * 22 + 2, boardPage, pages, p,
                    () -> { if (boardPage > 0) boardPage--; }, () -> { if (boardPage < pages - 1) boardPage++; });
        }
    }

    // ------------------------------------------------------------------ Kursmarkt

    private void runCommand(String command) {
        if (this.minecraft != null && this.minecraft.player != null) this.minecraft.player.connection.sendCommand(command);
    }

    private void renderStock(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 36, 8, Theme.alpha(Theme.card(), p));
        text(g, tr("stock.title"), x + 12, y + 7, Theme.TEXT, p);
        text(g, fit(tr("stock.sub"), w - 24), x + 12, y + 21, Theme.MUTED, p);
        button(g, mx, my, x, y + 42, w, 18, tr("stock.refresh"), true, p, () -> runCommand("stock list"));
        String[] symbols = {"GOLD", "IRON", "DIAMOND"};
        int yy = y + 66;
        for (int i = 0; i < symbols.length; i++) {
            String symbol = symbols[i];
            if (yy + 26 > H - 6) break;
            float rp = rowP(i, p);
            Theme.round(g, x, yy, x + w, yy + 26, 8, Theme.alpha(Theme.card(), rp));
            text(g, symbol, x + 12, yy + 9, Theme.TEXT, rp);
            button(g, mx, my, x + w - 96, yy + 4, 44, 18, tr("stock.buy"), true, rp, () -> runCommand("stock buy " + symbol + " 1"));
            button(g, mx, my, x + w - 48, yy + 4, 44, 18, tr("stock.sell"), false, rp, () -> runCommand("stock sell " + symbol + " 1"));
            yy += 30;
        }
    }

    // ------------------------------------------------------------------ Homes

    private static String dimName(String dim) {
        if (dim == null) return "?";
        if (dim.endsWith("the_nether")) return tr("dim.nether");
        if (dim.endsWith("the_end")) return tr("dim.end");
        if (dim.endsWith("overworld")) return tr("dim.overworld");
        int i = dim.indexOf(':');
        return i >= 0 ? dim.substring(i + 1) : dim;
    }

    private static String pretty(String name) {
        return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private void renderHomes(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        List<Packets.HomeEntry> homes = ClientEconomyState.homes;
        int combat = ClientEconomyState.combatLeftSeconds();
        boolean spectating = ClientEconomyState.spectating;

        boolean canSave = homes.size() < MAX_HOMES && !spectating;
        buttonEx(g, mx, my, x, y, Math.min(150, w - 80), 20, tr("homes.save"), true, canSave, p,
                () -> ClientPlayNetworking.send(new Packets.HomeSave("")));
        textRight(g, homes.size() + " / " + MAX_HOMES, x + w, y + 6, Theme.MUTED, p);

        if (combat > 0) {
            text(g, fit(tr("homes.combat", combat), w), x, y + 26, Theme.HEALTH, p);
        } else {
            text(g, fit(tr("homes.free"), w), x, y + 26, Theme.MUTED, p);
        }

        int ly = y + 40;
        if (homes.isEmpty()) {
            Theme.round(g, x, ly, x + w, ly + 30, 8, Theme.alpha(Theme.card(), p));
            text(g, fit(tr("homes.empty"), w - 24), x + 12, ly + 11, Theme.MUTED, p);
            return;
        }
        int pages = (homes.size() + homeRows - 1) / homeRows;
        if (homePage >= pages) homePage = pages - 1;
        int first = homePage * homeRows;
        int ry = ly;
        for (int i = first; i < Math.min(homes.size(), first + homeRows); i++) {
            Packets.HomeEntry h = homes.get(i);
            float rp = rowP(i - first, p);
            int col = ClientSettings.COLORS[Math.max(0, Math.min(ClientSettings.COLORS.length - 1, h.color()))];
            Theme.round(g, x, ry, x + w, ry + 28, 8, Theme.alpha(Theme.card(), rp));
            Theme.round(g, x + 6, ry + 6, x + 20, ry + 22, Theme.alpha(col, rp));
            int btns = 34 + 4 + 40 + 4 + 18 + 8;
            text(g, fit(pretty(h.name()), w - 28 - btns), x + 26, ry + 5, Theme.TEXT, rp);
            text(g, fit(h.x() + " " + h.y() + " " + h.z() + "  " + dimName(h.dim()), w - 28 - btns), x + 26, ry + 16, Theme.MUTED, rp);
            int bx = x + w - btns + 4;
            boolean canTp = combat <= 0 && !spectating;
            buttonEx(g, mx, my, bx, ry + 6, 34, 16, "TP", true, canTp, rp, () -> ClientPlayNetworking.send(new Packets.HomeTeleport(h.name())));
            int next = (h.color() + 1) % ClientSettings.COLORS.length;
            button(g, mx, my, bx + 38, ry + 6, 40, 16, tr("homes.color"), false, rp, () -> ClientPlayNetworking.send(new Packets.HomeColor(h.name(), next)));
            button(g, mx, my, bx + 82, ry + 6, 18, 16, "X", false, rp, () -> ClientPlayNetworking.send(new Packets.HomeDelete(h.name())));
            ry += 30;
        }
        if (pages > 1) {
            renderPager(g, mx, my, x, w, ly + homeRows * 30 + 2, homePage, pages, p,
                    () -> { if (homePage > 0) homePage--; }, () -> { if (homePage < pages - 1) homePage++; });
        }
    }

    // ------------------------------------------------------------------ Belohnungen

    private void renderRewards(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        float grow = easeOut(tabT() / 0.7f);
        // Level + XP
        Theme.round(g, x, y, x + w, y + 44, 8, Theme.alpha(Theme.card(), p));
        g.text(this.font, tr("rewards.level", ClientEconomyState.level), x + 12, y + 7,
                Theme.alpha(Theme.TEXT, p), true);
        float frac = ClientEconomyState.xpNeeded <= 0 ? 0f
                : (float) ClientEconomyState.xp / (float) ClientEconomyState.xpNeeded;
        bar(g, x + 12, y + 20, w - 24, tr("rewards.xp"),
                ClientEconomyState.xp + " / " + ClientEconomyState.xpNeeded, frac * grow, Theme.accent(), p);

        // Tagesbelohnung
        int sy = y + 50;
        Theme.round(g, x, sy, x + w, sy + 44, 8, Theme.alpha(Theme.card(), p));
        boolean can = ClientEconomyState.canClaim;
        if (can) { // leuchtender Rand, solange etwas abzuholen ist
            float pulse = 0.25f + 0.2f * (float) Math.sin(System.currentTimeMillis() / 250.0);
            Theme.round(g, x - 1, sy - 1, x + w + 1, sy + 45, 9, Theme.alpha(Theme.GREEN, pulse * p));
            Theme.round(g, x, sy, x + w, sy + 44, 8, Theme.alpha(Theme.card(), p));
        }
        g.text(this.font, fit(tr("rewards.streak", ClientEconomyState.streak), w - 120), x + 12, sy + 8,
                Theme.alpha(Theme.TEXT, p), true);
        text(g, fit(tr("rewards.next", Money.format(ClientEconomyState.nextReward)), w - 120), x + 12, sy + 26, Theme.MUTED, p);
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

        int cols = w >= 330 ? 3 : 2;
        int colW = (w - (cols - 1) * 6) / cols;
        for (int i = 0; i < ACHIEVEMENT_IDS.length; i++) {
            String id = ACHIEVEMENT_IDS[i];
            boolean done = ClientEconomyState.achievements.contains(id);
            int cx = x + (i % cols) * (colW + 6);
            int cy = ay + 14 + (i / cols) * 18;
            if (cy + 16 > H - 6) continue;
            float rp = rowP(i, p);
            Theme.round(g, cx, cy, cx + colW, cy + 16, 8, Theme.alpha(Theme.card(), rp));
            Theme.circle(g, cx + 9, cy + 8, 3.0f, Theme.alpha(done ? Theme.GREEN : Theme.hover(), rp));
            text(g, fit(tr("ach." + id), colW - 24), cx + 18, cy + 4, done ? Theme.TEXT : Theme.MUTED, rp);
        }
    }

    // ------------------------------------------------------------------ Soziales

    private void leaveCompose() {
        this.removeWidget(msgBox);
        this.setFocused(null);
        composeKind = 0;
        dmTarget = null;
        msgText = "";
        msgBox.setValue("");
    }

    private void startCompose(int kind, Packets.PlayerEntry t) {
        composeKind = kind;
        dmTarget = t;
        msgText = "";
        msgBox.setValue("");
        this.addWidget(msgBox);
        this.setFocused(msgBox);
    }

    private void sendCompose() {
        String s = msgBox.getValue().trim();
        if (s.isEmpty()) return;
        if (composeKind == 1 && dmTarget != null) {
            ClientPlayNetworking.send(new Packets.SendDm(dmTarget.id(), s));
        } else if (composeKind == 2) {
            ClientPlayNetworking.send(new Packets.AdminAnnounce(s));
        }
        leaveCompose();
    }

    private void renderCompose(GuiGraphicsExtractor g, int mx, int my, float delta, int x, int y, int w, float p) {
        msgText = msgBox.getValue();
        String title = composeKind == 1 && dmTarget != null
                ? tr("social.msg_to", dmTarget.name()) : tr("admin.announce_title");
        text(g, fit(title, w), x, y, Theme.TEXT, p);

        int iy = y + 16;
        Theme.round(g, x, iy, x + w, iy + 22, 8, Theme.alpha(Theme.card(), p));
        msgBox.setX(x + 8);
        msgBox.setY(iy + 3);
        msgBox.setWidth(w - 16);
        msgBox.extractRenderState(g, mx, my, delta);
        if (msgBox.getValue().isEmpty()) {
            text(g, fit(tr(composeKind == 1 ? "social.msg_hint" : "admin.announce_hint"), w - 16), x + 8, iy + 7, Theme.MUTED, p);
        }

        int by = iy + 34;
        buttonEx(g, mx, my, x, by, 90, 18, tr("social.send"), true, !msgBox.getValue().trim().isEmpty(), p,
                this::sendCompose);
        button(g, mx, my, x + 98, by, 90, 18, tr("economy.cancel"), false, p, this::leaveCompose);
    }

    private int[] pageRange(int size) {
        int pages = Math.max(1, (size + socRows - 1) / socRows);
        if (socPage >= pages) socPage = pages - 1;
        if (socPage < 0) socPage = 0;
        return new int[] { socPage * socRows, Math.min(size, (socPage + 1) * socRows), pages };
    }

    private void socPager(GuiGraphicsExtractor g, int mx, int my, int x, int w, int ry, int pages, float p) {
        if (pages > 1) {
            renderPager(g, mx, my, x, w, ry + socRows * 26 + 2, socPage, pages, p,
                    () -> { if (socPage > 0) socPage--; }, () -> { if (socPage < pages - 1) socPage++; });
        }
    }

    private void card(GuiGraphicsExtractor g, int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 22, 8, Theme.alpha(Theme.card(), p));
    }

    private void emptyNote(GuiGraphicsExtractor g, String key, int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 30, 8, Theme.alpha(Theme.card(), p));
        text(g, fit(tr(key), w - 24), x + 12, y + 11, Theme.MUTED, p);
    }

    private boolean isFriend(java.util.UUID id) {
        for (Packets.FriendEntry f : ClientEconomyState.friends) {
            if (f.id().equals(id)) return true;
        }
        return false;
    }

    private boolean isIgnored(java.util.UUID id) {
        for (Packets.PlayerEntry e : ClientEconomyState.ignored) {
            if (e.id().equals(id)) return true;
        }
        return false;
    }

    private void renderSocial(GuiGraphicsExtractor g, int mx, int my, float delta, int x, int y, int w, float p) {
        if (composeKind == 1) {
            renderCompose(g, mx, my, delta, x, y, w, p);
            return;
        }

        Sub[] subs = Sub.values();
        int chipW = (w - 3 * 3) / 4;
        for (int i = 0; i < subs.length; i++) {
            Sub s = subs[i];
            button(g, mx, my, x + i * (chipW + 3), y, chipW, 16, tr("social.sub." + s.name().toLowerCase()),
                    s == sub, p, () -> { sub = s; socPage = 0; });
        }

        int ry = y + 24;
        switch (sub) {
            case FRIENDS -> renderFriends(g, mx, my, x, ry, w, p);
            case ONLINE -> renderOnline(g, mx, my, x, ry, w, p);
            case IGNORED -> renderIgnored(g, mx, my, x, ry, w, p);
            case INBOX -> renderInbox(g, x, ry, w, p);
        }
    }

    private void renderFriends(GuiGraphicsExtractor g, int mx, int my, int x, int ry, int w, float p) {
        List<Packets.FriendEntry> list = new ArrayList<>(ClientEconomyState.friends);
        list.sort(Comparator.comparing((Packets.FriendEntry f) -> !f.online())
                .thenComparing(f -> f.name().toLowerCase()));
        if (list.isEmpty()) {
            emptyNote(g, "social.empty_friends", x, ry, w, p);
            return;
        }
        int[] r = pageRange(list.size());
        int yy = ry;
        for (int i = r[0]; i < r[1]; i++) {
            Packets.FriendEntry f = list.get(i);
            float rp = rowP(i - r[0], p);
            card(g, x, yy, w, rp);
            Theme.circle(g, x + 10, yy + 11, 2.8f, Theme.alpha(f.online() ? Theme.GREEN : Theme.MUTED, rp));
            text(g, fit(f.name(), w - 130), x + 18, yy + 7, f.online() ? Theme.TEXT : Theme.MUTED, rp);
            button(g, mx, my, x + w - 22, yy + 3, 16, 16, "X", false, rp,
                    () -> ClientPlayNetworking.send(new Packets.FriendRemove(f.id())));
            buttonEx(g, mx, my, x + w - 60, yy + 3, 34, 16, tr("social.tpa"), true, f.online(), rp,
                    () -> ClientPlayNetworking.send(new Packets.TpaRequest(f.id())));
            buttonEx(g, mx, my, x + w - 98, yy + 3, 34, 16, tr("social.msg"), false, f.online(), rp,
                    () -> startCompose(1, new Packets.PlayerEntry(f.id(), f.name())));
            yy += 26;
        }
        socPager(g, mx, my, x, w, ry, r[2], p);
    }

    private void renderOnline(GuiGraphicsExtractor g, int mx, int my, int x, int ry, int w, float p) {
        List<Packets.PlayerEntry> list = new ArrayList<>();
        for (Packets.PlayerEntry e : otherPlayers()) {
            if (!isIgnored(e.id())) list.add(e);
        }
        if (list.isEmpty()) {
            emptyNote(g, "social.empty_online", x, ry, w, p);
            return;
        }
        int[] r = pageRange(list.size());
        int yy = ry;
        for (int i = r[0]; i < r[1]; i++) {
            Packets.PlayerEntry e = list.get(i);
            float rp = rowP(i - r[0], p);
            boolean friend = isFriend(e.id());
            card(g, x, yy, w, rp);
            Theme.circle(g, x + 10, yy + 11, 2.8f, Theme.alpha(Theme.GREEN, rp));
            text(g, fit(e.name(), w - 172), x + 18, yy + 7, Theme.TEXT, rp);
            button(g, mx, my, x + w - 52, yy + 3, 48, 16, tr("social.ignore"), false, rp,
                    () -> ClientPlayNetworking.send(new Packets.IgnoreSet(e.id(), true)));
            buttonEx(g, mx, my, x + w - 106, yy + 3, 50, 16,
                    tr(friend ? "social.is_friend" : "social.add_friend"), true, !friend, rp,
                    () -> ClientPlayNetworking.send(new Packets.FriendAdd(e.id())));
            button(g, mx, my, x + w - 144, yy + 3, 34, 16, tr("social.tpa"), false, rp,
                    () -> ClientPlayNetworking.send(new Packets.TpaRequest(e.id())));
            yy += 26;
        }
        socPager(g, mx, my, x, w, ry, r[2], p);
    }

    private void renderIgnored(GuiGraphicsExtractor g, int mx, int my, int x, int ry, int w, float p) {
        List<Packets.PlayerEntry> list = new ArrayList<>(ClientEconomyState.ignored);
        list.sort(Comparator.comparing(e -> e.name().toLowerCase()));
        if (list.isEmpty()) {
            emptyNote(g, "social.empty_ignored", x, ry, w, p);
            return;
        }
        int[] r = pageRange(list.size());
        int yy = ry;
        for (int i = r[0]; i < r[1]; i++) {
            Packets.PlayerEntry e = list.get(i);
            float rp = rowP(i - r[0], p);
            card(g, x, yy, w, rp);
            text(g, fit(e.name(), w - 80), x + 12, yy + 7, Theme.TEXT, rp);
            button(g, mx, my, x + w - 54, yy + 3, 50, 16, tr("social.unignore"), false, rp,
                    () -> ClientPlayNetworking.send(new Packets.IgnoreSet(e.id(), false)));
            yy += 26;
        }
        socPager(g, mx, my, x, w, ry, r[2], p);
    }

    private void renderInbox(GuiGraphicsExtractor g, int x, int ry, int w, float p) {
        List<String> list = ClientEconomyState.inbox;
        if (list.isEmpty()) {
            emptyNote(g, "social.empty_inbox", x, ry, w, p);
            return;
        }
        int[] r = pageRange(list.size());
        int yy = ry;
        for (int i = r[0]; i < r[1]; i++) {
            float rp = rowP(i - r[0], p);
            card(g, x, yy, w, rp);
            text(g, fit(list.get(i), w - 24), x + 12, yy + 7, Theme.TEXT, rp);
            yy += 26;
        }
        socPager(g, 0, 0, x, w, ry, r[2], p);
    }

    // ------------------------------------------------------------------ Spiele (Glücksrad, Lotto, Minispiel)

    private void renderGames(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        String[] labels = {tr("games.wheel"), tr("games.lotto"), tr("games.mini")};
        int chipW = (w - 2 * 4) / 3;
        for (int i = 0; i < labels.length; i++) {
            int idx = i;
            button(g, mx, my, x + i * (chipW + 4), y, chipW, 16, labels[i], gameSub == i, p, () -> { gameSub = idx; syncWidgets(); });
        }
        int ry = y + 24;
        long now = System.currentTimeMillis();
        switch (gameSub) {
            case 0 -> {
                Theme.card(g, x, ry, x + w, ry + 96, 8, Theme.alpha(Theme.card(), p), Theme.alpha(Theme.border(), 0.45f * p));
                int wx = x + w - 70, wy = ry + 10;
                Theme.circle(g, wx + 28, wy + 28, 28f, Theme.alpha(Theme.hover(), p));
                double angle = now / 400.0;
                for (int i = 0; i < 10; i++) {
                    double a = angle + i * Math.PI / 5.0;
                    int sx = wx + 28 + (int) (Math.cos(a) * 19), sy = wy + 28 + (int) (Math.sin(a) * 19);
                    int color = i == 5 ? 0xFFFFC400 : (i % 2 == 0 ? 0xFF9C7BFF : 0xFF4BC9E8);
                    Theme.circle(g, sx, sy, 4.2f, Theme.alpha(color, p));
                }
                Theme.circle(g, wx + 28, wy + 28, 5.5f, Theme.alpha(0xFFF5F6FA, p));
                int tw = w - 90;
                text(g, tr("wheel.title"), x + 12, ry + 10, Theme.TEXT, p);
                text(g, fit(tr("wheel.l1"), tw), x + 12, ry + 26, Theme.MUTED, p);
                text(g, fit(tr("wheel.l2"), tw), x + 12, ry + 38, Theme.MUTED, p);
                button(g, mx, my, x + 12, ry + 62, Math.min(130, tw), 22, tr("wheel.open"), true, p,
                        () -> { if (this.minecraft != null) this.minecraft.gui.setScreen(new WheelScreen(true)); });
                button(g, mx, my, x + 12 + Math.min(130, tw) + 6, ry + 62, 60, 22, tr("wheel.log"), false, p, () -> runCommand("wheel history"));
            }
            case 1 -> {
                Theme.card(g, x, ry, x + w, ry + 112, 8, Theme.alpha(Theme.card(), p), Theme.alpha(Theme.border(), 0.45f * p));
                Theme.pill(g, x + 8, ry + 10, x + 11, ry + 102, Theme.alpha(0xFF45C9E8, p));
                text(g, tr("lotto.title"), x + 20, ry + 10, Theme.TEXT, p);
                if (isAdmin()) button(g, mx, my, x + w - 84, ry + 6, 76, 16, tr("lotto.draw"), false, p, () -> runCommand("lotto draw"));
                text(g, fit(tr("lotto.l1"), w - 30), x + 20, ry + 24, Theme.MUTED, p);
                text(g, fit(tr("lotto.l2"), w - 30), x + 20, ry + 35, Theme.MUTED, p);
                int hw2 = (w - 20 - 8 - 6) / 2;
                int by = ry + 50;
                button(g, mx, my, x + 20, by, hw2, 18, tr("lotto.jackpot"), false, p, () -> runCommand("lotto info"));
                button(g, mx, my, x + 26 + hw2, by, hw2, 18, tr("lotto.random"), true, p, () -> runCommand("lotto buy"));
                int by2 = by + 24;
                if (lottoNumberBox != null) {
                    lottoNumberText = lottoNumberBox.getValue();
                    Theme.round(g, x + 20, by2, x + 62, by2 + 18, 7, Theme.alpha(Theme.hover(), p));
                    lottoNumberBox.setX(x + 26); lottoNumberBox.setY(by2 + 1); lottoNumberBox.setWidth(32);
                    lottoNumberBox.extractRenderState(g, mx, my, 0);
                    button(g, mx, my, x + 68, by2, w - 68 - 8, 18, tr("lotto.buy_number"), false, p, () -> {
                        try { int chosen = Integer.parseInt(lottoNumberBox.getValue().trim()); if (chosen >= 1 && chosen <= 49) runCommand("lotto buy " + chosen); }
                        catch (NumberFormatException ignored) { /* ungueltige Zahl */ }
                    });
                }
                text(g, fit(tr("lotto.hint"), w - 30), x + 20, ry + 98, Theme.MUTED, p);
            }
            default -> {
                Theme.card(g, x, ry, x + w, ry + 86, 8, Theme.alpha(Theme.card(), p), Theme.alpha(Theme.border(), 0.45f * p));
                Theme.pill(g, x + 8, ry + 10, x + 11, ry + 76, Theme.alpha(Theme.accent(), p));
                text(g, tr("mini.title"), x + 20, ry + 10, Theme.TEXT, p);
                text(g, fit(tr("mini.l1"), w - 30), x + 20, ry + 26, Theme.MUTED, p);
                text(g, fit(tr("mini.l2"), w - 30), x + 20, ry + 38, Theme.MUTED, p);
                button(g, mx, my, x + 20, ry + 56, Math.min(150, w - 40), 22, tr("mini.play"), true, p,
                        () -> { if (this.minecraft != null) this.minecraft.gui.setScreen(new MiniGameScreen()); });
            }
        }
    }

    // ------------------------------------------------------------------ Einstellungen

    private void renderSettings(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        long now = System.currentTimeMillis();
        int accent = Theme.accent();

        // Scoreboard
        int ch = 72;
        Theme.card(g, x, y, x + w, y + ch, 8, Theme.alpha(Theme.card(), p), Theme.alpha(Theme.border(), 0.45f * p));
        text(g, tr("set.scoreboard"), x + 12, y + 8, Theme.TEXT, p);
        int mx0 = x + 12, my0 = y + 22, mw = 78, mh = 44;
        Theme.round(g, mx0, my0, mx0 + mw, my0 + mh, 6, Theme.alpha(Theme.bg(), p));
        for (int c = 0; c < 4; c++) {
            int cxp = (c == 0 || c == 2) ? mx0 + 4 : mx0 + mw - 4 - 18;
            int cyp = (c <= 1) ? my0 + 4 : my0 + mh - 4 - 12;
            boolean sel = ClientSettings.scoreboardCorner == c;
            boolean hv = inside(mx, my, cxp, cyp, 18, 12);
            int col = sel ? accent : (hv ? Theme.mix(Theme.hover(), 0xFFFFFFFF, 0.15f) : Theme.hover());
            int cc = c;
            Theme.round(g, cxp, cyp, cxp + 18, cyp + 12, 4, Theme.alpha(col, p));
            buttons.add(new Btn(cxp, cyp, 18, 12, () -> { ClientSettings.scoreboardCorner = cc; ClientSettings.save(this.minecraft); }));
        }
        text(g, ClientSettings.cornerName(ClientSettings.scoreboardCorner), mx0 + mw + 8, y + 25, Theme.MUTED, p);
        boolean on = ClientSettings.scoreboard;
        button(g, mx, my, mx0 + mw + 8, y + 42, 74, 18, tr(on ? "set.on" : "set.off"), on, p,
                () -> { ClientSettings.scoreboard = !ClientSettings.scoreboard; ClientSettings.save(this.minecraft); });
        int prevX = x + w - EconomyHud.width() - 10;
        if (prevX > mx0 + mw + 8 + 80 + 6 && p > 0.3f) {
            EconomyHud.draw(g, this.minecraft, prevX, y + 4, now);
        }

        // Saison-Stil (Echtzeit-Weihnachten / Sommer / usw.)
        int sy0 = y + ch + 6;
        int sh0 = 42;
        Theme.card(g, x, sy0, x + w, sy0 + sh0, 8, Theme.alpha(Theme.card(), p), Theme.alpha(Theme.border(), 0.45f * p));
        text(g, tr("set.season"), x + 12, sy0 + 7, Theme.TEXT, p);
        textRight(g, Theme.seasonBadgeLabel(), x + w - 12, sy0 + 7, accent, p);
        int sBtnW = Math.min(148, Math.max(90, (w - 30) / 2));
        button(g, mx, my, x + 12, sy0 + 20, sBtnW, 16,
                ClientSettings.seasonModeName(ClientSettings.seasonMode), true, p, () -> {
                    ClientSettings.seasonMode = (ClientSettings.seasonMode + 1) % ClientSettings.SEASON_COUNT;
                    ClientSettings.save(this.minecraft);
                });
        button(g, mx, my, x + 18 + sBtnW, sy0 + 20, Math.min(156, w - 30 - sBtnW), 16,
                tr(ClientSettings.seasonalAccent ? "set.season_accent_on" : "set.season_accent_off"),
                ClientSettings.seasonalAccent, p, () -> {
                    ClientSettings.seasonalAccent = !ClientSettings.seasonalAccent;
                    ClientSettings.save(this.minecraft);
                });

        // Menuefarbe
        int cy2 = sy0 + sh0 + 6;
        Theme.card(g, x, cy2, x + w, cy2 + 52, 8, Theme.alpha(Theme.card(), p), Theme.alpha(Theme.border(), 0.45f * p));
        text(g, tr("set.color"), x + 12, cy2 + 7, Theme.TEXT, p);
        String colorStatus = ClientSettings.seasonalAccent && Theme.season() != Theme.Season.NEUTRAL
                ? Theme.seasonBadgeLabel() : ClientSettings.colorName(ClientSettings.menuColor);
        textRight(g, colorStatus, x + w - 12, cy2 + 7, accent, p);
        int sw = Math.max(16, Math.min(24, (w - 24 - 7 * 5) / 8));
        for (int i = 0; i < ClientSettings.COLORS.length; i++) {
            int sx = x + 12 + i * (sw + 5), sy2 = cy2 + 23;
            boolean sel = !ClientSettings.seasonalAccent && ClientSettings.menuColor == i;
            boolean hv = inside(mx, my, sx, sy2, sw, sw);
            if (sel || hv) Theme.round(g, sx - 2, sy2 - 2, sx + sw + 2, sy2 + sw + 2, sw / 2 + 2, Theme.alpha(0xFFFFFFFF, (sel ? 0.9f : 0.4f) * p));
            Theme.round(g, sx, sy2, sx + sw, sy2 + sw, sw / 2, Theme.alpha(ClientSettings.COLORS[i], p));
            int ci = i;
            buttons.add(new Btn(sx, sy2, sw, sw, () -> {
                ClientSettings.menuColor = ci;
                ClientSettings.seasonalAccent = false;
                ClientSettings.save(this.minecraft);
            }));
        }

        // Hinweise (kurz)
        int cy3 = cy2 + 58;
        if (cy3 + 36 > H - 6) return;
        Theme.card(g, x, cy3, x + w, cy3 + 36, 8, Theme.alpha(Theme.card(), p), Theme.alpha(Theme.border(), 0.45f * p));
        text(g, tr("set.keys"), x + 12, cy3 + 7, Theme.MUTED, p);
        text(g, fit(tr("set.keys2"), w - 24), x + 12, cy3 + 21, Theme.MUTED, p);
    }

    // ------------------------------------------------------------------ Admin

    private boolean isAdminId(java.util.UUID id) {
        for (Packets.PlayerEntry e : ClientEconomyState.admins) {
            if (e.id().equals(id)) return true;
        }
        return false;
    }

    private void renderAdmin(GuiGraphicsExtractor g, int mx, int my, float delta, int x, int y, int w, float p) {
        if (composeKind == 2) {
            renderCompose(g, mx, my, delta, x, y, w, p);
            return;
        }
        boolean owner = ClientEconomyState.rank >= 2;
        g.text(this.font, tr(owner ? "rank.owner" : "rank.admin"), x, y + 4,
                Theme.alpha(owner ? GOLD : Theme.accent(), p), true);

        // Aktionsleiste (vier gleich breite Knoepfe, nichts ueberlappt)
        int top0 = y + 18;
        int bw = (w - 3 * 4) / 4;
        button(g, mx, my, x, top0, bw, 16, tr("admin.announce"), true, p, () -> startCompose(2, null));
        button(g, mx, my, x + (bw + 4), top0, bw, 16, tr("admin.backup"), false, p, () -> runCommand("bsbsecurity backup"));
        button(g, mx, my, x + 2 * (bw + 4), top0, bw, 16, tr("admin.maint_on"), false, p, () -> runCommand("bsbsecurity maintenance on"));
        button(g, mx, my, x + 3 * (bw + 4), top0, bw, 16, tr("admin.maint_off"), false, p, () -> runCommand("bsbsecurity maintenance off"));
        int ry = top0 + 22;
        if (ClientEconomyState.spectating) {
            button(g, mx, my, x, ry, w, 18, tr("admin.spectate_end"), true, p, () -> ClientPlayNetworking.send(Packets.SpectateExit.INSTANCE));
            ry += 24;
        }

        List<Packets.PlayerEntry> list = new ArrayList<>();
        if (this.minecraft.player != null) {
            list.add(new Packets.PlayerEntry(this.minecraft.player.getUUID(),
                    this.minecraft.player.getName().getString()));
        }
        list.addAll(otherPlayers());

        int rows = Math.max(2, socRows - (ClientEconomyState.spectating ? 1 : 0) - 1);
        int pages = Math.max(1, (list.size() + rows - 1) / rows);
        if (socPage >= pages) socPage = pages - 1;
        int from = socPage * rows, to = Math.min(list.size(), from + rows);
        int yy = ry;
        boolean narrow = w < 300;
        int btnTotal = narrow ? (28 + 3 + 28 + 3 + 26 + (owner ? 3 + 40 : 0)) : (40 + 4 + 32 + 4 + 32 + 4 + 32 + (owner ? 4 + 54 : 0));
        for (int i = from; i < to; i++) {
            Packets.PlayerEntry e = list.get(i);
            float rp = rowP(i - from, p);
            boolean isOwner = BSBEconomy.OWNER_UUID.equals(e.id());
            boolean isAdm = isOwner || isAdminId(e.id());
            boolean self = this.minecraft.player != null && e.id().equals(this.minecraft.player.getUUID());
            card(g, x, yy, w, rp);
            String label = e.name() + (isOwner ? " (" + tr("rank.owner") + ")" : isAdm ? " (" + tr("rank.admin") + ")" : "");
            text(g, fit(label, Math.max(24, w - btnTotal - 20)), x + 8, yy + 7, isOwner ? GOLD : (isAdm ? Theme.accent() : Theme.TEXT), rp);
            int bx = x + w - btnTotal - 6;
            if (narrow) {
                button(g, mx, my, bx, yy + 3, 28, 16, "+1k", true, rp, () -> ClientPlayNetworking.send(new Packets.AdminMoney(e.id(), 1_000L)));
                button(g, mx, my, bx + 31, yy + 3, 28, 16, "-1k", false, rp, () -> ClientPlayNetworking.send(new Packets.AdminMoney(e.id(), -1_000L)));
                buttonEx(g, mx, my, bx + 62, yy + 3, 26, 16, "TP", false, !self, rp, () -> {
                    ClientPlayNetworking.send(new Packets.AdminTeleport(e.id()));
                    this.onClose();
                });
                if (owner) buttonEx(g, mx, my, bx + 91, yy + 3, 40, 16, tr(isAdm ? "admin.role_remove" : "admin.role_add"),
                        false, !isOwner, rp, () -> ClientPlayNetworking.send(new Packets.AdminRole(e.id(), !isAdm)));
            } else {
                button(g, mx, my, bx, yy + 3, 40, 16, "+10k", true, rp,
                        () -> ClientPlayNetworking.send(new Packets.AdminMoney(e.id(), 10_000L)));
                button(g, mx, my, bx + 44, yy + 3, 32, 16, "+1k", true, rp,
                        () -> ClientPlayNetworking.send(new Packets.AdminMoney(e.id(), 1_000L)));
                button(g, mx, my, bx + 80, yy + 3, 32, 16, "-1k", false, rp,
                        () -> ClientPlayNetworking.send(new Packets.AdminMoney(e.id(), -1_000L)));
                buttonEx(g, mx, my, bx + 116, yy + 3, 32, 16, "TP", false, !self, rp, () -> {
                    ClientPlayNetworking.send(new Packets.AdminTeleport(e.id()));
                    this.onClose();
                });
                if (owner) {
                    buttonEx(g, mx, my, bx + 152, yy + 3, 54, 16, tr(isAdm ? "admin.role_remove" : "admin.role_add"),
                            false, !isOwner, rp, () -> ClientPlayNetworking.send(new Packets.AdminRole(e.id(), !isAdm)));
                }
            }
            yy += 26;
        }
        if (pages > 1) {
            renderPager(g, mx, my, x, w, ry + rows * 26 + 2, socPage, pages, p,
                    () -> { if (socPage > 0) socPage--; }, () -> { if (socPage < pages - 1) socPage++; });
        }
    }

    // ------------------------------------------------------------------ Eingaben

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 || event.button() == 1) { // je nach Version ist die linke Taste 0 oder 1
            // Inventar-Raster im Anbieten-Bereich des Shops
            if (current == Tab.SHOP && shopMode == ShopMode.OFFER && this.minecraft != null && this.minecraft.player != null) {
                for (int slot = 0; slot < 36; slot++) {
                    int row = slot / 9, col = slot % 9;
                    int invSlot = row == 3 ? col : 9 + row * 9 + col;
                    int sx = offerGridX + col * 21, sy = offerGridY + row * 18;
                    if (inside(event.x(), event.y(), sx, sy, 19, 17)) {
                        var stack = this.minecraft.player.getInventory().getItem(invSlot);
                        if (!stack.isEmpty() && stack.getComponentsPatch().isEmpty()) {
                            selectedMarketItem = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                            marketAmountText = Integer.toString(stack.getCount());
                            if (marketAmountBox != null) marketAmountBox.setValue(marketAmountText);
                        }
                        return true;
                    }
                }
            }
            for (Btn b : buttons) {
                if (inside(event.x(), event.y(), b.x(), b.y(), b.w(), b.h())) {
                    b.action().run();
                    return true;
                }
            }
            if (current == Tab.LIVEMAP && liveMap.mouseClicked(this.minecraft, event.x(), event.y(), lastContentX, lastContentY, lastContentW)) {
                return true;
            }
            List<Tab> tabs = visibleTabs();
            for (int i = 0; i < tabs.size(); i++) {
                if (inside(event.x(), event.y(), tabX(), tabY(i), tabW(), tabH())) {
                    selectTab(tabs.get(i));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (current == Tab.LIVEMAP && liveMap.mouseReleased()) {
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (current == Tab.LIVEMAP && liveMap.mouseDragged(dragX, dragY)) {
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (current == Tab.LIVEMAP && liveMap.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void removed() {
        liveMap.dispose(this.minecraft);
        super.removed();
    }
}
