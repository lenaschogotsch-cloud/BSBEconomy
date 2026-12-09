package com.bsbeconomy;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Kaufen und Verkaufen. Der Server prueft Preise, Mengen und Inventar selbst. */
public final class ShopManager {
    private ShopManager() {}

    private static final int MAX_BUY = 64;
    private static final int MAIN_SLOTS = 36;

    private static final java.util.Map<java.util.UUID, Long> SHOP_SENT = new java.util.HashMap<>();

    /** Beim Beitritt vergessen, damit der Spieler die Liste sicher neu bekommt. */
    public static void forget(java.util.UUID id) { SHOP_SENT.remove(id); }

    public static void sendShop(ServerPlayer player) {
        // Die Liste ist gross (alle Items): hoechstens alle 60 Sekunden neu senden.
        long now = System.currentTimeMillis();
        Long last = SHOP_SENT.get(player.getUUID());
        if (last != null && now - last < 60_000L) return;
        SHOP_SENT.put(player.getUUID(), now);
        List<Packets.ShopEntry> list = new ArrayList<>();
        for (ShopConfig.ShopItem s : ShopConfig.all()) {
            list.add(new Packets.ShopEntry(s.id(), s.buy(), s.sell(), s.category()));
        }
        EconomyManager.send(player, new Packets.ShopSync(list));
    }

    private static Item itemOf(String id) {
        return BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
    }

    /** Nur "normale" Stacks ohne Namen, Verzauberungen o. a. werden verkauft. */
    private static boolean plain(ItemStack stack, Item item) {
        return !stack.isEmpty() && stack.is(item) && stack.getComponentsPatch().isEmpty();
    }

    private static int count(Inventory inv, Item item) {
        int total = 0;
        int size = Math.min(MAIN_SLOTS, inv.getContainerSize());
        for (int i = 0; i < size; i++) {
            ItemStack s = inv.getItem(i);
            if (plain(s, item)) total += s.getCount();
        }
        return total;
    }

    public static void buy(MinecraftServer server, ServerPlayer player, String id, int amount) {
        ShopConfig.ShopItem si = ShopConfig.get(id);
        if (si == null || si.buy() <= 0) {
            EconomyManager.notifyPlayer(player, "Shop", "Dieses Item kann nicht gekauft werden.");
            return;
        }
        if (amount < 1 || amount > MAX_BUY) {
            EconomyManager.notifyPlayer(player, "Shop", "Ungültige Menge.");
            return;
        }

        long cost = si.buy() * amount;
        EconomyData eco = EconomyManager.data(server);
        long balance = eco.get(player.getUUID());
        if (balance < cost) {
            EconomyManager.notifyPlayer(player, "Shop", "Du hast nicht genug Geld.");
            return;
        }

        Item item = itemOf(id);
        UltimateExpansionManager.recordBalance(server, player.getUUID(), "Shop-Kauf: " + id + " x" + amount);
        eco.set(player.getUUID(), balance - cost);

        int remaining = amount;
        while (remaining > 0) {
            int n = Math.min(remaining, new ItemStack(item).getMaxStackSize());
            ItemStack stack = new ItemStack(item, n);
            if (!player.getInventory().add(stack)) {
                // Inventar voll: Rest vor die Fuesse legen, damit nichts verloren geht.
                player.getInventory().add(stack);
            }
            remaining -= n;
        }

        String name = new ItemStack(item).getHoverName().getString();
        EconomyManager.sendBalance(server, player);
        EconomyManager.notifyPlayer(player, "Gekauft", amount + "x " + name + " f\u00fcr " + Money.format(cost));
        ProgressManager.checkAchievements(server, player);
        ProgressManager.sendProgress(server, player);
    }

    public static void sell(MinecraftServer server, ServerPlayer player, String id, int amount) {
        ShopConfig.ShopItem si = ShopConfig.get(id);
        if (si == null || si.sell() <= 0) {
            EconomyManager.notifyPlayer(player, "Shop", "Dieses Item kann nicht verkauft werden.");
            return;
        }

        Item item = itemOf(id);
        Inventory inv = player.getInventory();
        int have = count(inv, item);
        int toSell = (amount < 0) ? have : Math.min(amount, have);
        if (toSell <= 0) {
            EconomyManager.notifyPlayer(player, "Shop", "Du hast dieses Item nicht im Inventar.");
            return;
        }

        int left = toSell;
        int size = Math.min(MAIN_SLOTS, inv.getContainerSize());
        for (int i = 0; i < size && left > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!plain(s, item)) continue;
            int take = Math.min(s.getCount(), left);
            s.shrink(take);
            if (s.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
            left -= take;
        }

        long earned = si.sell() * toSell;
        EconomyData eco = EconomyManager.data(server);
        UltimateExpansionManager.recordBalance(server, player.getUUID(), "Shop-Verkauf: " + id + " x" + toSell);
        eco.set(player.getUUID(), eco.get(player.getUUID()) + earned);

        String name = new ItemStack(item).getHoverName().getString();
        EconomyManager.notifyPlayer(player, "Verkauft", toSell + "x " + name + " f\u00fcr " + Money.format(earned));
        ProgressManager.onSold(server, player, toSell, earned);
    }
}
