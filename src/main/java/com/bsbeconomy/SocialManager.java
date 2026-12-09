package com.bsbeconomy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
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
                EconomyManager.notifyPlayer(other, "Freund online", player.getName().getString() + " ist jetzt online.");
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
            EconomyManager.notifyPlayer(from, "Freunde", "Der Spieler ist nicht online.");
            return;
        }
        SocialData d = data(server);
        SocialData.Entry e = d.get(from.getUUID());
        if (e.friends.size() >= MAX_FRIENDS) {
            EconomyManager.notifyPlayer(from, "Freunde", "Deine Freundesliste ist voll.");
            return;
        }
        d.setName(targetId, target.getName().getString());
        e.ignores.remove(targetId);
        if (e.friends.add(targetId)) {
            d.markChanged();
            EconomyManager.notifyPlayer(from, "Freunde", target.getName().getString() + " ist jetzt dein Freund.");
            EconomyManager.notifyPlayer(target, "Freunde", from.getName().getString() + " hat dich als Freund hinzugef\u00fcgt.");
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
                EconomyManager.notifyPlayer(from, "Ignorieren", "Deine Ignorieren-Liste ist voll.");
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
            EconomyManager.notifyPlayer(from, "Nachricht", "Nicht so schnell.");
            return;
        }
        ServerPlayer to = server.getPlayerList().getPlayer(targetId);
        if (to == null || to == from) {
            EconomyManager.notifyPlayer(from, "Nachricht", "Der Spieler ist nicht online.");
            return;
        }
        LAST_DM.put(from.getUUID(), now);
        // Wer ignoriert wird, merkt nichts: es sieht fuer den Absender normal aus, wird aber nicht zugestellt.
        if (!data(server).ignores(to.getUUID(), from.getUUID())) {
            EconomyManager.send(to, new Packets.DirectMessage(from.getName().getString(), text));
        }
        EconomyManager.notifyPlayer(from, "Nachricht", "Gesendet an " + to.getName().getString() + ".");
    }

    // ------------------------------------------------------------ TPA

    private static void tpaRequest(MinecraftServer server, ServerPlayer from, UUID targetId) {
        ServerPlayer to = server.getPlayerList().getPlayer(targetId);
        if (to == null || to == from) {
            EconomyManager.notifyPlayer(from, "TPA", "Der Spieler ist nicht online.");
            return;
        }
        long now = System.currentTimeMillis();
        if (!data(server).ignores(to.getUUID(), from.getUUID())) {
            LinkedHashMap<UUID, Long> reqs = TPA.computeIfAbsent(to.getUUID(), k -> new LinkedHashMap<>());
            reqs.values().removeIf(exp -> exp < now);
            Long prev = reqs.get(from.getUUID());
            if (prev != null && prev > now) {
                EconomyManager.notifyPlayer(from, "TPA", "Du hast schon eine offene Anfrage an diesen Spieler.");
                return;
            }
            reqs.put(from.getUUID(), now + TPA_TIMEOUT_MS);
            EconomyManager.send(to, new Packets.TpaPopup(from.getUUID(), from.getName().getString(), TPA_TIMEOUT_MS));
        }
        EconomyManager.notifyPlayer(from, "TPA", "Anfrage an " + to.getName().getString() + " gesendet.");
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
            EconomyManager.notifyPlayer(target, "TPA", "Keine offene Anfrage.");
            return;
        }
        tpaRespond(server, target, latest, accept);
    }

    private static void tpaRespond(MinecraftServer server, ServerPlayer target, UUID requesterId, boolean accept) {
        LinkedHashMap<UUID, Long> reqs = TPA.get(target.getUUID());
        Long exp = reqs == null ? null : reqs.remove(requesterId);
        if (exp == null || exp < System.currentTimeMillis()) {
            EconomyManager.notifyPlayer(target, "TPA", "Keine offene Anfrage (oder sie ist abgelaufen).");
            return;
        }
        ServerPlayer requester = server.getPlayerList().getPlayer(requesterId);
        if (requester == null) {
            EconomyManager.notifyPlayer(target, "TPA", "Der Spieler ist nicht mehr online.");
            return;
        }
        if (!accept) {
            EconomyManager.notifyPlayer(requester, "TPA", target.getName().getString() + " hat abgelehnt.");
            EconomyManager.notifyPlayer(target, "TPA", "Anfrage abgelehnt.");
            return;
        }
        if (UltimateManager.inCombat(requester)) {
            EconomyManager.notifyPlayer(requester, "TPA", "Im Kampf kannst du dich nicht teleportieren.");
            EconomyManager.notifyPlayer(target, "TPA", requester.getName().getString() + " ist im Kampf.");
            return;
        }
        if (requester.isSpectator()) return;
        ServerLevel level = (ServerLevel) target.level();
        requester.teleportTo(level, target.getX(), target.getY(), target.getZ(),
                Set.<Relative>of(), target.getYRot(), target.getXRot(), true);
        EconomyManager.notifyPlayer(requester, "TPA", "Du wurdest zu " + target.getName().getString() + " teleportiert.");
        EconomyManager.notifyPlayer(target, "TPA", requester.getName().getString() + " ist bei dir angekommen.");
    }

    // ------------------------------------------------------------ Admin

    private static void adminMoney(MinecraftServer server, ServerPlayer admin, UUID targetId, long delta) {
        if (rank(server, admin.getUUID()) < 1) return;
        if (delta == 0 || Math.abs(delta) > ADMIN_MAX_DELTA) return;
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null) {
            EconomyManager.notifyPlayer(admin, "Admin", "Der Spieler ist nicht online.");
            return;
        }
        EconomyData eco = EconomyManager.data(server);
        long newBalance = Math.max(0L, eco.get(targetId) + delta);
        eco.set(targetId, newBalance);
        EconomyManager.sendBalance(server, target);
        if (target != admin) {
            EconomyManager.notifyPlayer(target, "Kontostand ge\u00e4ndert", "Neuer Stand: " + Money.format(newBalance));
        }
        EconomyManager.notifyPlayer(admin, "Admin", target.getName().getString() + ": " + Money.format(newBalance));
        BSBEconomy.LOGGER.info("Admin-Geld: {} -> {}: {} (neu {})",
                admin.getName().getString(), target.getName().getString(), delta, newBalance);
    }

    private static void adminRole(MinecraftServer server, ServerPlayer actor, UUID targetId, boolean makeAdmin) {
        if (rank(server, actor.getUUID()) < 2) return; // nur der Owner
        if (BSBEconomy.OWNER_UUID.equals(targetId)) return;
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null) {
            EconomyManager.notifyPlayer(actor, "Admin", "Der Spieler ist nicht online.");
            return;
        }
        SocialData d = data(server);
        d.setName(targetId, target.getName().getString());
        d.setAdmin(targetId, makeAdmin);
        EconomyManager.notifyPlayer(target, "Rang", makeAdmin ? "Du bist jetzt Admin." : "Du bist kein Admin mehr.");
        EconomyManager.notifyPlayer(actor, "Admin", target.getName().getString() + (makeAdmin ? " ist jetzt Admin." : " ist kein Admin mehr."));
        BSBEconomy.LOGGER.info("Rang: {} -> {} admin={}", actor.getName().getString(), target.getName().getString(), makeAdmin);
        sendSocial(server, target);
        sendSocial(server, actor);
    }

    private static void announce(MinecraftServer server, ServerPlayer admin, String raw) {
        if (rank(server, admin.getUUID()) < 1) return;
        String text = clean(raw, 100);
        if (text.isEmpty()) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            EconomyManager.notifyPlayer(p, "Ank\u00fcndigung", text);
        }
        BSBEconomy.LOGGER.info("Ank\u00fcndigung von {}: {}", admin.getName().getString(), text);
    }
}
