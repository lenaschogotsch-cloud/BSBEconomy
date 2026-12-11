package com.bsbeconomy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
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
            // Spieler hat die Mod nicht installiert oder ist gerade getrennt
        }
    }

    public static void notifyPlayer(ServerPlayer player, Component title, Component message) {
        send(player, new Packets.Notify(title, message));
    }

    public static void notifyTr(ServerPlayer player, String titleKey, String msgKey, Object... args) {
        notifyPlayer(player, Component.translatable(titleKey), Component.translatable(msgKey, args));
    }

    public static void sendBalance(MinecraftServer server, ServerPlayer player) {
        send(player, new Packets.BalanceSync(data(server).get(player.getUUID()), ModConfig.displayName));
        GuildManager.syncAllGuilds(server);
    }

    public static void sendSync(MinecraftServer server, ServerPlayer player) {
        send(player, new Packets.BalanceSync(data(server).get(player.getUUID()), ModConfig.displayName));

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
        GuildManager.sendGuildSync(server, player);
        MarketManager.send(player);
        UltimateManager.sendHomes(server, player);
        LiveMapManager.sendMapSync(server, player);
    }

    public static void pay(MinecraftServer server, ServerPlayer from, UUID targetId, long amount) {
        if (GuildManager.isJailed(server, from.getUUID())) {
            notifyTr(from, "bsbeconomy.notify.title.prison", "bsbeconomy.notify.prison_locked");
            return;
        }
        if (amount <= 0 || amount > MAX_PAYMENT) {
            notifyTr(from, "bsbeconomy.notify.title.pay_failed", "bsbeconomy.notify.pay_invalid");
            return;
        }
        if (targetId.equals(from.getUUID())) {
            notifyTr(from, "bsbeconomy.notify.title.pay_failed", "bsbeconomy.notify.pay_self");
            return;
        }
        ServerPlayer to = server.getPlayerList().getPlayer(targetId);
        if (to == null) {
            notifyTr(from, "bsbeconomy.notify.title.pay_failed", "bsbeconomy.notify.player_offline");
            return;
        }

        EconomyData data = data(server);
        long balance = data.get(from.getUUID());
        if (balance < amount) {
            notifyTr(from, "bsbeconomy.notify.title.pay_failed", "bsbeconomy.notify.not_enough_money");
            return;
        }

        UltimateExpansionManager.recordBalance(server, from.getUUID(), "Transfer sent: " + amount);
        UltimateExpansionManager.recordBalance(server, to.getUUID(), "Transfer received: " + amount);
        data.set(from.getUUID(), balance - amount);
        data.set(to.getUUID(), data.get(to.getUUID()) + amount);

        String fromName = from.getName().getString();
        String toName = to.getName().getString();

        sendBalance(server, from);
        sendBalance(server, to);
        notifyTr(from, "bsbeconomy.notify.title.pay_sent", "bsbeconomy.notify.pay_sent", Money.format(amount), toName);
        notifyTr(to, "bsbeconomy.notify.title.pay_received", "bsbeconomy.notify.pay_received", fromName, Money.format(amount));

        BSBEconomy.LOGGER.info("Payment: {} -> {}: {}", fromName, toName, amount);
        ProgressManager.onPaid(server, from, amount);
        ProgressManager.checkAchievements(server, to);
    }
}
