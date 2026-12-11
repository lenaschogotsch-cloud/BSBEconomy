package com.bsbeconomy;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

/**
 * Server-Logik fuer Gilden, Online-Einladungen, oeffentliche Gilden,
 * Schulden-Deadline (2 Min Ankuendigung + zufaellige Frist 1..15 Min) und Gefaengnis-Sperre.
 */
public final class GuildManager {
    private GuildManager() {}

    private static final long MAX_GUILD_AMOUNT = 10_000_000_000L;
    private static final long DEADLINE_ANNOUNCE_DELAY_MS = 2L * 60_000L; // nach 2 Minuten Ankuendigung
    private static final long DEADLINE_UNIT_MS = 60_000L;                // 1 Zufallszahl (1..15) = Minuten (ggf. auf 3600_000L fuer Stunden aendern)
    private static final long INVITE_TTL_MS = 120_000L;
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
            .withZone(ZoneId.systemDefault());

    private record PendingInvite(String guildId, UUID inviterId, long expiresAtMs) {}
    private record AnchorPos(double x, double y, double z) {}

    private static final Map<UUID, PendingInvite> PENDING_INVITES = new HashMap<>();
    private static final Set<UUID> JAILED_ONLINE_CACHE = new HashSet<>();
    private static final Map<UUID, AnchorPos> JAIL_ANCHORS = new HashMap<>();

