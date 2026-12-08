package com.bsbeconomy.client;

import com.bsbeconomy.BSBEconomy;
import com.bsbeconomy.Money;
import com.bsbeconomy.Packets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;

/** Hauptmenue: Account, Economy (Pay), Shop (Kaufen/Verkaufen), Belohnungen, Einstellungen, Admin. */
public class EconomyScreen extends Screen {

    private enum Tab {
        ACCOUNT("account", false),
        ECONOMY("economy", false),
        SHOP("shop", false),
        MARKET("market", false),
        STOCK("stock", false),
        REWARDS("rewards", false),
        SOCIAL("social", false),
        SETTINGS("settings", false),
        ADMIN("admin", true),
        GAMES("games", false);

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

    private record Btn(int x, int y, int w, int h, Runnable action) {}

    private static final String[] ACHIEVEMENT_IDS = {
            "first_sale", "trader", "rich", "generous", "streak3", "streak7", "level5", "level10"
    };
    private static final List<String> CATEGORIES = List.of("all", "blocks", "ores", "food", "farm", "mobs");

    private int W = 470, H = 286;
    private static final int SIDEBAR_W = 132, TAB_H = 20, TAB_GAP = 2;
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

    // Soziales / Admin
    private static final int SOC_ROWS = 4;
    private static final int GOLD = 0xFFFFC857;
    private Sub sub = Sub.FRIENDS;
    private int socPage = 0;
    private int composeKind = 0; // 0 = aus, 1 = Direktnachricht, 2 = Ankuendigung
    private Packets.PlayerEntry dmTarget;
    private EditBox msgBox;
    private String msgText = "";
    private EditBox marketPriceBox;
    private String marketPriceText = "100";
    private EditBox marketAmountBox;
    private String marketAmountText = "1";
    private String selectedMarketItem = "";
    private int marketPage = 0;
    private EditBox lottoNumberBox;
    private String lottoNumberText = "7";

    private long openedAt;
    private int left, top;
    private boolean draggingHud;
    private int hudDragOffsetX, hudDragOffsetY;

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
        W = Math.max(560, this.width - 24);
        H = Math.max(360, this.height - 24);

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
        marketPriceBox = new EditBox(this.font, 0, 0, 100, 16, Component.empty());
        marketPriceBox.setBordered(false);
        marketPriceBox.setMaxLength(12);
        marketPriceBox.setValue(marketPriceText);
        if (current == Tab.MARKET) this.addWidget(marketPriceBox);
        marketAmountBox = new EditBox(this.font, 0, 0, 48, 16, Component.empty());
        marketAmountBox.setBordered(false); marketAmountBox.setMaxLength(2); marketAmountBox.setValue(marketAmountText);
        if (current == Tab.MARKET) this.addWidget(marketAmountBox);
        lottoNumberBox = new EditBox(this.font, 0, 0, 38, 16, Component.empty());
        lottoNumberBox.setBordered(false);
        lottoNumberBox.setMaxLength(2);
        lottoNumberBox.setValue(lottoNumberText);
        if (current == Tab.GAMES) this.addWidget(lottoNumberBox);

        requestSync();
        ClientPlayNetworking.send(new Packets.MarketRequest());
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

    private int tabX() { return left + 8; }
    private int tabW() { return SIDEBAR_W - 16; }
    private int tabY(int i) { return top + 44 + i * (TAB_H + TAB_GAP); }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ------------------------------------------------------------------ Zustandswechsel

    public void selectTabIndex(int index) {
        Tab[] tabs=Tab.values();
        if(index>=0 && index<tabs.length && !(tabs[index].adminOnly && !isAdmin())) selectTab(tabs[index]);
    }

