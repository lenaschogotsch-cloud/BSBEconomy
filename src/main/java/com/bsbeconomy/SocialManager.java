package com.bsbeconomy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;

/** Server-Logik fuer Freunde, Nachrichten, Ignorieren, TPA, Raenge und Admin-Aktionen. */
public final class SocialManager {
    private SocialManager() {}

    private static final int MAX_FRIENDS = 100;
    private static final int MAX_IGNORES = 100;
    private static final long TPA_TIMEOUT_MS = 60_000L;
    private static final long DM_COOLDOWN_MS = 1_000L;
    private static final long ADMIN_MAX_DELTA = 1_000_000_000L;

    /** Ziel -> (Anfragender -> Ablaufzeit). Nur im Arbeitsspeicher, nach Neustart sind Anfragen weg. */
    private static final Map<UUID, LinkedHashMap<UUID, Long>> TPA = new HashMap<>();
    private static final Map<UUID, Long> LAST_DM = new HashMap<>();

    public static SocialData data(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(SocialData.TYPE);
    }

    /** 2 = Owner, 1 = Admin, 0 = normaler Spieler. Der Owner wird nur ueber die UUID erkannt. */
    public static int rank(MinecraftServer server, UUID id) {
        if (BSBEconomy.OWNER_UUID.equals(id)) return 2;
        return data(server).isAdmin(id) ? 1 : 0;
    }

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(Packets.FriendAdd.TYPE, (payload, context) ->
                addFriend(context.server(), context.player(), payload.target()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.FriendRemove.TYPE, (payload, context) ->
                removeFriend(context.server(), context.player(), payload.target()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.IgnoreSet.TYPE, (payload, context) ->
                setIgnore(context.server(), context.player(), payload.target(), payload.ignore()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.SendDm.TYPE, (payload, context) ->
                sendDm(context.server(), context.player(), payload.target(), payload.text()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.TpaRequest.TYPE, (payload, context) ->
                tpaRequest(context.server(), context.player(), payload.target()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.TpaRespond.TYPE, (payload, context) ->
                tpaRespond(context.server(), context.player(), payload.requester(), payload.accept()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.AdminMoney.TYPE, (payload, context) ->
                adminMoney(context.server(), context.player(), payload.target(), payload.delta()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.AdminRole.TYPE, (payload, context) ->
                adminRole(context.server(), context.player(), payload.target(), payload.admin()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.AdminAnnounce.TYPE, (payload, context) ->
                announce(context.server(), context.player(), payload.text()));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                onJoin(server, handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TPA.clear();
            LAST_DM.clear();
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("tpa")
                    .then(Commands.argument("player", EntityArgument.player())
                            .executes(ctx -> {
                                ServerPlayer from = ctx.getSource().getPlayerOrException();
                                ServerPlayer to = EntityArgument.getPlayer(ctx, "player");
                                tpaRequest(ctx.getSource().getServer(), from, to.getUUID());
                                return 1;
                            })));
            dispatcher.register(Commands.literal("tpaccept").executes(ctx -> {
                respondLatest(ctx.getSource().getServer(), ctx.getSource().getPlayerOrException(), true);
                return 1;
            }));
            dispatcher.register(Commands.literal("tpdeny").executes(ctx -> {
                respondLatest(ctx.getSource().getServer(), ctx.getSource().getPlayerOrException(), false);
                return 1;
            }));
        });
    }

    // ------------------------------------------------------------ Sync

    private static void onJoin(MinecraftServer server, ServerPlayer player) {
        SocialData d = data(server);
        d.setName(player.getUUID(), player.getName().getString());
        ShopManager.forget(player.getUUID());
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other != player && d.hasFriend(other.getUUID(), player.getUUID())) {
                EconomyManager.notifyTr(other, "bsbeconomy.notify.title.friend_online",
                        "bsbeconomy.notify.friend_online", player.getName().getString());
            }
        }
    }

    public static void sendSocial(MinecraftServer server, ServerPlayer player) {
        SocialData d = data(server);
        d.setName(player.getUUID(), player.getName().getString());
        SocialData.Entry e = d.get(player.getUUID());

        List<Packets.FriendEntry> friends = new ArrayList<>();
        for (UUID f : e.friends) {
            ServerPlayer online = server.getPlayerList().getPlayer(f);
            String name = online != null ? online.getName().getString() : d.nameOf(f);
            friends.add(new Packets.FriendEntry(f, name, online != null));
        }
        List<Packets.PlayerEntry> ignored = new ArrayList<>();
        for (UUID i : e.ignores) ignored.add(new Packets.PlayerEntry(i, d.nameOf(i)));
        EconomyManager.send(player, new Packets.SocialSync(friends, ignored));

        int rank = rank(server, player.getUUID());
        EconomyManager.send(player, new Packets.RankSync(rank));
        if (rank >= 1) {
            List<Packets.PlayerEntry> admins = new ArrayList<>();
            for (UUID a : d.admins()) admins.add(new Packets.PlayerEntry(a, d.nameOf(a)));
            EconomyManager.send(player, new Packets.AdminSync(admins));
        }
    }

    // ------------------------------------------------------------ Freunde / Ignorieren

    private static void addFriend(MinecraftServer server, ServerPlayer from, UUID targetId) {
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null || target == from) {
            EconomyManager.notifyTr(from, "bsbeconomy.notify.title.friends", "bsbeconomy.notify.player_not_online");
            return;
        }
        SocialData d = data(server);
        SocialData.Entry e = d.get(from.getUUID());
        if (e.friends.size() >= MAX_FRIENDS) {
            EconomyManager.notifyTr(from, "bsbeconomy.notify.title.friends", "bsbeconomy.notify.friends_full");
            return;
        }
        d.setName(targetId, target.getName().getString());
        e.ignores.remove(targetId);
        if (e.friends.add(targetId)) {
            d.markChanged();
            EconomyManager.notifyTr(from, "bsbeconomy.notify.title.friends",
                    "bsbeconomy.notify.friend_added", target.getName().getString());
            EconomyManager.notifyTr(target, "bsbeconomy.notify.title.friends",
                    "bsbeconomy.notify.friend_added_you", from.getName().getString());
        }
        sendSocial(server, from);
    }

    private static void removeFriend(MinecraftServer server, ServerPlayer from, UUID targetId) {
        SocialData d = data(server);
        if (d.get(from.getUUID()).friends.remove(targetId)) {
            d.markChanged();
        }
        sendSocial(server, from);
    }

    private static void setIgnore(MinecraftServer server, ServerPlayer from, UUID targetId, boolean ignore) {
        if (targetId.equals(from.getUUID())) return;
        SocialData d = data(server);
        SocialData.Entry e = d.get(from.getUUID());
        if (ignore) {
            if (e.ignores.size() >= MAX_IGNORES) {
                EconomyManager.notifyTr(from, "bsbeconomy.notify.title.ignore", "bsbeconomy.notify.ignore_full");
                return;
            }
            ServerPlayer online = server.getPlayerList().getPlayer(targetId);
            if (online != null) d.setName(targetId, online.getName().getString());
            e.friends.remove(targetId);
            e.ignores.add(targetId);
        } else {
            e.ignores.remove(targetId);
        }
        d.markChanged();
        sendSocial(server, from);
    }

    // ------------------------------------------------------------ Direktnachrichten

    private static String clean(String s, int max) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= 32 && c != 127) sb.append(c);
        }
        String out = sb.toString().trim();
        return out.length() > max ? out.substring(0, max) : out;
    }

    private static void sendDm(MinecraftServer server, ServerPlayer from, UUID targetId, String raw) {
        String text = clean(raw, 120);
        if (text.isEmpty()) return;
        long now = System.currentTimeMillis();
        Long last = LAST_DM.get(from.getUUID());
        if (last != null && now - last < DM_COOLDOWN_MS) {
            EconomyManager.notifyTr(from, "bsbeconomy.notify.title.dm", "bsbeconomy.notify.dm_cooldown");
            return;
        }
        ServerPlayer to = server.getPlayerList().getPlayer(targetId);
        if (to == null || to == from) {
            EconomyManager.notifyTr(from, "bsbeconomy.notify.title.dm", "bsbeconomy.notify.player_not_online");
            return;
        }
        LAST_DM.put(from.getUUID(), now);
        if (!data(server).ignores(to.getUUID(), from.getUUID())) {
            EconomyManager.send(to, new Packets.DirectMessage(from.getName().getString(), text));
        }
        EconomyManager.notifyTr(from, "bsbeconomy.notify.title.dm",
                "bsbeconomy.notify.dm_sent", to.getName().getString());
    }

    // ------------------------------------------------------------ TPA

    private static void tpaRequest(MinecraftServer server, ServerPlayer from, UUID targetId) {
        ServerPlayer to = server.getPlayerList().getPlayer(targetId);
        if (to == null || to == from) {
            EconomyManager.notifyTr(from, "bsbeconomy.notify.title.tpa", "bsbeconomy.notify.player_not_online");
            return;
        }
        long now = System.currentTimeMillis();
        if (!data(server).ignores(to.getUUID(), from.getUUID())) {
            LinkedHashMap<UUID, Long> reqs = TPA.computeIfAbsent(to.getUUID(), k -> new LinkedHashMap<>());
            reqs.values().removeIf(exp -> exp < now);
            Long prev = reqs.get(from.getUUID());
            if (prev != null && prev > now) {
                EconomyManager.notifyTr(from, "bsbeconomy.notify.title.tpa", "bsbeconomy.notify.tpa_already");
                return;
            }
            reqs.put(from.getUUID(), now + TPA_TIMEOUT_MS);
            EconomyManager.send(to, new Packets.TpaPopup(from.getUUID(), from.getName().getString(), TPA_TIMEOUT_MS));
        }
        EconomyManager.notifyTr(from, "bsbeconomy.notify.title.tpa",
                "bsbeconomy.notify.tpa_sent", to.getName().getString());
    }

    private static void respondLatest(MinecraftServer server, ServerPlayer target, boolean accept) {
        long now = System.currentTimeMillis();
        UUID latest = null;
        LinkedHashMap<UUID, Long> reqs = TPA.get(target.getUUID());
        if (reqs != null) {
            for (Map.Entry<UUID, Long> en : reqs.entrySet()) {
                if (en.getValue() >= now) latest = en.getKey();
            }
        }
        if (latest == null) {
            EconomyManager.notifyTr(target, "bsbeconomy.notify.title.tpa", "bsbeconomy.notify.tpa_none");
            return;
        }
        tpaRespond(server, target, latest, accept);
    }

    private static void tpaRespond(MinecraftServer server, ServerPlayer target, UUID requesterId, boolean accept) {
        LinkedHashMap<UUID, Long> reqs = TPA.get(target.getUUID());
        Long exp = reqs == null ? null : reqs.remove(requesterId);
        if (exp == null || exp < System.currentTimeMillis()) {
            EconomyManager.notifyTr(target, "bsbeconomy.notify.title.tpa", "bsbeconomy.notify.tpa_expired");
            return;
        }
        ServerPlayer requester = server.getPlayerList().getPlayer(requesterId);
        if (requester == null) {
            EconomyManager.notifyTr(target, "bsbeconomy.notify.title.tpa", "bsbeconomy.notify.player_offline");
            return;
        }
        if (!accept) {
            EconomyManager.notifyTr(requester, "bsbeconomy.notify.title.tpa",
                    "bsbeconomy.notify.tpa_declined_other", target.getName().getString());
            EconomyManager.notifyTr(target, "bsbeconomy.notify.title.tpa", "bsbeconomy.notify.tpa_declined");
            return;
        }
        if (UltimateManager.inCombat(requester)) {
            EconomyManager.notifyTr(requester, "bsbeconomy.notify.title.tpa", "bsbeconomy.notify.tpa_combat_self");
            EconomyManager.notifyTr(target, "bsbeconomy.notify.title.tpa",
                    "bsbeconomy.notify.tpa_combat_other", requester.getName().getString());
            return;
        }
        if (requester.isSpectator()) return;
        ServerLevel level = (ServerLevel) target.level();
        requester.teleportTo(level, target.getX(), target.getY(), target.getZ(),
                java.util.Set.of(), target.getYRot(), target.getXRot(), true);
        EconomyManager.notifyTr(requester, "bsbeconomy.notify.title.tpa",
                "bsbeconomy.notify.tpa_teleported", target.getName().getString());
        EconomyManager.notifyTr(target, "bsbeconomy.notify.title.tpa",
                "bsbeconomy.notify.tpa_arrived", requester.getName().getString());
    }

    // ------------------------------------------------------------ Admin

    private static void adminMoney(MinecraftServer server, ServerPlayer admin, UUID targetId, long delta) {
        if (rank(server, admin.getUUID()) < 1) return;
        if (delta == 0 || Math.abs(delta) > ADMIN_MAX_DELTA) return;
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null) {
            EconomyManager.notifyTr(admin, "bsbeconomy.notify.title.admin", "bsbeconomy.notify.player_not_online");
            return;
        }
        EconomyData eco = EconomyManager.data(server);
        long newBalance = Math.max(0L, eco.get(targetId) + delta);
        eco.set(targetId, newBalance);
        EconomyManager.sendBalance(server, target);
        if (target != admin) {
            EconomyManager.notifyTr(target, "bsbeconomy.notify.title.balance_changed",
                    "bsbeconomy.notify.balance_new", Money.format(newBalance));
        }
        EconomyManager.notifyTr(admin, "bsbeconomy.notify.title.admin",
                "bsbeconomy.notify.admin_balance_set", target.getName().getString(), Money.format(newBalance));
        BSBEconomy.LOGGER.info("Admin-Money: {} -> {}: {} (new {})",
                admin.getName().getString(), target.getName().getString(), delta, newBalance);
    }

    private static void adminRole(MinecraftServer server, ServerPlayer actor, UUID targetId, boolean makeAdmin) {
        if (rank(server, actor.getUUID()) < 2) return;
        if (BSBEconomy.OWNER_UUID.equals(targetId)) return;
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null) {
            EconomyManager.notifyTr(actor, "bsbeconomy.notify.title.admin", "bsbeconomy.notify.player_not_online");
            return;
        }
        SocialData d = data(server);
        d.setName(targetId, target.getName().getString());
        d.setAdmin(targetId, makeAdmin);
        EconomyManager.notifyTr(target, "bsbeconomy.notify.title.rank",
                makeAdmin ? "bsbeconomy.notify.rank_now_admin" : "bsbeconomy.notify.rank_no_longer_admin");
        EconomyManager.notifyTr(actor, "bsbeconomy.notify.title.admin",
                makeAdmin ? "bsbeconomy.notify.admin_is_admin" : "bsbeconomy.notify.admin_not_admin",
                target.getName().getString());
        BSBEconomy.LOGGER.info("Role: {} -> {} admin={}", actor.getName().getString(), target.getName().getString(), makeAdmin);
        sendSocial(server, target);
        sendSocial(server, actor);
    }

    private static void announce(MinecraftServer server, ServerPlayer admin, String raw) {
        if (rank(server, admin.getUUID()) < 1) return;
        String text = clean(raw, 100);
        if (text.isEmpty()) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            EconomyManager.notifyPlayer(p, Component.translatable("bsbeconomy.notify.title.announce"), Component.literal(text));
        }
        BSBEconomy.LOGGER.info("Announcement from {}: {}", admin.getName().getString(), text);
    }
}