    public static GuildData data(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(GuildData.TYPE);
    }

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(Packets.GuildRequestSync.TYPE, (payload, ctx) ->
                sendGuildSync(ctx.server(), ctx.player()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.GuildCreate.TYPE, (payload, ctx) ->
                createGuild(ctx.server(), ctx.player(), payload.name(), payload.treasuryInput(), payload.isPublic(), payload.invites()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.GuildInviteRespond.TYPE, (payload, ctx) ->
                respondInvite(ctx.server(), ctx.player(), payload.accept()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.GuildJoinRequest.TYPE, (payload, ctx) ->
                requestJoin(ctx.server(), ctx.player(), payload.guildId()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.GuildJoinRespond.TYPE, (payload, ctx) ->
                respondJoinRequest(ctx.server(), ctx.player(), payload.applicantId(), payload.accept()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.GuildTreasuryAction.TYPE, (payload, ctx) ->
                treasuryAction(ctx.server(), ctx.player(), payload.deposit(), payload.amount()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.GuildLeaveOrDisband.TYPE, (payload, ctx) ->
                leaveOrDisband(ctx.server(), ctx.player(), payload.disband()));

        ServerTickEvents.END_SERVER_TICK.register(GuildManager::onServerTick);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                sendGuildSync(server, handler.getPlayer()));

        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            PENDING_INVITES.clear();
            JAILED_ONLINE_CACHE.clear();
            JAIL_ANCHORS.clear();
        });

        // Alle Interaktionen im Gefaengnis blockieren
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) ->
                JAILED_ONLINE_CACHE.contains(player.getUUID()) ? InteractionResult.FAIL : InteractionResult.PASS);
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) ->
                JAILED_ONLINE_CACHE.contains(player.getUUID()) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) ->
                JAILED_ONLINE_CACHE.contains(player.getUUID()) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) ->
                JAILED_ONLINE_CACHE.contains(player.getUUID()) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseItemCallback.EVENT.register((player, world, hand) ->
                JAILED_ONLINE_CACHE.contains(player.getUUID()) ? InteractionResult.FAIL : InteractionResult.PASS);
    }

    public static boolean isJailed(MinecraftServer server, UUID playerId) {
        GuildData.JailRecord jr = data(server).jailed.get(playerId);
        if (jr == null) {
            JAILED_ONLINE_CACHE.remove(playerId);
            JAIL_ANCHORS.remove(playerId);
            return false;
        }
        if (System.currentTimeMillis() >= jr.jailUntilEpochMs()) {
            data(server).jailed.remove(playerId);
            data(server).markDirtyNow();
            JAILED_ONLINE_CACHE.remove(playerId);
            JAIL_ANCHORS.remove(playerId);
            return false;
        }
        JAILED_ONLINE_CACHE.add(playerId);
        return true;
    }

    private static void onServerTick(MinecraftServer server) {
        long now = System.currentTimeMillis();
        GuildData gd = data(server);

        // Bewegung & Inventar im Gefaengnis in jedem Tick einfrieren
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GuildData.JailRecord jr = gd.jailed.get(sp.getUUID());
            if (jr != null && jr.jailUntilEpochMs() > now) {
                JAILED_ONLINE_CACHE.add(sp.getUUID());
                AnchorPos anchor = JAIL_ANCHORS.computeIfAbsent(sp.getUUID(),
                        id -> new AnchorPos(sp.getX(), sp.getY(), sp.getZ()));
                if (sp.distanceToSqr(anchor.x(), anchor.y(), anchor.z()) > 0.04) {
                    sp.teleportTo((ServerLevel) sp.level(), anchor.x(), anchor.y(), anchor.z(),
                            Set.of(), sp.getYRot(), sp.getXRot(), true);
                }
                if (sp.containerMenu != sp.inventoryMenu) {
                    sp.closeContainer();
                }
            }
        }

        if (server.getTickCount() % 20 != 0) return;

        EconomyData ed = EconomyManager.data(server);
        boolean changed = false;

        PENDING_INVITES.entrySet().removeIf(e -> now > e.getValue().expiresAtMs());

        // Nach 2 Minuten Ankuendigung + zufaellige Frist (1..15) und Schulden-Abrechnung pruefen
        for (GuildData.GuildRecord g : new ArrayList<>(gd.guilds.values())) {
            if (g.debtAmount > 0 && !g.deadlineResolved) {
                if (g.deadlineEpochMs <= 0L && now >= g.deadlineAnnouncedAtMs) {
                    int randomUnits = ThreadLocalRandom.current().nextInt(1, 16); // 1 bis 15
                    g.deadlineEpochMs = now + (randomUnits * DEADLINE_UNIT_MS);
                    changed = true;
                    String formatted = DATE_FMT.format(Instant.ofEpochMilli(g.deadlineEpochMs))
                            + " (" + randomUnits + "m)";
                    for (UUID mId : g.members) {
                        ServerPlayer sp = server.getPlayerList().getPlayer(mId);
                        if (sp != null) {
                            EconomyManager.notifyTr(sp,
                                    "bsbeconomy.notify.title.guild_debt",
                                    "bsbeconomy.notify.guild_deadline_announced",
                                    g.name, Money.format(g.debtAmount), formatted);
                        }
                    }
                }

                if (g.deadlineEpochMs > 0L && now >= g.deadlineEpochMs) {
                    resolveDebt(server, gd, ed, g, now);
                    changed = true;
                }
            }
        }

        // Gefaengnis-Restzeit in Echtzeit pruefen
        List<UUID> expiredJail = new ArrayList<>();
        for (Map.Entry<UUID, GuildData.JailRecord> entry : gd.jailed.entrySet()) {
            UUID uid = entry.getKey();
            long leftSec = Math.max(0L, (entry.getValue().jailUntilEpochMs() - now + 999L) / 1000L);
            ServerPlayer sp = server.getPlayerList().getPlayer(uid);
            if (leftSec <= 0L) {
                expiredJail.add(uid);
                JAILED_ONLINE_CACHE.remove(uid);
                JAIL_ANCHORS.remove(uid);
                changed = true;
                if (sp != null) {
                    EconomyManager.send(sp, new Packets.JailSync(false, 0L, 0L));
                    EconomyManager.notifyTr(sp, "bsbeconomy.notify.title.prison", "bsbeconomy.notify.prison_released");
                }
            } else if (sp != null) {
                JAILED_ONLINE_CACHE.add(uid);
                EconomyManager.send(sp, new Packets.JailSync(true, leftSec, entry.getValue().secondsTotal()));
            }
        }
        if (!expiredJail.isEmpty()) {
            expiredJail.forEach(gd.jailed::remove);
        }

        if (changed) {
            gd.markDirtyNow();
            syncAllGuilds(server);
        }
    }

    private static void resolveDebt(MinecraftServer server, GuildData gd, EconomyData ed,
                                    GuildData.GuildRecord g, long now) {
        g.deadlineResolved = true;
        List<UUID> memberList = new ArrayList<>(g.members);
        long pool = 0L;
        for (UUID m : memberList) {
            pool += Math.max(0L, ed.get(m));
        }

        if (pool >= g.debtAmount) {
            // Schulden decken + eventuellen Ueberschuss fair unter allen Mitgliedern aufteilen
            long remaining = pool - g.debtAmount;
            int count = Math.max(1, memberList.size());
            long fairShare = remaining / count;
            long remainder = remaining % count;

            for (int i = 0; i < memberList.size(); i++) {
                UUID m = memberList.get(i);
                long newBal = fairShare + (i == 0 ? remainder : 0L);
                ed.set(m, newBal);
                ServerPlayer sp = server.getPlayerList().getPlayer(m);
                if (sp != null) {
                    EconomyManager.send(sp, new Packets.BalanceSync(newBal, ModConfig.displayName));
                    EconomyManager.notifyTr(sp,
                            "bsbeconomy.notify.title.guild_debt",
                            "bsbeconomy.notify.guild_debt_paid",
                            g.name, Money.format(newBal));
                }
            }
            g.debtAmount = 0L;
            g.deadlineEpochMs = 0L;
        } else {
            // Bis zur Deadline nicht genug Geld -> Gefaengnis fuer (gewählter Betrag) Sekunden!
            long seconds = Math.max(1L, g.debtAmount);
            gd.jailed.put(g.leader, new GuildData.JailRecord(now + seconds * 1000L, seconds));
            JAILED_ONLINE_CACHE.add(g.leader);
            ServerPlayer leaderPlayer = server.getPlayerList().getPlayer(g.leader);
            if (leaderPlayer != null) {
                JAIL_ANCHORS.put(g.leader, new AnchorPos(leaderPlayer.getX(), leaderPlayer.getY(), leaderPlayer.getZ()));
                EconomyManager.send(leaderPlayer, new Packets.JailSync(true, seconds, seconds));
                EconomyManager.notifyTr(leaderPlayer,
                        "bsbeconomy.notify.title.prison",
                        "bsbeconomy.notify.prison_sentenced",
                        seconds);
            }
        }
    }

    private static String cleanName(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim().replaceAll("[^a-zA-Z0-9 _-]", "");
        return trimmed.length() > 20 ? trimmed.substring(0, 20) : trimmed;
    }

    private static void createGuild(MinecraftServer server, ServerPlayer creator, String rawName,
                                    long treasuryInput, boolean isPublic, List<UUID> inviteIds) {
        if (isJailed(server, creator.getUUID())) {
            EconomyManager.notifyTr(creator, "bsbeconomy.notify.title.prison", "bsbeconomy.notify.prison_locked");
            return;
        }
        GuildData gd = data(server);
        if (gd.findByMember(creator.getUUID()) != null) {
            EconomyManager.notifyTr(creator, "bsbeconomy.notify.title.guild", "bsbeconomy.notify.guild_already_member");
            return;
        }
        String name = cleanName(rawName);
        if (name.length() < 2) {
            EconomyManager.notifyTr(creator, "bsbeconomy.notify.title.guild", "bsbeconomy.notify.guild_name_short");
            return;
        }
        if (gd.isNameTaken(name)) {
            EconomyManager.notifyTr(creator, "bsbeconomy.notify.title.guild", "bsbeconomy.notify.guild_name_taken");
            return;
        }
        if (treasuryInput < 0 || treasuryInput > MAX_GUILD_AMOUNT) {
            EconomyManager.notifyTr(creator, "bsbeconomy.notify.title.guild", "bsbeconomy.notify.pay_invalid");
            return;
        }

        EconomyData ed = EconomyManager.data(server);
        long balance = ed.get(creator.getUUID());
        long now = System.currentTimeMillis();

        GuildData.GuildRecord g = new GuildData.GuildRecord();
        g.name = name;
        g.leader = creator.getUUID();
        g.isPublic = isPublic;
        g.members.add(creator.getUUID());

        if (treasuryInput <= balance) {
            ed.set(creator.getUUID(), balance - treasuryInput);
            g.treasury = treasuryInput;
            g.debtAmount = 0L;
            EconomyManager.send(creator, new Packets.BalanceSync(ed.get(creator.getUUID()), ModConfig.displayName));
            EconomyManager.notifyTr(creator, "bsbeconomy.notify.title.guild", "bsbeconomy.notify.guild_created", name);
        } else {
            // Mehr Geld eingegeben als man selbst hat -> Schulden-Deadline nach 2 Min Ankuendigung
            g.treasury = treasuryInput;
            g.debtAmount = treasuryInput;
            g.deadlineAnnouncedAtMs = now + DEADLINE_ANNOUNCE_DELAY_MS;
            g.deadlineEpochMs = 0L;
            g.deadlineResolved = false;
            EconomyManager.notifyTr(creator,
                    "bsbeconomy.notify.title.guild_debt",
                    "bsbeconomy.notify.guild_created_debt",
                    name, Money.format(treasuryInput));
        }

        gd.guilds.put(g.id, g);
        gd.markDirtyNow();

        if (inviteIds != null) {
            for (UUID targetId : inviteIds) {
                if (targetId.equals(creator.getUUID())) continue;
                ServerPlayer target = server.getPlayerList().getPlayer(targetId);
                if (target != null && gd.findByMember(targetId) == null) {
                    PENDING_INVITES.put(targetId, new PendingInvite(g.id, creator.getUUID(), now + INVITE_TTL_MS));
                    EconomyManager.send(target, new Packets.GuildInvitePrompt(
                            g.id, g.name, creator.getName().getString(), INVITE_TTL_MS));
                }
            }
        }

        syncAllGuilds(server);
    }

    private static void respondInvite(MinecraftServer server, ServerPlayer player, boolean accept) {
        if (isJailed(server, player.getUUID())) return;
        PendingInvite inv = PENDING_INVITES.remove(player.getUUID());
        if (inv == null || System.currentTimeMillis() > inv.expiresAtMs()) return;
        ServerPlayer inviter = server.getPlayerList().getPlayer(inv.inviterId());
        if (!accept) {
            if (inviter != null) {
                EconomyManager.notifyTr(inviter, "bsbeconomy.notify.title.guild",
                        "bsbeconomy.notify.guild_invite_declined", player.getName().getString());
            }
            return;
        }
        GuildData gd = data(server);
        if (gd.findByMember(player.getUUID()) != null) return;
        GuildData.GuildRecord g = gd.findById(inv.guildId());
        if (g == null) return;
        g.members.add(player.getUUID());
        gd.markDirtyNow();
        EconomyManager.notifyTr(player, "bsbeconomy.notify.title.guild",
                "bsbeconomy.notify.guild_joined", g.name);
        if (inviter != null) {
            EconomyManager.notifyTr(inviter, "bsbeconomy.notify.title.guild",
                    "bsbeconomy.notify.guild_member_joined", player.getName().getString());
        }
        syncAllGuilds(server);
    }

    private static void requestJoin(MinecraftServer server, ServerPlayer player, String guildId) {
        if (isJailed(server, player.getUUID())) return;
        GuildData gd = data(server);
        if (gd.findByMember(player.getUUID()) != null) return;
        GuildData.GuildRecord g = gd.findById(guildId);
        if (g == null || !g.isPublic) return;
        if (g.joinRequests.add(player.getUUID())) {
            gd.markDirtyNow();
            EconomyManager.notifyTr(player, "bsbeconomy.notify.title.guild",
                    "bsbeconomy.notify.guild_request_sent", g.name);
            ServerPlayer leader = server.getPlayerList().getPlayer(g.leader);
            if (leader != null) {
                EconomyManager.notifyTr(leader, "bsbeconomy.notify.title.guild",
                        "bsbeconomy.notify.guild_request_received", player.getName().getString(), g.name);
            }
            syncAllGuilds(server);
        }
    }

    private static void respondJoinRequest(MinecraftServer server, ServerPlayer actor, UUID applicantId, boolean accept) {
        if (isJailed(server, actor.getUUID())) return;
        GuildData gd = data(server);
        GuildData.GuildRecord g = gd.findByMember(actor.getUUID());
        if (g == null || !g.leader.equals(actor.getUUID())) return;
        if (!g.joinRequests.remove(applicantId)) return;

        ServerPlayer app = server.getPlayerList().getPlayer(applicantId);
        if (accept && gd.findByMember(applicantId) == null) {
            g.members.add(applicantId);
            if (app != null) {
                EconomyManager.notifyTr(app, "bsbeconomy.notify.title.guild",
                        "bsbeconomy.notify.guild_joined", g.name);
            }
        } else if (!accept && app != null) {
            EconomyManager.notifyTr(app, "bsbeconomy.notify.title.guild",
                    "bsbeconomy.notify.guild_request_declined", g.name);
        }
        gd.markDirtyNow();
        syncAllGuilds(server);
    }

    private static void treasuryAction(MinecraftServer server, ServerPlayer player, boolean deposit, long amount) {
        if (isJailed(server, player.getUUID()) || amount <= 0 || amount > MAX_GUILD_AMOUNT) return;
        GuildData gd = data(server);
        GuildData.GuildRecord g = gd.findByMember(player.getUUID());
        if (g == null) return;
        EconomyData ed = EconomyManager.data(server);
        long bal = ed.get(player.getUUID());

        if (deposit) {
            if (bal < amount) {
                EconomyManager.notifyTr(player, "bsbeconomy.notify.title.pay_failed", "bsbeconomy.notify.not_enough_money");
                return;
            }
            ed.set(player.getUUID(), bal - amount);
            g.treasury += amount;
            EconomyManager.send(player, new Packets.BalanceSync(ed.get(player.getUUID()), ModConfig.displayName));
        } else {
            if (g.treasury < amount) {
                EconomyManager.notifyTr(player, "bsbeconomy.notify.title.guild", "bsbeconomy.notify.guild_treasury_low");
                return;
            }
            g.treasury -= amount;
            ed.set(player.getUUID(), bal + amount);
            EconomyManager.send(player, new Packets.BalanceSync(ed.get(player.getUUID()), ModConfig.displayName));
        }
        gd.markDirtyNow();
        syncAllGuilds(server);
    }

    private static void leaveOrDisband(MinecraftServer server, ServerPlayer player, boolean disband) {
        if (isJailed(server, player.getUUID())) return;
        GuildData gd = data(server);
        GuildData.GuildRecord g = gd.findByMember(player.getUUID());
        if (g == null) return;

        if (g.debtAmount > 0 && !g.deadlineResolved) {
            EconomyManager.notifyTr(player, "bsbeconomy.notify.title.guild_debt",
                    "bsbeconomy.notify.guild_locked_debt");
            return;
        }

        if (disband && g.leader.equals(player.getUUID())) {
            gd.guilds.remove(g.id);
        } else {
            g.members.remove(player.getUUID());
            if (g.members.isEmpty()) {
                gd.guilds.remove(g.id);
            } else if (g.leader.equals(player.getUUID())) {
                g.leader = g.members.iterator().next();
            }
        }
        gd.markDirtyNow();
        syncAllGuilds(server);
    }

    public static void syncAllGuilds(MinecraftServer server) {
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            sendGuildSync(server, sp);
        }
    }

    public static void sendGuildSync(MinecraftServer server, ServerPlayer player) {
        GuildData gd = data(server);
        EconomyData ed = EconomyManager.data(server);
        SocialData sd = SocialManager.data(server);

        GuildData.GuildRecord own = gd.findByMember(player.getUUID());
        String myGuildId = own != null ? own.id : "";
        String myGuildName = own != null ? own.name : "";
        boolean isLeader = own != null && own.leader.equals(player.getUUID());
        long treasury = own != null ? own.treasury : 0L;
        long debt = own != null ? own.debtAmount : 0L;
        long deadlineMs = own != null ? own.deadlineEpochMs : 0L;

        long combinedMoney = 0L;
        List<Packets.GuildMemberEntry> members = new ArrayList<>();
        List<Packets.PlayerEntry> requests = new ArrayList<>();

        if (own != null) {
            for (UUID mId : own.members) {
                long mBal = Math.max(0L, ed.get(mId));
                combinedMoney += mBal;
                ServerPlayer online = server.getPlayerList().getPlayer(mId);
                String mName = online != null ? online.getName().getString() : sd.nameOf(mId);
                members.add(new Packets.GuildMemberEntry(mId, mName, mBal, online != null, mId.equals(own.leader)));
            }
            if (isLeader) {
                for (UUID rId : own.joinRequests) {
                    ServerPlayer online = server.getPlayerList().getPlayer(rId);
                    String rName = online != null ? online.getName().getString() : sd.nameOf(rId);
                    requests.add(new Packets.PlayerEntry(rId, rName));
                }
            }
        }

        List<Packets.GuildSummary> publicGuilds = new ArrayList<>();
        for (GuildData.GuildRecord g : gd.guilds.values()) {
            if (!g.isPublic) continue;
            ServerPlayer lp = server.getPlayerList().getPlayer(g.leader);
            String leaderName = lp != null ? lp.getName().getString() : sd.nameOf(g.leader);
            boolean requested = g.joinRequests.contains(player.getUUID());
            publicGuilds.add(new Packets.GuildSummary(g.id, g.name, leaderName, g.members.size(), g.treasury, requested));
        }

        String deadlineText = deadlineMs > 0L ? DATE_FMT.format(Instant.ofEpochMilli(deadlineMs)) : "";
        EconomyManager.send(player, new Packets.GuildSync(
                myGuildId, myGuildName, isLeader, treasury, debt, combinedMoney, deadlineText,
                members, requests, publicGuilds));

        GuildData.JailRecord jr = gd.jailed.get(player.getUUID());
        long now = System.currentTimeMillis();
        if (jr != null && jr.jailUntilEpochMs() > now) {
            JAILED_ONLINE_CACHE.add(player.getUUID());
            long left = Math.max(1L, (jr.jailUntilEpochMs() - now + 999L) / 1000L);
            EconomyManager.send(player, new Packets.JailSync(true, left, jr.secondsTotal()));
        } else {
            JAILED_ONLINE_CACHE.remove(player.getUUID());
            EconomyManager.send(player, new Packets.JailSync(false, 0L, 0L));
        }
    }
}