    private void selectTab(Tab t) {
        leaveAmountInput();
        leaveCompose();
        if (marketPriceBox != null) this.removeWidget(marketPriceBox);
        if (marketAmountBox != null) this.removeWidget(marketAmountBox);
        if (lottoNumberBox != null) this.removeWidget(lottoNumberBox);
        socPage = 0;
        current = t;
        if (current == Tab.MARKET && marketPriceBox != null) this.addWidget(marketPriceBox);
        if (current == Tab.MARKET && marketAmountBox != null) this.addWidget(marketAmountBox);
        if (current == Tab.GAMES && lottoNumberBox != null) this.addWidget(lottoNumberBox);
        mode = Mode.LIST;
        page = 0;
        shopPage = 0;
        requestSync();
        if (current == Tab.MARKET) ClientPlayNetworking.send(new Packets.MarketRequest());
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
            case MARKET -> renderMarket(g, mouseX, mouseY, cx, cy + 26, cw, p);
            case STOCK -> renderStock(g, mouseX, mouseY, cx, cy + 26, cw, p);
            case REWARDS -> renderRewards(g, mouseX, mouseY, cx, cy + 26, cw, p);
            case SOCIAL -> renderSocial(g, mouseX, mouseY, delta, cx, cy + 26, cw, p);
            case SETTINGS -> renderSettings(g, cx, cy + 26, cw, p);
            case ADMIN -> renderAdmin(g, mouseX, mouseY, delta, cx, cy + 26, cw, p);
            case GAMES -> renderGames(g, mouseX, mouseY, cx, cy + 26, cw, p);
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
        if (ClientEconomyState.rank > 0) {
            boolean owner = ClientEconomyState.rank >= 2;
            g.text(this.font, tr(owner ? "rank.owner" : "rank.admin"),
                    x + w - 12 - this.font.width(tr(owner ? "rank.owner" : "rank.admin")), y + 10,
                    Theme.alpha(owner ? GOLD : Theme.ORANGE, p), true);
        }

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

    private void renderSettings(GuiGraphicsExtractor g, int x, int y, int w, float p) {
        Theme.round(g,x,y,x+w,y+62,Theme.alpha(Theme.CARD,p));
        text(g,"HUD-Position",x+12,y+10,Theme.TEXT,p);
        text(g,"Ziehe die Kontenanzeige an eine beliebige Ecke oder Position.",x+12,y+28,Theme.MUTED,p);
        text(g,"Position bleibt lokal gespeichert. Das M-Menü passt sich dem Vollbild an.",x+12,y+44,Theme.MUTED,p);
        Theme.round(g,x,y+72,x+w,y+114,Theme.alpha(Theme.CARD,p));
        text(g,"Bedienung",x+12,y+81,Theme.TEXT,p);
        text(g,"Mausklicks und Touch-Taps verwenden dieselben Menuelemente.",x+12,y+99,Theme.MUTED,p);
    }

    // ------------------------------------------------------------------ Marktplatz und Kursmarkt

    private void runCommand(String command) {
        if (this.minecraft != null && this.minecraft.player != null) this.minecraft.player.connection.sendCommand(command);
    }

    private void renderMarket(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        if (this.minecraft == null || this.minecraft.player == null) return;
        var inventory = this.minecraft.player.getInventory();
        Theme.round(g,x,y,x+w,y+244,Theme.alpha(Theme.CARD,p));
        text(g,"Dein Inventar – Item auswählen",x+10,y+5,Theme.TEXT,p);
        int gridX=x+10, gridY=y+22;
        for (int slot=0; slot<36; slot++) {
            int col=slot%9, row=slot/9, sx=gridX+col*21, sy=gridY+row*20;
            var stack=inventory.getItem(slot);
            boolean chosen=!stack.isEmpty() && !selectedMarketItem.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(selectedMarketItem);
            Theme.round(g,sx,sy,sx+19,sy+18,Theme.alpha(chosen?Theme.HOVER:Theme.BG,p));
            if (!stack.isEmpty()) {
                g.item(stack,sx+1,sy+1);
                if (stack.getCount()>1) text(g,Integer.toString(stack.getCount()),sx+11,sy+10,Theme.TEXT,p);
            }
        }
        var selected = selectedMarketItem.isEmpty() ? net.minecraft.world.item.ItemStack.EMPTY : ItemIcons.stack(selectedMarketItem);
        text(g, selected.isEmpty()?"Kein Item ausgewählt":"Ausgewählt: "+fit(selected.getHoverName().getString(),100),x+10,y+105,Theme.TEXT,p);
        text(g,"Menge",x+10,y+123,Theme.MUTED,p);
        text(g,"Preis in Coins",x+78,y+123,Theme.MUTED,p);
        if (marketAmountBox != null && marketPriceBox != null) {
            marketAmountText=marketAmountBox.getValue(); marketPriceText=marketPriceBox.getValue();
            Theme.round(g,x+8,y+137,x+68,y+157,Theme.alpha(Theme.HOVER,p));
            marketAmountBox.setX(x+14); marketAmountBox.setY(y+139); marketAmountBox.setWidth(48); marketAmountBox.extractRenderState(g,mx,my,0);
            Theme.round(g,x+76,y+137,x+194,y+157,Theme.alpha(Theme.HOVER,p));
            marketPriceBox.setX(x+82); marketPriceBox.setY(y+139); marketPriceBox.setWidth(106); marketPriceBox.extractRenderState(g,mx,my,0);
            button(g,mx,my,x+202,y+136,w-212,22,"EINSTELLEN",!selectedMarketItem.isEmpty(),p,()->{
                try {
                    int amount=Integer.parseInt(marketAmountBox.getValue().trim());
                    long price=Long.parseLong(marketPriceBox.getValue().trim());
                    if(amount>0 && amount<=64 && price>0) ClientPlayNetworking.send(new Packets.MarketCreate(selectedMarketItem,amount,price));
                } catch(NumberFormatException ignored) { }
            });
        }
        text(g,"Aktuelle Angebote",x+10,y+163,Theme.TEXT,p);
        button(g,mx,my,x+174,y+160,86,16,"AKTUALISIEREN",true,p,()->ClientPlayNetworking.send(new Packets.MarketRequest()));
        List<Packets.MarketEntry> listings=ClientEconomyState.market;
        int pages=Math.max(1,(listings.size()+2)/3); marketPage=Math.min(marketPage,pages-1);
        int from=marketPage*3, to=Math.min(listings.size(),from+3);
        int rowY=y+178;
        for(int i=from;i<to;i++) {
            Packets.MarketEntry e=listings.get(i); int yy=rowY+(i-from)*21;
            Theme.round(g,x+7,yy,x+w-7,yy+20,Theme.alpha(Theme.BG,p));
            ItemIcons.draw(g,e.item(),x+10,yy+3);
            text(g,fit(ItemIcons.name(e.item()),78),x+30,yy+7,Theme.TEXT,p);
            text(g,"x"+e.amount(),x+112,yy+7,Theme.MUTED,p);
            text(g,Money.format(e.price()),x+145,yy+7,Theme.GREEN,p);
            var sellerInfo = this.minecraft.getConnection() == null ? null : this.minecraft.getConnection().getPlayerInfo(e.seller());
            if (sellerInfo != null) PlayerFaceExtractor.extractRenderState(g, sellerInfo.getSkin(), x+199, yy+2, 16);
            else { g.item(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PLAYER_HEAD), x+199, yy+2); }
            text(g,fit(e.sellerName(),55),x+218,yy+7,Theme.MUTED,p);
            if (e.seller().equals(this.minecraft.player.getUUID()))
                button(g,mx,my,x+w-55,yy+2,46,16,"ENTF.",false,p,()->ClientPlayNetworking.send(new Packets.MarketCancel(e.id())));
            else
                button(g,mx,my,x+w-55,yy+2,46,16,"KAUFEN",true,p,()->ClientPlayNetworking.send(new Packets.MarketBuy(e.id())));
        }
        if(listings.isEmpty()) text(g,"Noch keine Angebote vorhanden.",x+12,y+190,Theme.MUTED,p);
        else if(pages>1) {
            button(g,mx,my,x+w-74,y+162,28,15,"<",marketPage>0,p,()->marketPage--);
            text(g,(marketPage+1)+"/"+pages,x+w-43,y+166,Theme.MUTED,p);
            button(g,mx,my,x+w-22,y+162,18,15,">",marketPage<pages-1,p,()->marketPage++);
        }
    }

