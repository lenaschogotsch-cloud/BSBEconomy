package com.bsbeconomy;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.GameType;

/** Erste serverseitige Ultimate-Systeme. Alle Kontobewegungen werden serverseitig validiert. */
public final class UltimateManager {
    private UltimateManager() {}
    private static final Random RANDOM = new Random();
    private record PendingTeleport(String encoded, boolean paid, double x, double y, double z, int ticks) {}
    private static final Map<UUID, PendingTeleport> PENDING_TP = new HashMap<>();
    private static final long HOME_BASE_COST = 25;
    private static final int MAX_HOMES = 8;
    private static final long COMBAT_MS = 15_000L;
    private static final Map<UUID, Float> LAST_HEALTH = new HashMap<>();
    private static final Map<UUID, Long> COMBAT_UNTIL = new HashMap<>();
    private static final Map<UUID, String> SPECTATE_RETURN = new HashMap<>();
    private static final Map<UUID, Boolean> SPECTATE_WAS_CREATIVE = new HashMap<>();
    private static final Map<UUID, Long> MINIGAME_LAST = new HashMap<>();
    private static final long MINIGAME_COOLDOWN_MS = 120_000L;
    private static final long MINIGAME_MAX_REWARD = 40L;
    private static final long LOTTO_TICKET_COST = 100;
    private static final long LOTTO_START_JACKPOT = 5_000;

