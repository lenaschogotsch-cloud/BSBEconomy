package com.bsbeconomy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Serverseitiger, persistenter Spieler-Marktplatz. Der Client darf niemals Preise/Inventare festlegen. */
public final class MarketManager {
    private MarketManager() {}
    private static final String PREFIX = "ux:market:";
    private static final long MAX_PRICE = 1_000_000_000_000L;

    private static UltimateData data(MinecraftServer server) { return UltimateManager.data(server); }
    private static String key(String field, long id) { return PREFIX + field + id; }
    private static void tell(ServerPlayer p, String message) { EconomyManager.notifyPlayer(p, "Marktplatz", message); }

    public static void send(ServerPlayer player) {
        UltimateData d = data(player.level().getServer());
        List<Packets.MarketEntry> entries = new ArrayList<>();
        for (String k : d.entries().keySet().stream().filter(k -> k.startsWith(PREFIX + "item:")).sorted().toList()) {
            long id;
            try { id = Long.parseLong(k.substring((PREFIX + "item:").length())); } catch (Exception ignored) { continue; }
            try {
                entries.add(new Packets.MarketEntry(id, d.get(key("item:", id)),
                    Integer.parseInt(d.get(key("count:", id), "1")),
                    Long.parseLong(d.get(key("price:", id), "0")),
                    UUID.fromString(d.get(key("seller:", id))), d.get(key("name:", id), "Spieler")));
            } catch (Exception ignored) { }
        }
        EconomyManager.send(player, new Packets.MarketSync(entries));
    }

    public static void sendAll(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) send(player);
    }

    public static void create(MinecraftServer server, ServerPlayer player, String itemId, int amount, long price) {
        if (amount < 1 || amount > 64 || price < 1 || price > MAX_PRICE) { tell(player, "Menge oder Preis ist ungültig."); return; }
        Identifier id;
        try { id = Identifier.parse(itemId); } catch (Exception e) { tell(player, "Ungültiges Item."); return; }
        var item = BuiltInRegistries.ITEM.getValue(id);
        if (item == null || item == Items.AIR) { tell(player, "Dieses Item gibt es nicht."); return; }
        if (amount > item.getDefaultMaxStackSize()) { tell(player, "Die Menge ist für dieses Item zu groß."); return; }
        int available = 0;
        for (int i = 0; i < Math.min(36, player.getInventory().getContainerSize()); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(item) && stack.getComponentsPatch().isEmpty()) available += stack.getCount();
        }
        if (available < amount) { tell(player, "Du hast nicht genug davon im Inventar."); return; }
        int left = amount;
        for (int i = 0; i < Math.min(36, player.getInventory().getContainerSize()) && left > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(item) && stack.getComponentsPatch().isEmpty()) {
                int take = Math.min(left, stack.getCount()); stack.shrink(take); left -= take;
            }
        }
        UltimateData d = data(server);
        long listing = parse(d.get(PREFIX + "next", "1"), 1);
        d.put(PREFIX + "next", Long.toString(listing + 1));
        d.put(key("item:", listing), id.toString()); d.put(key("count:", listing), Integer.toString(amount));
        d.put(key("seller:", listing), player.getUUID().toString()); d.put(key("name:", listing), player.getName().getString());
        d.put(key("price:", listing), Long.toString(price));
        tell(player, "Angebot #" + listing + " wurde eingestellt."); sendAll(server);
    }

    public static void buy(MinecraftServer server, ServerPlayer buyer, long listing) {
        UltimateData d = data(server); String itemId = d.get(key("item:", listing));
        if (itemId == null) { tell(buyer, "Dieses Angebot ist nicht mehr verfügbar."); send(buyer); return; }
        UUID seller;
        try { seller = UUID.fromString(d.get(key("seller:", listing))); } catch (Exception e) { tell(buyer, "Angebot fehlerhaft."); return; }
        if (seller.equals(buyer.getUUID())) { tell(buyer, "Du kannst dein eigenes Angebot nicht kaufen."); return; }
        long price = parse(d.get(key("price:", listing), "0"), 0);
        int amount = (int) parse(d.get(key("count:", listing), "0"), 0);
        Identifier itemKey;
        try { itemKey = Identifier.parse(itemId); } catch (Exception e) { tell(buyer, "Ungültiges Item."); return; }
        var item = BuiltInRegistries.ITEM.getValue(itemKey);
        if (item == null || item == Items.AIR || amount < 1 || amount > 64 || price < 1) { tell(buyer, "Angebot ist ungültig."); return; }
        EconomyData economy = EconomyManager.data(server);
        if (economy.get(buyer.getUUID()) < price) { tell(buyer, "Du hast nicht genug Coins."); return; }
        ItemStack stack = new ItemStack(item, amount);
        economy.set(buyer.getUUID(), economy.get(buyer.getUUID()) - price);
        economy.set(seller, economy.get(seller) + price);
        if (!buyer.getInventory().add(stack)) buyer.drop(stack, false, Prediction.SERVER_ONLY);
        remove(d, listing);
        EconomyManager.sendBalance(server, buyer);
        ServerPlayer sellerOnline = server.getPlayerList().getPlayer(seller);
        if (sellerOnline != null) { EconomyManager.sendBalance(server, sellerOnline); tell(sellerOnline, buyer.getName().getString() + " hat dein Angebot #" + listing + " gekauft."); }
        tell(buyer, "Gekauft: " + amount + "x " + new ItemStack(item).getHoverName().getString() + " für " + Money.format(price) + ".");
        sendAll(server);
    }

    public static void cancel(MinecraftServer server, ServerPlayer player, long listing) {
        UltimateData d = data(server);
        if (!player.getUUID().toString().equals(d.get(key("seller:", listing)))) { tell(player, "Nur der Verkäufer kann dieses Angebot entfernen."); return; }
        String itemId = d.get(key("item:", listing));
        if (itemId == null) { tell(player, "Angebot nicht gefunden."); return; }
        try {
            var item = BuiltInRegistries.ITEM.getValue(Identifier.parse(itemId));
            int amount = (int)parse(d.get(key("count:", listing), "1"), 1);
            if (item != null && item != Items.AIR) { ItemStack stack = new ItemStack(item, amount); if (!player.getInventory().add(stack)) player.drop(stack, false, Prediction.SERVER_ONLY); }
        } catch (Exception ignored) { }
        remove(d, listing); tell(player, "Angebot entfernt; Items zurückgegeben."); sendAll(server);
    }

    private static void remove(UltimateData d, long id) { for (String f : List.of("item:", "count:", "seller:", "name:", "price:")) d.remove(key(f, id)); }
    private static long parse(String value, long fallback) { try { return Long.parseLong(value); } catch (Exception e) { return fallback; } }
}
