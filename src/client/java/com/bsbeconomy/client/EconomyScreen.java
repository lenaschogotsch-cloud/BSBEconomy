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
        SOCIAL("social", false),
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

    // Soziales / Admin
    private static final int SOC_ROWS = 4;
    private static final int GOLD = 0xFFFFC857;
    private Sub sub = Sub.FRIENDS;
    private int socPage = 0;
    private int composeKind = 0; // 0 = aus, 1 = Direktnachricht, 2 = Ankuendigung
    private Packets.PlayerEntry dmTarget;
    private EditBox msgBox;
    private String msgText = "";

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