    public static UltimateData data(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(UltimateData.TYPE);
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            tickTeleports(server);
            tickCombat(server);
            tickWeeklyLotto(server);
        });
        registerReceivers();
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("home")
                    .then(Commands.literal("set").then(Commands.argument("name", StringArgumentType.word()).executes(c -> setHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("list").executes(c -> listHomes(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("tp").then(Commands.argument("name", StringArgumentType.word()).executes(c -> teleportHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("delete").then(Commands.argument("name", StringArgumentType.word()).executes(c -> deleteHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name"))))));

            dispatcher.register(Commands.literal("warp")
                    .then(Commands.literal("list").executes(c -> listWarps(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("tp").then(Commands.argument("name", StringArgumentType.word()).executes(c -> teleportWarp(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_ADMINS)).then(Commands.argument("name", StringArgumentType.word()).executes(c -> setWarp(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("delete").requires(Commands.hasPermission(Commands.LEVEL_ADMINS)).then(Commands.argument("name", StringArgumentType.word()).executes(c -> deleteWarp(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name"))))));

            dispatcher.register(Commands.literal("guild")
                    .then(Commands.literal("create").then(Commands.argument("name", StringArgumentType.word()).executes(c -> createGuild(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("invite").then(Commands.argument("player", EntityArgument.player()).executes(c -> inviteGuild(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player")))))
                    .then(Commands.literal("accept").then(Commands.argument("name", StringArgumentType.word()).executes(c -> joinGuild(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("leave").executes(c -> leaveGuild(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("deposit").then(Commands.argument("amount", LongArgumentType.longArg(1)).executes(c -> guildMoney(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c, "amount"), true))))
                    .then(Commands.literal("withdraw").then(Commands.argument("amount", LongArgumentType.longArg(1)).executes(c -> guildMoney(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c, "amount"), false))))
                    .then(Commands.literal("top").executes(c -> guildTop(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("info").executes(c -> guildInfo(c.getSource().getServer(), c.getSource().getPlayerOrException()))));

            dispatcher.register(Commands.literal("season")
                    .then(Commands.literal("info").executes(c -> seasonInfo(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("claim").executes(c -> claimSeason(c.getSource().getServer(), c.getSource().getPlayerOrException()))));

            dispatcher.register(Commands.literal("quest")
                    .then(Commands.literal("list").executes(c -> questList(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("claim").then(Commands.argument("period", StringArgumentType.word()).executes(c -> claimQuest(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "period"))))));

            dispatcher.register(Commands.literal("wheel")
                    .then(Commands.literal("spin").executes(c -> spinWheel(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("history").executes(c -> wheelHistory(c.getSource().getServer(), c.getSource().getPlayerOrException()))));

            dispatcher.register(Commands.literal("lotto")
                    .executes(c -> lottoHelp(c.getSource().getPlayerOrException()))
                    .then(Commands.literal("info").executes(c -> lottoInfo(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("buy")
                            .executes(c -> buyTicket(c.getSource().getServer(), c.getSource().getPlayerOrException(), 0))
                            .then(Commands.argument("number", IntegerArgumentType.integer(1, 49))
                                    .executes(c -> buyTicket(c.getSource().getServer(), c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "number")))))
                    .then(Commands.literal("history").executes(c -> lottoHistory(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("winners").executes(c -> lottoWinners(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("draw").requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                            .executes(c -> drawLotto(c.getSource().getServer()))));
        });
    }

    private static String homeKey(UUID id, String name) { return "home:" + id + ":" + name.toLowerCase(Locale.ROOT); }
    private static String pos(ServerPlayer p) { return p.level().dimension().identifier() + "|" + p.getX() + "|" + p.getY() + "|" + p.getZ() + "|" + p.getYRot() + "|" + p.getXRot(); }

    private static void msg(ServerPlayer p, String key, Object... args) {
        p.sendSystemMessage(Component.translatable("bsbeconomy.chat.prefix", Component.translatable(key, args)));
    }

    private static int setHome(MinecraftServer s, ServerPlayer p, String name) {
        UltimateData d = data(s); String key = homeKey(p.getUUID(), name);
        long count = d.entries().keySet().stream().filter(k -> k.startsWith("home:" + p.getUUID() + ":")).count();
        if (d.get(key) == null && count >= MAX_HOMES) { msg(p, "bsbeconomy.msg.home.max", MAX_HOMES); return 0; }
        d.put(key, pos(p)); msg(p, "bsbeconomy.msg.home.saved", name); sendHomes(s, p); return 1;
    }

    private static int listHomes(MinecraftServer s, ServerPlayer p) {
        String prefix = "home:" + p.getUUID() + ":";
        List<String> names = data(s).entries().keySet().stream().filter(k -> k.startsWith(prefix)).map(k -> k.substring(prefix.length())).sorted().toList();
        if (names.isEmpty()) msg(p, "bsbeconomy.msg.home.empty");
        else msg(p, "bsbeconomy.msg.home.list", String.join(", ", names));
        return 1;
    }

    private static int deleteHome(MinecraftServer s, ServerPlayer p, String name) {
        UltimateData d = data(s); String key = homeKey(p.getUUID(), name);
        if (d.get(key) == null) { msg(p, "bsbeconomy.msg.home.missing"); return 0; }
        d.remove(key); d.remove(colorKey(p.getUUID(), name));
        msg(p, "bsbeconomy.msg.home.deleted"); sendHomes(s, p); return 1;
    }

    private static int teleportHome(MinecraftServer s, ServerPlayer p, String name) {
        String value = data(s).get(homeKey(p.getUUID(), name));
        if (value == null) { msg(p, "bsbeconomy.msg.home.not_found"); return 0; }
        return teleport(s, p, value, false);
    }

    private static int setWarp(MinecraftServer s, ServerPlayer p, String name) {
        data(s).put("warp:" + name.toLowerCase(Locale.ROOT), pos(p));
        msg(p, "bsbeconomy.msg.warp.set", name); return 1;
    }

    private static int deleteWarp(MinecraftServer s, ServerPlayer p, String name) {
        data(s).remove("warp:" + name.toLowerCase(Locale.ROOT));
        msg(p, "bsbeconomy.msg.warp.deleted"); return 1;
    }

    private static int listWarps(MinecraftServer s, ServerPlayer p) {
        List<String> names = data(s).entries().keySet().stream().filter(k -> k.startsWith("warp:")).map(k -> k.substring(5)).sorted().toList();
        if (names.isEmpty()) msg(p, "bsbeconomy.msg.warp.empty");
        else msg(p, "bsbeconomy.msg.warp.list", String.join(", ", names));
        return 1;
    }

    private static int teleportWarp(MinecraftServer s, ServerPlayer p, String name) {
        String value = data(s).get("warp:" + name.toLowerCase(Locale.ROOT));
        if (value == null) { msg(p, "bsbeconomy.msg.warp.not_found"); return 0; }
        return teleport(s, p, value, false);
    }

    private static int teleport(MinecraftServer s, ServerPlayer p, String encoded, boolean paid) {
        if (inCombat(p)) { msg(p, "bsbeconomy.msg.tp.combat", combatSeconds(p)); return 0; }
        if (p.isSpectator()) { msg(p, "bsbeconomy.msg.tp.spectator"); return 0; }
        try {
            String[] a = encoded.split("\\|");
            Identifier loc = Identifier.parse(a[0]);
            ServerLevel level = s.getLevel(ResourceKey.create(Registries.DIMENSION, loc));
            if (level == null) { msg(p, "bsbeconomy.msg.tp.dim_unavailable"); return 0; }
            double x = Double.parseDouble(a[1]), y = Double.parseDouble(a[2]), z = Double.parseDouble(a[3]);
            long cost = paid ? Math.max(HOME_BASE_COST, Math.round(Math.sqrt(p.distanceToSqr(x, y, z)) * 0.5)) : 0;
            if (EconomyManager.data(s).get(p.getUUID()) < cost) { msg(p, "bsbeconomy.msg.tp.not_enough", Money.format(cost)); return 0; }
            PENDING_TP.put(p.getUUID(), new PendingTeleport(encoded, paid, p.getX(), p.getY(), p.getZ(), 60));
            if (cost > 0) msg(p, "bsbeconomy.msg.tp.starting_paid", Money.format(cost));
            else msg(p, "bsbeconomy.msg.tp.starting_free");
            return 1;
        } catch (Exception ex) {
            msg(p, "bsbeconomy.msg.tp.invalid");
            BSBEconomy.LOGGER.warn("Invalid BSBEconomy teleport", ex);
            return 0;
        }
    }

    private static void tickTeleports(MinecraftServer server) {
        var iterator = PENDING_TP.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            PendingTeleport pending = entry.getValue();
            if (player == null) { iterator.remove(); continue; }
            if (player.distanceToSqr(pending.x(), pending.y(), pending.z()) > 0.16) {
                msg(player, "bsbeconomy.msg.tp.moved"); iterator.remove(); continue;
            }
            int left = pending.ticks() - 1;
            if (left > 0) { entry.setValue(new PendingTeleport(pending.encoded(), pending.paid(), pending.x(), pending.y(), pending.z(), left)); continue; }
            iterator.remove();
            if (inCombat(player)) { msg(player, "bsbeconomy.msg.tp.combat_abort"); continue; }
            try {
                String[] a = pending.encoded().split("\\|");
                Identifier loc = Identifier.parse(a[0]);
                ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, loc));
                if (level == null) { msg(player, "bsbeconomy.msg.tp.target_unavailable"); continue; }
                double x = Double.parseDouble(a[1]), y = Double.parseDouble(a[2]), z = Double.parseDouble(a[3]);
                long cost = pending.paid() ? Math.max(HOME_BASE_COST, Math.round(Math.sqrt(player.distanceToSqr(x, y, z)) * 0.5)) : 0;
                EconomyData eco = EconomyManager.data(server);
                if (eco.get(player.getUUID()) < cost) { msg(player, "bsbeconomy.msg.tp.no_balance_abort"); continue; }
                if (cost > 0) eco.set(player.getUUID(), eco.get(player.getUUID()) - cost);
                player.teleportTo(level, x, y, z, Set.<Relative>of(), Float.parseFloat(a[4]), Float.parseFloat(a[5]), true);
                EconomyManager.sendBalance(server, player);
                sendHomes(server, player);
                if (cost > 0) msg(player, "bsbeconomy.msg.tp.done_paid", Money.format(cost));
                else msg(player, "bsbeconomy.msg.tp.done_free");
            } catch (Exception ex) { msg(player, "bsbeconomy.msg.tp.failed"); }
        }
    }

    private static String guildOf(UltimateData d, UUID id) { return d.get("guildmember:" + id); }

    private static int createGuild(MinecraftServer s, ServerPlayer p, String name) {
        UltimateData d = data(s);
        if (guildOf(d, p.getUUID()) != null) { msg(p, "bsbeconomy.msg.guild.already"); return 0; }
        String n = name.toLowerCase(Locale.ROOT);
        if (n.length() < 3 || n.length() > 16 || d.get("guild:" + n) != null) { msg(p, "bsbeconomy.msg.guild.bad_name"); return 0; }
        d.put("guild:" + n, p.getUUID().toString());
        d.put("guildmember:" + p.getUUID(), n);
        d.put("guildbank:" + n, "0");
        d.put("guildname:" + n, name);
        msg(p, "bsbeconomy.msg.guild.created", name);
        return 1;
    }

    private static int inviteGuild(MinecraftServer s, ServerPlayer p, ServerPlayer target) {
        UltimateData d = data(s); String g = guildOf(d, p.getUUID());
        if (g == null || !d.get("guild:" + g, "").equals(p.getUUID().toString())) { msg(p, "bsbeconomy.msg.guild.leader_invite"); return 0; }
        d.put("guildinvite:" + target.getUUID(), g);
        msg(target, "bsbeconomy.msg.guild.invited", d.get("guildname:" + g, g), g);
        msg(p, "bsbeconomy.msg.guild.invite_sent");
        return 1;
    }

    private static int joinGuild(MinecraftServer s, ServerPlayer p, String name) {
        UltimateData d = data(s); String g = name.toLowerCase(Locale.ROOT);
        if (guildOf(d, p.getUUID()) != null || !g.equals(d.get("guildinvite:" + p.getUUID()))) { msg(p, "bsbeconomy.msg.guild.no_invite"); return 0; }
        d.put("guildmember:" + p.getUUID(), g); d.remove("guildinvite:" + p.getUUID());
        msg(p, "bsbeconomy.msg.guild.joined"); return 1;
    }

    private static int leaveGuild(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s); String g = guildOf(d, p.getUUID());
        if (g == null) { msg(p, "bsbeconomy.msg.guild.none"); return 0; }
        if (d.get("guild:" + g, "").equals(p.getUUID().toString())) { msg(p, "bsbeconomy.msg.guild.leader_leave"); return 0; }
        d.remove("guildmember:" + p.getUUID());
        msg(p, "bsbeconomy.msg.guild.left"); return 1;
    }

    private static int guildMoney(MinecraftServer s, ServerPlayer p, long amount, boolean deposit) {
        UltimateData d = data(s); String g = guildOf(d, p.getUUID());
        if (g == null) { msg(p, "bsbeconomy.msg.guild.none"); return 0; }
        long wallet = EconomyManager.data(s).get(p.getUUID()), bank = Long.parseLong(d.get("guildbank:" + g, "0"));
        if (deposit) {
            if (wallet < amount) { msg(p, "bsbeconomy.msg.common.not_enough_money"); return 0; }
            EconomyManager.data(s).set(p.getUUID(), wallet - amount);
            d.put("guildbank:" + g, Long.toString(Math.addExact(bank, amount)));
        } else {
            if (!d.get("guild:" + g, "").equals(p.getUUID().toString())) { msg(p, "bsbeconomy.msg.guild.leader_withdraw"); return 0; }
            if (bank < amount) { msg(p, "bsbeconomy.msg.guild.bank_empty"); return 0; }
            d.put("guildbank:" + g, Long.toString(bank - amount));
            EconomyManager.data(s).set(p.getUUID(), Math.addExact(wallet, amount));
        }
        EconomyManager.sendBalance(s, p);
        msg(p, deposit ? "bsbeconomy.msg.guild.deposited" : "bsbeconomy.msg.guild.withdrawn", Money.format(amount));
        return 1;
    }

    private static int guildInfo(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s); String g = guildOf(d, p.getUUID());
        if (g == null) { msg(p, "bsbeconomy.msg.guild.none"); return 0; }
        long members = d.entries().entrySet().stream().filter(e -> e.getKey().startsWith("guildmember:") && e.getValue().equals(g)).count();
        msg(p, "bsbeconomy.msg.guild.info", d.get("guildname:" + g, g), members,
                Money.format(Long.parseLong(d.get("guildbank:" + g, "0"))), d.get("guild:" + g));
        return 1;
    }

    private static int guildTop(MinecraftServer s, ServerPlayer p) {
        List<String> rows = data(s).entries().entrySet().stream()
                .filter(e -> e.getKey().startsWith("guildbank:"))
                .sorted(Comparator.comparingLong((Map.Entry<String, String> e) -> Long.parseLong(e.getValue())).reversed())
                .limit(5)
                .map(e -> data(s).get("guildname:" + e.getKey().substring(10), e.getKey().substring(10)) + " - " + Money.format(Long.parseLong(e.getValue())))
                .toList();
        if (rows.isEmpty()) msg(p, "bsbeconomy.msg.guild.top_empty");
        else msg(p, "bsbeconomy.msg.guild.top", String.join(" | ", rows));
        return 1;
    }

    public static void recordSale(MinecraftServer s, ServerPlayer p, int items, long earned) {
        UltimateData d = data(s); UUID id = p.getUUID();
        d.put("quest:week:items:" + id, Long.toString(Long.parseLong(d.get("quest:week:items:" + id, "0")) + items));
        d.put("quest:month:earned:" + id, Long.toString(Long.parseLong(d.get("quest:month:earned:" + id, "0")) + earned));
        d.put("seasonxp:" + id, Long.toString(Long.parseLong(d.get("seasonxp:" + id, "0")) + Math.max(1, earned / 10)));
    }

    private static int seasonInfo(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        long xp = Long.parseLong(d.get("seasonxp:" + p.getUUID(), "0"));
        long tier = xp / 1000;
        msg(p, "bsbeconomy.msg.season.info", xp, tier);
        return 1;
    }

    private static int claimSeason(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s); UUID id = p.getUUID();
        long xp = Long.parseLong(d.get("seasonxp:" + id, "0"));
        long unlocked = xp / 1000;
        long claimed = Long.parseLong(d.get("seasonclaimed:" + id, "0"));
        if (claimed >= unlocked) { msg(p, "bsbeconomy.msg.season.none"); return 0; }
        long reward = 200L + (claimed + 1) * 50L;
        EconomyData eco = EconomyManager.data(s);
        eco.set(id, Math.addExact(eco.get(id), reward));
        d.put("seasonclaimed:" + id, Long.toString(claimed + 1));
        EconomyManager.sendBalance(s, p);
        msg(p, "bsbeconomy.msg.season.claimed", claimed + 1, Money.format(reward));
        return 1;
    }

    private static int questList(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s); UUID id = p.getUUID();
        long sold = Long.parseLong(d.get("quest:week:items:" + id, "0"));
        long earned = Long.parseLong(d.get("quest:month:earned:" + id, "0"));
        msg(p, "bsbeconomy.msg.quest.list", Math.min(sold, 100), Math.min(earned, 10_000));
        return 1;
    }

    private static int claimQuest(MinecraftServer s, ServerPlayer p, String period) {
        boolean weekly = period.equalsIgnoreCase("weekly");
        boolean monthly = period.equalsIgnoreCase("monthly");
        if (!weekly && !monthly) { msg(p, "bsbeconomy.msg.quest.usage"); return 0; }
        LocalDate now = LocalDate.now();
        String stamp = weekly ? now.get(WeekFields.ISO.weekBasedYear()) + "-W" + now.get(WeekFields.ISO.weekOfWeekBasedYear()) : now.getYear() + "-" + now.getMonthValue();
        UltimateData d = data(s); UUID id = p.getUUID();
        String key = "questclaim:" + period.toLowerCase(Locale.ROOT) + ":" + id;
        if (stamp.equals(d.get(key))) { msg(p, "bsbeconomy.msg.quest.already"); return 0; }
        long progress = Long.parseLong(d.get(weekly ? "quest:week:items:" + id : "quest:month:earned:" + id, "0"));
        long required = weekly ? 100 : 10_000;
        if (progress < required) { msg(p, "bsbeconomy.msg.quest.incomplete", progress, required); return 0; }
        long reward = weekly ? 500 : 2_500;
        EconomyData eco = EconomyManager.data(s);
        eco.set(id, Math.addExact(eco.get(id), reward));
        d.put(key, stamp);
        d.put(weekly ? "quest:week:items:" + id : "quest:month:earned:" + id, "0");
        EconomyManager.sendBalance(s, p);
        ProgressManager.addXp(s, p, weekly ? 100 : 500);
        msg(p, "bsbeconomy.msg.quest.claimed", Money.format(reward));
        return 1;
    }

    private static int spinWheel(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        long day = LocalDate.now().toEpochDay();
        String key = "wheel:" + p.getUUID();
        if (Long.toString(day).equals(d.get(key))) {
            msg(p, "bsbeconomy.msg.wheel.used");
            EconomyManager.send(p, new Packets.WheelResult(-1, 0L, false));
            return 0;
        }
        boolean jackpot = RANDOM.nextInt(WheelDef.JACKPOT_ODDS) == 0;
        int segment;
        if (jackpot) {
            segment = WheelDef.indexOf(WheelDef.JACKPOT);
        } else {
            int total = 0;
            for (int c : WheelDef.CHANCE) total += c;
            int roll = RANDOM.nextInt(total), acc = 0;
            segment = 0;
            for (int i = 0; i < WheelDef.CHANCE.length; i++) { acc += WheelDef.CHANCE[i]; if (roll < acc && WheelDef.CHANCE[i] > 0) { segment = i; break; } }
        }
        long prize = WheelDef.PRIZES[segment];
        d.put(key, Long.toString(day));
        String historyKey = "wheel:history:" + p.getUUID();
        String history = d.get(historyKey, "");
        String entry = LocalDate.now() + "=" + prize;
        String[] old = history.isEmpty() ? new String[0] : history.split("\\|");
        List<String> next = new ArrayList<>(); next.add(entry);
        for (int i = 0; i < Math.min(9, old.length); i++) next.add(old[i]);
        d.put(historyKey, String.join("|", next));
        EconomyData eco = EconomyManager.data(s);
        UltimateExpansionManager.recordBalance(s, p.getUUID(), "Wheel: +" + prize);
        eco.set(p.getUUID(), Math.addExact(eco.get(p.getUUID()), prize));
        EconomyManager.send(p, new Packets.WheelResult(segment, prize, jackpot));
        EconomyManager.sendBalance(s, p); ProgressManager.addXp(s, p, 10);
        if (jackpot) {
            for (ServerPlayer x : s.getPlayerList().getPlayers())
                x.sendSystemMessage(Component.translatable("bsbeconomy.msg.wheel.jackpot_broadcast", p.getName().getString(), Money.format(prize)));
        } else {
            msg(p, "bsbeconomy.msg.wheel.won", Money.format(prize));
        }
        return 1;
    }

    private static int lottoInfo(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        long jackpot = Long.parseLong(d.get("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT)));
        msg(p, "bsbeconomy.msg.lotto.info1", Money.format(jackpot), Money.format(LOTTO_TICKET_COST));
        msg(p, "bsbeconomy.msg.lotto.info2");
        String last = d.get("lotto:last_draw");
        if (last == null || last.isEmpty()) msg(p, "bsbeconomy.msg.lotto.last_none");
        else msg(p, "bsbeconomy.msg.lotto.last", last);
        return 1;
    }

    private static int wheelHistory(MinecraftServer s, ServerPlayer p) {
        String history = data(s).get("wheel:history:" + p.getUUID(), "");
        if (history.isEmpty()) msg(p, "bsbeconomy.msg.wheel.history_empty");
        else msg(p, "bsbeconomy.msg.wheel.history", history.replace("|", " · "));
        return 1;
    }

    private static int lottoHistory(MinecraftServer s, ServerPlayer p) {
        String history = data(s).get("lotto:history", "");
        if (history.isEmpty()) msg(p, "bsbeconomy.msg.lotto.history_empty");
        else msg(p, "bsbeconomy.msg.lotto.history", history.replace("\n", " | "));
        return 1;
    }

    private static int lottoWinners(MinecraftServer s, ServerPlayer p) {
        String winners = data(s).get("lotto:last_winners");
        if (winners == null || winners.isEmpty()) msg(p, "bsbeconomy.msg.lotto.winners_none");
        else msg(p, "bsbeconomy.msg.lotto.winners", winners);
        return 1;
    }

    private static int lottoHelp(ServerPlayer p) {
        msg(p, "bsbeconomy.msg.lotto.help1");
        msg(p, "bsbeconomy.msg.lotto.help2");
        msg(p, "bsbeconomy.msg.lotto.help3");
        msg(p, "bsbeconomy.msg.lotto.help4");
        return 1;
    }

    private static int buyTicket(MinecraftServer s, ServerPlayer p, int chosenNumber) {
        UltimateData d = data(s); EconomyData eco = EconomyManager.data(s); long balance = eco.get(p.getUUID());
        if (balance < LOTTO_TICKET_COST) { msg(p, "bsbeconomy.msg.lotto.not_enough", Money.format(LOTTO_TICKET_COST)); return 0; }
        int number = chosenNumber == 0 ? RANDOM.nextInt(49) + 1 : chosenNumber;
        eco.set(p.getUUID(), balance - LOTTO_TICKET_COST);
        long jackpot = Long.parseLong(d.get("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT)));
        d.put("lotto:jackpot", Long.toString(Math.addExact(jackpot, LOTTO_TICKET_COST)));
        String key = "lotto:tickets:" + p.getUUID();
        d.put(key, d.get(key, "") + number + ",");
        EconomyManager.sendBalance(s, p);
        msg(p, "bsbeconomy.msg.lotto.bought", number);
        return 1;
    }

    private static void tickWeeklyLotto(MinecraftServer s) {
        LocalDate now = LocalDate.now();
        String week = now.get(WeekFields.ISO.weekBasedYear()) + "-W" + now.get(WeekFields.ISO.weekOfWeekBasedYear());
        UltimateData d = data(s); String last = d.get("lotto:last_week", "");
        if (last.isEmpty()) { d.put("lotto:last_week", week); return; }
        if (!last.equals(week)) {
            boolean tickets = d.entries().keySet().stream().anyMatch(k -> k.startsWith("lotto:tickets:"));
            d.put("lotto:last_week", week);
            if (tickets) drawLotto(s);
            else d.put("lotto:last_draw", now + " - 0 tickets");
        }
    }

    private static int drawLotto(MinecraftServer s) {
        UltimateData d = data(s); int winning = RANDOM.nextInt(49) + 1; List<UUID> winners = new ArrayList<>();
        for (var ticketEntry : d.entries().entrySet()) {
            if (!ticketEntry.getKey().startsWith("lotto:tickets:")) continue;
            for (String ticket : ticketEntry.getValue().split(",")) {
                if (ticket.equals(Integer.toString(winning))) {
                    try { winners.add(UUID.fromString(ticketEntry.getKey().substring("lotto:tickets:".length()))); } catch (IllegalArgumentException ignored) {}
                    break;
                }
            }
        }
        long jackpot = Long.parseLong(d.get("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT)));
        String outcome = LocalDate.now() + " - #" + winning + " (" + winners.size() + ")";
        if (!winners.isEmpty()) {
            long share = jackpot / winners.size(); EconomyData eco = EconomyManager.data(s);
            for (UUID winnerId : winners) {
                eco.set(winnerId, Math.addExact(eco.get(winnerId), share));
                ServerPlayer online = s.getPlayerList().getPlayer(winnerId);
                if (online != null) { EconomyManager.sendBalance(s, online); msg(online, "bsbeconomy.msg.lotto.won", winning, Money.format(share)); }
            }
            d.put("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT));
        }
        d.put("lotto:last_draw", outcome);
        if (!winners.isEmpty()) {
            List<String> winnerNames = new ArrayList<>();
            for (UUID winnerId : winners) {
                ServerPlayer onlineWinner = s.getPlayerList().getPlayer(winnerId);
                winnerNames.add(onlineWinner != null ? onlineWinner.getName().getString() : winnerId.toString());
            }
            d.put("lotto:last_winners", String.join(", ", winnerNames));
        } else {
            d.remove("lotto:last_winners");
        }
        String oldHistory = d.get("lotto:history", "");
        d.put("lotto:history", outcome + (oldHistory.isEmpty() ? "" : "\n" + oldHistory));
        for (ServerPlayer online : s.getPlayerList().getPlayers()) {
            msg(online, winners.isEmpty() ? "bsbeconomy.msg.lotto.draw_none" : "bsbeconomy.msg.lotto.draw_win", winning, winners.size());
        }
        for (String key : new ArrayList<>(d.entries().keySet())) if (key.startsWith("lotto:tickets:")) d.remove(key);
        return 1;
    }

    // ------------------------------------------------------------------ Combat / Homes / Admin-Teleport / Minispiel

    private static String colorKey(UUID id, String name) { return "homecolor:" + id + ":" + name.toLowerCase(Locale.ROOT); }

    public static boolean inCombat(ServerPlayer p) {
        Long until = COMBAT_UNTIL.get(p.getUUID());
        return until != null && until > System.currentTimeMillis();
    }

    public static int combatSeconds(ServerPlayer p) {
        Long until = COMBAT_UNTIL.get(p.getUUID());
        return until == null ? 0 : (int) Math.max(0L, (until - System.currentTimeMillis() + 999L) / 1000L);
    }

    /** Kampf = der Spieler hat Schaden genommen (Gegner, Mobs, Explosionen). */
    private static void tickCombat(MinecraftServer server) {
        long now = System.currentTimeMillis();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            float hp = p.getHealth();
            Float last = LAST_HEALTH.put(p.getUUID(), hp);
            if (last != null && hp < last - 0.01f && !p.isSpectator()) COMBAT_UNTIL.put(p.getUUID(), now + COMBAT_MS);
        }
        LAST_HEALTH.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
    }

    private static String sanitizeName(String raw) {
        String n = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        return n.length() > 16 ? n.substring(0, 16) : n;
    }

    private static List<String> homeNames(MinecraftServer s, UUID id) {
        String prefix = "home:" + id + ":";
        return data(s).entries().keySet().stream().filter(k -> k.startsWith(prefix)).map(k -> k.substring(prefix.length())).sorted().toList();
    }

    public static void sendHomes(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        List<Packets.HomeEntry> list = new ArrayList<>();
        for (String name : homeNames(s, p.getUUID())) {
            String value = d.get(homeKey(p.getUUID(), name));
            if (value == null) continue;
            try {
                String[] a = value.split("\\|");
                int color = Integer.parseInt(d.get(colorKey(p.getUUID(), name), "0"));
                list.add(new Packets.HomeEntry(name, color, (int) Math.floor(Double.parseDouble(a[1])), (int) Math.floor(Double.parseDouble(a[2])), (int) Math.floor(Double.parseDouble(a[3])), a[0]));
            } catch (Exception ignored) { /* kaputter Eintrag wird uebersprungen */ }
        }
        EconomyManager.send(p, new Packets.HomeSync(list, combatSeconds(p), p.isSpectator() && SPECTATE_RETURN.containsKey(p.getUUID())));
    }

    private static void registerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(Packets.WheelSpin.TYPE, (payload, context) -> spinWheel(context.server(), context.player()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.HomeSave.TYPE, (payload, context) -> {
            MinecraftServer s = context.server(); ServerPlayer p = context.player();
            String name = sanitizeName(payload.name());
            if (name.isEmpty()) {
                List<String> have = homeNames(s, p.getUUID());
                for (int i = 1; i <= MAX_HOMES + 1 && name.isEmpty(); i++) if (!have.contains("home" + i) && !have.contains("haus" + i)) name = "home" + i;
                if (name.isEmpty()) name = "home" + (MAX_HOMES + 1);
            }
            if (p.isSpectator()) { msg(p, "bsbeconomy.msg.home.spectator"); return; }
            setHome(s, p, name);
        });
        ServerPlayNetworking.registerGlobalReceiver(Packets.HomeTeleport.TYPE, (payload, context) -> teleportHome(context.server(), context.player(), sanitizeName(payload.name())));
        ServerPlayNetworking.registerGlobalReceiver(Packets.HomeDelete.TYPE, (payload, context) -> deleteHome(context.server(), context.player(), sanitizeName(payload.name())));
        ServerPlayNetworking.registerGlobalReceiver(Packets.HomeColor.TYPE, (payload, context) -> {
            String name = sanitizeName(payload.name());
            if (data(context.server()).get(homeKey(context.player().getUUID(), name)) == null) return;
            int c = Math.max(0, Math.min(7, payload.color()));
            data(context.server()).put(colorKey(context.player().getUUID(), name), Integer.toString(c));
            sendHomes(context.server(), context.player());
        });
        ServerPlayNetworking.registerGlobalReceiver(Packets.AdminTeleport.TYPE, (payload, context) -> adminTeleport(context.server(), context.player(), payload.target()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.SpectateExit.TYPE, (payload, context) -> spectateExit(context.server(), context.player()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.MiniGameScore.TYPE, (payload, context) -> miniGameScore(context.server(), context.player(), payload.game(), payload.score()));
    }

    /** Nur Admin/Owner: ohne Genehmigung zum Spieler und danach in den Zuschauermodus. Rang wird serverseitig geprueft. */
    private static void adminTeleport(MinecraftServer s, ServerPlayer admin, UUID targetId) {
        if (SocialManager.rank(s, admin.getUUID()) < 1) return;
        ServerPlayer target = s.getPlayerList().getPlayer(targetId);
        if (target == null) { EconomyManager.notifyTr(admin, "bsbeconomy.notify.title.admin", "bsbeconomy.notify.player_not_online"); return; }
        if (target == admin) return;
        if (!SPECTATE_RETURN.containsKey(admin.getUUID())) {
            SPECTATE_RETURN.put(admin.getUUID(), pos(admin));
            SPECTATE_WAS_CREATIVE.put(admin.getUUID(), admin.isCreative());
        }
        ServerLevel level = (ServerLevel) target.level();
        admin.teleportTo(level, target.getX(), target.getY(), target.getZ(), Set.<Relative>of(), target.getYRot(), target.getXRot(), true);
        admin.setGameMode(GameType.SPECTATOR);
        EconomyManager.notifyTr(admin, "bsbeconomy.notify.title.spectate", "bsbeconomy.notify.spectate_start", target.getName().getString());
        sendHomes(s, admin);
        BSBEconomy.LOGGER.info("Admin-Teleport: {} -> {}", admin.getName().getString(), target.getName().getString());
    }

    private static void spectateExit(MinecraftServer s, ServerPlayer p) {
        String back = SPECTATE_RETURN.remove(p.getUUID());
        Boolean creative = SPECTATE_WAS_CREATIVE.remove(p.getUUID());
        if (back == null) return;
        try {
            String[] a = back.split("\\|");
            ServerLevel level = s.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(a[0])));
            if (level != null) p.teleportTo(level, Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]), Set.<Relative>of(), Float.parseFloat(a[4]), Float.parseFloat(a[5]), true);
        } catch (Exception ignored) { /* bleibt am aktuellen Ort */ }
        p.setGameMode(Boolean.TRUE.equals(creative) ? GameType.CREATIVE : GameType.SURVIVAL);
        EconomyManager.notifyTr(p, "bsbeconomy.notify.title.spectate", "bsbeconomy.notify.spectate_end");
        sendHomes(s, p);
    }

    /** Kleine, begrenzte Belohnung fuer das Minispiel (Cooldown und Obergrenze serverseitig). */
    private static void miniGameScore(MinecraftServer s, ServerPlayer p, int game, int score) {
        if (score <= 0) return;
        long now = System.currentTimeMillis();
        Long last = MINIGAME_LAST.get(p.getUUID());
        if (last != null && now - last < MINIGAME_COOLDOWN_MS) {
            long wait = (MINIGAME_COOLDOWN_MS - (now - last) + 999L) / 1000L;
            EconomyManager.notifyTr(p, "bsbeconomy.notify.title.minigame", "bsbeconomy.notify.minigame_cooldown", wait);
            return;
        }
        long reward = Math.min(MINIGAME_MAX_REWARD, Math.max(1L, score / 2L));
        MINIGAME_LAST.put(p.getUUID(), now);
        EconomyData eco = EconomyManager.data(s);
        UltimateExpansionManager.recordBalance(s, p.getUUID(), "Minigame: +" + reward);
        eco.set(p.getUUID(), Math.addExact(eco.get(p.getUUID()), reward));
        EconomyManager.sendBalance(s, p);
        ProgressManager.addXp(s, p, 5);
        EconomyManager.notifyTr(p, "bsbeconomy.notify.title.minigame", "bsbeconomy.notify.minigame_reward", score, Money.format(reward));
    }
}