    private void renderStock(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        Theme.round(g,x,y,x+w,y+42,Theme.alpha(Theme.CARD,p));
        text(g,"Virtueller Kursmarkt",x+12,y+8,Theme.TEXT,p);
        text(g,"Spielinterne Kurse ändern sich täglich.",x+12,y+24,Theme.MUTED,p);
        button(g,mx,my,x+8,y+50,w-16,21,"Kurse aktualisieren",true,p,()->runCommand("stock list"));
        String[] symbols={"GOLD","IRON","DIAMOND"};
        int yy=y+78;
        for(String symbol:symbols){
            Theme.round(g,x,yy,x+w,yy+32,Theme.alpha(Theme.CARD,p));
            text(g,symbol,x+12,yy+11,Theme.TEXT,p);
            button(g,mx,my,x+w-94,yy+5,40,21,"+1",true,p,()->runCommand("stock buy "+symbol+" 1"));
            button(g,mx,my,x+w-48,yy+5,40,21,"−1",false,p,()->runCommand("stock sell "+symbol+" 1"));
            yy+=38;
        }
    }


    // ------------------------------------------------------------------ Glücksrad und Lotto

    private long wheelAnimationStarted;
    private void renderGames(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, float p) {
        int cardH = 132;
        Theme.round(g, x, y, x + w, y + cardH, Theme.alpha(Theme.CARD, p));
        Theme.round(g, x + 10, y + 10, x + 14, y + cardH - 10, Theme.alpha(0xFF8B6CFF, p));
        int size = Math.min(108, Math.max(76, cardH - 20));
        int wheelX = x + w - size - 18, wheelY = y + 10;
        double elapsed = wheelAnimationStarted == 0 ? 0 : (System.currentTimeMillis() - wheelAnimationStarted) / 1000.0;
        double speed = elapsed < 0.15 ? 1.0 : elapsed < 4.2 ? 1.0 + Math.min(1.0, (4.2-elapsed)/4.2) * 1.8 : 0.0;
        double angle = System.currentTimeMillis() / (speed == 0 ? 1200.0 : 95.0 / speed);
        Theme.round(g, wheelX, wheelY, wheelX + size, wheelY + size, Theme.alpha(0xFF171C2B, p));
        int[] colors = {0xFF9C7BFF,0xFF4BC9E8,0xFFFFC857,0xFF56D6A5,0xFFEF7197,0xFF658BFF,0xFFB78AFF,0xFFFFA64D};
        for (int i = 0; i < 8; i++) {
            double a = angle + i * Math.PI / 4.0;
            int sx = wheelX + size/2 + (int)(Math.cos(a) * (size*0.34));
            int sy = wheelY + size/2 + (int)(Math.sin(a) * (size*0.34));
            Theme.round(g, sx - 7, sy - 7, sx + 7, sy + 7, Theme.alpha(colors[i], p));
        }
        Theme.round(g, wheelX + size/2 - 10, wheelY + size/2 - 10, wheelX + size/2 + 10, wheelY + size/2 + 10, Theme.alpha(0xFFF5F6FA, p));
        text(g, "GLÜCKSRAD", x + 24, y + 15, Theme.TEXT, p);
        text(g, "Täglicher Gratis-Dreh · Gewinne bis zu 750 Coins", x + 24, y + 37, Theme.MUTED, p);
        text(g, "MEGA-JACKPOT: 1.000.000 Coins · Chance: 1 zu 100.000", x + 24, y + 55, 0xFFFFC857, p);
        text(g, "Der Gewinn wird sicher serverseitig ausgelost.", x + 24, y + 73, Theme.MUTED, p);
        button(g, mx, my, x + 24, y + 96, 142, 25, "GLÜCKSRAD DREHEN", true, p, () -> { wheelAnimationStarted = System.currentTimeMillis(); runCommand("wheel spin"); });
        button(g, mx, my, x + 174, y + 96, 100, 25, "DREH-LOG", false, p, () -> runCommand("wheel history"));

        int ly = y + 142;
        Theme.round(g, x, ly, x + w, ly + 112, Theme.alpha(Theme.CARD, p));
        Theme.round(g, x + 10, ly + 10, x + 14, ly + 102, Theme.alpha(0xFF45C9E8, p));
        text(g, "BSB LOTTO", x + 24, ly + 12, Theme.TEXT, p);
        if (isAdmin()) button(g, mx, my, x + w - 92, ly + 8, 80, 18, "ZIEHUNG", false, p, () -> runCommand("lotto draw"));
        text(g, "Jackpot wächst mit jedem Ticket · Ziehung wöchentlich", x + 24, ly + 30, Theme.MUTED, p);
        text(g, "Ticket: 100 Coins · Zahlenbereich: 1–49", x + 24, ly + 46, Theme.MUTED, p);
        button(g, mx, my, x + 24, ly + 70, 92, 22, "JACKPOT", false, p, () -> runCommand("lotto info"));
        button(g, mx, my, x + 122, ly + 70, 92, 22, "ZUFALLSZAHL", true, p, () -> runCommand("lotto buy"));
        if (lottoNumberBox != null) {
            lottoNumberText = lottoNumberBox.getValue();
            Theme.round(g, x + 220, ly + 71, x + 260, ly + 92, Theme.alpha(Theme.HOVER, p));
            lottoNumberBox.setX(x + 225); lottoNumberBox.setY(ly + 73); lottoNumberBox.setWidth(30);
            lottoNumberBox.extractRenderState(g, mx, my, 0);
            button(g, mx, my, x + 264, ly + 70, 62, 22, "KAUFEN", false, p, () -> {
                try { int chosen = Integer.parseInt(lottoNumberBox.getValue().trim()); if (chosen >= 1 && chosen <= 49) runCommand("lotto buy " + chosen); }
                catch (NumberFormatException ignored) { }
            });
        }
        text(g, "Eigene Zahl: /lotto buy <1-49> · Verlauf: /lotto history", x + 24, ly + 96, Theme.MUTED, p);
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
        Theme.round(g, x, iy, x + w, iy + 22, Theme.alpha(Theme.CARD, p));
        msgBox.setX(x + 8);
        msgBox.setY(iy + 3);
        msgBox.setWidth(w - 16);
        msgBox.extractRenderState(g, mx, my, delta);
        if (msgBox.getValue().isEmpty()) {
            text(g, tr(composeKind == 1 ? "social.msg_hint" : "admin.announce_hint"), x + 8, iy + 7, Theme.MUTED, p);
        }

        int by = iy + 34;
        buttonEx(g, mx, my, x, by, 90, 18, tr("social.send"), true, !msgBox.getValue().trim().isEmpty(), p,
                this::sendCompose);
        button(g, mx, my, x + 98, by, 90, 18, tr("economy.cancel"), false, p, this::leaveCompose);
    }

