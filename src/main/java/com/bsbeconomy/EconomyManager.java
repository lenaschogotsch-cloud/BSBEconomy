package com.bsbeconomy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Server-Logik: Konten, Zahlungen, Synchronisierung. Dem Client wird nie vertraut. */
public final class EconomyManager {
    private EconomyManager() {}

    private static final long MAX_PAYMENT = 1_000_000_000_000L;

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(Packets.RequestSync.TYPE, (payload, context) ->
                sendSync(context.server(), context.player()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.PayRequest.TYPE, (payload, context) ->
                pay(context.server(), context.player(), payload.target(), payload.amount()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.BuyRequest.TYPE, (payload, context) ->
                ShopManager.buy(context.server(), context.player(), payload.item(), payload.amount()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.SellRequest.TYPE, (payload, context) ->
                ShopManager.sell(context.server(), context.player(), payload.item(), payload.amount()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.ClaimDaily.TYPE, (payload, context) ->
                ProgressManager.claimDaily(context.server(), context.player()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.MarketRequest.TYPE, (payload, context) ->
                MarketManager.send(context.player()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.MarketCreate.TYPE, (payload, context) ->
                MarketManager.create(context.server(), context.player(), payload.item(), payload.amount(), payload.price()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.MarketBuy.TYPE, (payload, context) ->
                MarketManager.buy(context.server(), context.player(), payload.id()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.MarketCancel.TYPE, (payload, context) ->
                MarketManager.cancel(context.server(), context.player(), payload.id()));

    }

    public static EconomyData data(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(EconomyData.TYPE);
    }

    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        try {
            ServerPlayNetworking.send(player, payload);
        } catch (Exception e) {
            // Spieler hat die Mod nicht installiert oder ist gerade getrennt: ignorieren.
        }
    }

    public static void notifyPlayer(ServerPlayer player, String title, String message) {
        send(player, new Packets.Notify(title, message));
    }

    public static void sendBalance(MinecraftServer server, ServerPlayer player) {
        send(player, new Packets.BalanceSync(data(server).get(player.getUUID()), ModConfig.displayName));
    }

    public static void sendSync(MinecraftServer server, ServerPlayer player) {
        sendBalance(server, player);

        List<Packets.PlayerEntry> list = new ArrayList<>();
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (!other.getUUID().equals(player.getUUID())) {
                list.add(new Packets.PlayerEntry(other.getUUID(), other.getName().getString()));
            }
        }
        send(player, new Packets.PlayerList(list));

        ShopManager.sendShop(player);
        ProgressManager.sendProgress(server, player);
        SocialManager.sendSocial(server, player);
        MarketManager.send(player);
        UltimateManager.sendHomes(server, player);
    }

    public static void pay(MinecraftServer server, ServerPlayer from, UUID targetId, long amount) {
        if (amount <= 0 || amount > MAX_PAYMENT) {
            notifyPlayer(from, "Zahlung fehlgeschlagen", "Ung\u00fcltiger Betrag.");
            return;
        }
        if (targetId.equals(from.getUUID())) {
            notifyPlayer(from, "Zahlung fehlgeschlagen", "Du kannst dir selbst kein Geld senden.");
            return;
        }
        ServerPlayer to = server.getPlayerList().getPlayer(targetId);
        if (to == null) {
            notifyPlayer(from, "Zahlung fehlgeschlagen", "Der Spieler ist nicht mehr online.");
            return;
        }

        EconomyData data = data(server);
        long balance = data.get(from.getUUID());
        if (balance < amount) {
            notifyPlayer(from, "Zahlung fehlgeschlagen", "Du hast nicht genug Geld.");
            return;
        }

        UltimateExpansionManager.recordBalance(server, from.getUUID(), "Überweisung gesendet: " + amount);
        UltimateExpansionManager.recordBalance(server, to.getUUID(), "Überweisung erhalten: " + amount);
        data.set(from.getUUID(), balance - amount);
        data.set(to.getUUID(), data.get(to.getUUID()) + amount);

        String fromName = from.getName().getString();
        String toName = to.getName().getString();

        sendBalance(server, from);
        sendBalance(server, to);
        notifyPlayer(from, "Gesendet", "Du hast " + Money.format(amount) + " an " + toName + " gesendet.");
        notifyPlayer(to, "Geld erhalten", fromName + " hat dir " + Money.format(amount) + " gesendet.");

        BSBEconomy.LOGGER.info("Zahlung: {} -> {}: {}", fromName, toName, amount);
        ProgressManager.onPaid(server, from, amount);
        ProgressManager.checkAchievements(server, to);
        sendBalance(server, to);
    }
}