    private int[] pageRange(int size) {
        int pages = Math.max(1, (size + SOC_ROWS - 1) / SOC_ROWS);
        if (socPage >= pages) socPage = pages - 1;
        if (socPage < 0) socPage = 0;
        return new int[] { socPage * SOC_ROWS, Math.min(size, (socPage + 1) * SOC_ROWS), pages };
    }

    private void socPager(GuiGraphicsExtractor g, int mx, int my, int x, int w, int ry, int pages, float p) {
        if (pages > 1) {
            renderPager(g, mx, my, x, w, ry + SOC_ROWS * 26 + 2, socPage, pages, p,
                    () -> { if (socPage > 0) socPage--; }, () -> { if (socPage < pages - 1) socPage++; });
        }
    }

    private void card(GuiGraphicsExtractor g, int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 22, Theme.alpha(Theme.CARD, p));
    }

    private void emptyNote(GuiGraphicsExtractor g, String key, int x, int y, int w, float p) {
        Theme.round(g, x, y, x + w, y + 30, Theme.alpha(Theme.CARD, p));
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
            card(g, x, yy, w, p);
            g.fill(x + 8, yy + 9, x + 13, yy + 14, Theme.alpha(f.online() ? Theme.GREEN : Theme.MUTED, p));
            text(g, fit(f.name(), w - 114), x + 18, yy + 7, f.online() ? Theme.TEXT : Theme.MUTED, p);
            button(g, mx, my, x + w - 22, yy + 3, 16, 16, "X", false, p,
                    () -> ClientPlayNetworking.send(new Packets.FriendRemove(f.id())));
            buttonEx(g, mx, my, x + w - 56, yy + 3, 30, 16, tr("social.tpa"), true, f.online(), p,
                    () -> ClientPlayNetworking.send(new Packets.TpaRequest(f.id())));
            buttonEx(g, mx, my, x + w - 90, yy + 3, 30, 16, tr("social.msg"), false, f.online(), p,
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
            boolean friend = isFriend(e.id());
            card(g, x, yy, w, p);
            g.fill(x + 8, yy + 9, x + 13, yy + 14, Theme.alpha(Theme.GREEN, p));
            text(g, fit(e.name(), w - 156), x + 18, yy + 7, Theme.TEXT, p);
            button(g, mx, my, x + w - 48, yy + 3, 44, 16, tr("social.ignore"), false, p,
                    () -> ClientPlayNetworking.send(new Packets.IgnoreSet(e.id(), true)));
            buttonEx(g, mx, my, x + w - 100, yy + 3, 48, 16,
                    tr(friend ? "social.is_friend" : "social.add_friend"), true, !friend, p,
                    () -> ClientPlayNetworking.send(new Packets.FriendAdd(e.id())));
            button(g, mx, my, x + w - 132, yy + 3, 28, 16, tr("social.tpa"), false, p,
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
            card(g, x, yy, w, p);
            text(g, fit(e.name(), w - 70), x + 12, yy + 7, Theme.TEXT, p);
            button(g, mx, my, x + w - 48, yy + 3, 44, 16, tr("social.unignore"), false, p,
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
            card(g, x, yy, w, p);
            text(g, fit(list.get(i), w - 24), x + 12, yy + 7, Theme.TEXT, p);
            yy += 26;
        }
        socPager(g, 0, 0, x, w, ry, r[2], p);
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
                Theme.alpha(owner ? GOLD : Theme.ORANGE, p), true);
        button(g, mx, my, x + w - 86, y, 82, 16, tr("admin.announce"), true, p, () -> startCompose(2, null));
        button(g, mx, my, x + w - 158, y, 68, 16, "Backup", false, p, () -> runCommand("bsbsecurity backup"));
        button(g, mx, my, x + w - 230, y, 68, 16, "Wartung +", false, p, () -> runCommand("bsbsecurity maintenance on"));
        button(g, mx, my, x + w - 302, y, 68, 16, "Wartung −", false, p, () -> runCommand("bsbsecurity maintenance off"));

        List<Packets.PlayerEntry> list = new ArrayList<>();
        if (this.minecraft.player != null) {
            list.add(new Packets.PlayerEntry(this.minecraft.player.getUUID(),
                    this.minecraft.player.getName().getString()));
        }
        list.addAll(otherPlayers());

        int[] r = pageRange(list.size());
        int ry = y + 24;
        int yy = ry;
        for (int i = r[0]; i < r[1]; i++) {
            Packets.PlayerEntry e = list.get(i);
            boolean isOwner = BSBEconomy.OWNER_UUID.equals(e.id());
            boolean isAdm = isOwner || isAdminId(e.id());
            card(g, x, yy, w, p);
            String label = e.name() + (isOwner ? " (" + tr("rank.owner") + ")" : isAdm ? " (" + tr("rank.admin") + ")" : "");
            text(g, fit(label, w - 176), x + 10, yy + 7, isOwner ? GOLD : (isAdm ? Theme.ORANGE : Theme.TEXT), p);
            button(g, mx, my, x + w - 160, yy + 3, 34, 16, "+10k", true, p,
                    () -> ClientPlayNetworking.send(new Packets.AdminMoney(e.id(), 10_000L)));
            button(g, mx, my, x + w - 122, yy + 3, 30, 16, "+1k", true, p,
                    () -> ClientPlayNetworking.send(new Packets.AdminMoney(e.id(), 1_000L)));
            button(g, mx, my, x + w - 90, yy + 3, 30, 16, "-1k", false, p,
                    () -> ClientPlayNetworking.send(new Packets.AdminMoney(e.id(), -1_000L)));
            if (owner && !isOwner) {
                button(g, mx, my, x + w - 56, yy + 3, 52, 16, tr(isAdm ? "admin.role_remove" : "admin.role_add"),
                        false, p, () -> ClientPlayNetworking.send(new Packets.AdminRole(e.id(), !isAdm)));
            }
            if (owner && !isOwner) {
                button(g, mx, my, x + w - 220, yy + 3, 54, 16, "TP + S", false, p,
                        () -> runCommand("bsbadmin tp " + e.name()));
            }
            yy += 26;
        }
        socPager(g, mx, my, x, w, ry, r[2], p);
    }

    // ------------------------------------------------------------------ Eingaben

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 1) { // SDL3 / Minecraft 26.3: linke Maustaste = 1
            if (this.minecraft != null && EconomyHud.contains(this.minecraft, event.x(), event.y())) {
                draggingHud = true;
                hudDragOffsetX = (int)event.x() - EconomyHud.x(this.minecraft);
                hudDragOffsetY = (int)event.y() - EconomyHud.y(this.minecraft);
                return true;
            }
            if (current == Tab.MARKET && this.minecraft != null && this.minecraft.player != null) {
                int gx=left+SIDEBAR_W+14+10, gy=top+14+26+22;
                for(int slot=0;slot<36;slot++) {
                    int sx=gx+(slot%9)*21, sy=gy+(slot/9)*20;
                    if(inside(event.x(),event.y(),sx,sy,19,18)) {
                        var stack=this.minecraft.player.getInventory().getItem(slot);
                        if(!stack.isEmpty() && stack.getComponentsPatch().isEmpty()) {
                            selectedMarketItem=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                            marketAmountText=Integer.toString(stack.getCount());
                            if(marketAmountBox!=null) marketAmountBox.setValue(marketAmountText);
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

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (draggingHud && this.minecraft != null) {
            EconomyHud.setPosition(this.minecraft, (int)event.x() - hudDragOffsetX, (int)event.y() - hudDragOffsetY);
            return true;
        }
        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingHud) { draggingHud = false; if (this.minecraft != null) EconomyHud.savePosition(this.minecraft); return true; }
        return super.mouseReleased(event);
    }

}
