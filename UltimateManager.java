package com.bsbeconomy;

import com.mojang.brigadier.arguments.StringArgumentType;
import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;

/** Erste serverseitige Ultimate-Systeme. Alle Kontobewegungen werden serverseitig validiert. */
public final class UltimateManager {
    private UltimateManager() {}
    private static final Random RANDOM = new Random();
    private record PendingTeleport(String encoded, boolean paid, double x, double y, double z, int ticks) {}
    private static final Map<UUID, PendingTeleport> PENDING_TP = new HashMap<>();
    private static final long HOME_BASE_COST = 25;
    private static final long WHEEL_MAX_REWARD = 750;
    private static final long LOTTO_TICKET_COST = 100;
    private static final long LOTTO_START_JACKPOT = 5_000;
    private static int lottoTickCounter = 0;

    public static UltimateData data(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(UltimateData.TYPE);
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            tickTeleports(server);
            if (++lottoTickCounter >= 1200) { lottoTickCounter = 0; tickWeeklyLotto(server); }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("home")
                    .then(Commands.literal("set").then(Commands.argument("name", StringArgumentType.word()).executes(c -> setHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("list").executes(c -> listHomes(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("tp").then(Commands.argument("name", StringArgumentType.word()).executes(c -> teleportHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("delete").then(Commands.argument("name", StringArgumentType.word()).executes(c -> deleteHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name"))))));

            dispatcher.register(Commands.literal("warp")
                    .then(Commands.literal("list").executes(c -> listWarps(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("tp").then(Commands.argument("name", StringArgumentType.word()).executes(c -> teleportWarp(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("set").requires(s -> s.hasPermission(2)).then(Commands.argument("name", StringArgumentType.word()).executes(c -> setWarp(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("delete").requires(s -> s.hasPermission(2)).then(Commands.argument("name", StringArgumentType.word()).executes(c -> deleteWarp(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name"))))));

            dispatcher.register(Commands.literal("guild")
                    .then(Commands.literal("create").then(Commands.argument("name", StringArgumentType.word()).executes(c -> createGuild(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("invite").then(Commands.argument("player", EntityArgument.player()).executes(c -> inviteGuild(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player")))))
                    .then(Commands.literal("accept").then(Commands.argument("name", StringArgumentType.word()).executes(c -> joinGuild(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("leave").executes(c -> leaveGuild(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("deposit").then(Commands.argument("amount", com.mojang.brigadier.arguments.LongArgumentType.longArg(1)).executes(c -> guildMoney(c.getSource().getServer(), c.getSource().getPlayerOrException(), com.mojang.brigadier.arguments.LongArgumentType.getLong(c, "amount"), true))))
                    .then(Commands.literal("withdraw").then(Commands.argument("amount", com.mojang.brigadier.arguments.LongArgumentType.longArg(1)).executes(c -> guildMoney(c.getSource().getServer(), c.getSource().getPlayerOrException(), com.mojang.brigadier.arguments.LongArgumentType.getLong(c, "amount"), false))))
                    .then(Commands.literal("top").executes(c -> guildTop(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("info").executes(c -> guildInfo(c.getSource().getServer(), c.getSource().getPlayerOrException()))));

            dispatcher.register(Commands.literal("season").then(Commands.literal("info").executes(c -> seasonInfo(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("claim").executes(c -> claimSeason(c.getSource().getServer(), c.getSource().getPlayerOrException()))));
            dispatcher.register(Commands.literal("quest").then(Commands.literal("list").executes(c -> questList(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("claim").then(Commands.argument("period", StringArgumentType.word()).executes(c -> claimQuest(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "period"))))));
            dispatcher.register(Commands.literal("wheel")
                    .then(Commands.literal("spin").executes(c -> spinWheel(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("history").executes(c -> wheelHistory(c.getSource().getServer(), c.getSource().getPlayerOrException()))));
            dispatcher.register(Commands.literal("lotto").then(Commands.literal("info").executes(c -> lottoInfo(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("help").executes(c -> lottoHelp(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("history").executes(c -> lottoHistory(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("winners").executes(c -> lottoWinners(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("buy").executes(c -> buyTicket(c.getSource().getServer(), c.getSource().getPlayerOrException(), 0))
                        .then(Commands.argument("number", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 49))
                            .executes(c -> buyTicket(c.getSource().getServer(), c.getSource().getPlayerOrException(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "number")))))
                    .then(Commands.literal("draw").requires(s -> s.hasPermission(2)).executes(c -> drawLotto(c.getSource().getServer(), c.getSource().getPlayerOrException()))));
        });
    }

    private static String homeKey(UUID id, String name) { return "home:" + id + ":" + name.toLowerCase(Locale.ROOT); }
    private static String pos(ServerPlayer p) { return p.level().dimension().location() + "|" + p.getX() + "|" + p.getY() + "|" + p.getZ() + "|" + p.getYRot() + "|" + p.getXRot(); }
    private static void msg(ServerPlayer p, String s) { p.sendSystemMessage(Component.literal("§6[BSBEconomy] §f" + s)); }

    private static int setHome(MinecraftServer s, ServerPlayer p, String name) {
        UltimateData d = data(s); String key = homeKey(p.getUUID(), name);
        long count = d.entries().keySet().stream().filter(k -> k.startsWith("home:" + p.getUUID() + ":")).count();
        if (d.get(key) == null && count >= 5) { msg(p, "Du kannst maximal 5 Homes speichern."); return 0; }
        d.put(key, pos(p)); msg(p, "Home '" + name + "' gespeichert."); return 1;
    }
    private static int listHomes(MinecraftServer s, ServerPlayer p) {
        String prefix = "home:" + p.getUUID() + ":"; List<String> names = data(s).entries().keySet().stream().filter(k -> k.startsWith(prefix)).map(k -> k.substring(prefix.length())).sorted().toList();
        msg(p, names.isEmpty() ? "Du hast noch keine Homes. Nutze /home set <name>." : "Deine Homes: " + String.join(", ", names)); return 1;
    }
    private static int deleteHome(MinecraftServer s, ServerPlayer p, String name) { UltimateData d = data(s); String key = homeKey(p.getUUID(), name); if (d.get(key) == null) { msg(p, "Dieses Home existiert nicht."); return 0; } d.remove(key); msg(p, "Home gelöscht."); return 1; }
    private static int teleportHome(MinecraftServer s, ServerPlayer p, String name) {
        String value = data(s).get(homeKey(p.getUUID(), name)); if (value == null) { msg(p, "Home nicht gefunden. /home list"); return 0; }
        return teleport(s, p, value, true);
    }
    private static int setWarp(MinecraftServer s, ServerPlayer p, String name) { data(s).put("warp:" + name.toLowerCase(Locale.ROOT), pos(p)); msg(p, "Warp '" + name + "' gesetzt."); return 1; }
    private static int deleteWarp(MinecraftServer s, ServerPlayer p, String name) { data(s).remove("warp:" + name.toLowerCase(Locale.ROOT)); msg(p, "Warp entfernt, falls vorhanden."); return 1; }
    private static int listWarps(MinecraftServer s, ServerPlayer p) { List<String> names = data(s).entries().keySet().stream().filter(k -> k.startsWith("warp:")).map(k -> k.substring(5)).sorted().toList(); msg(p, names.isEmpty() ? "Noch keine öffentlichen Warps gesetzt." : "Warps: " + String.join(", ", names)); return 1; }
    private static int teleportWarp(MinecraftServer s, ServerPlayer p, String name) { String value = data(s).get("warp:" + name.toLowerCase(Locale.ROOT)); if (value == null) { msg(p, "Warp nicht gefunden."); return 0; } return teleport(s, p, value, false); }
    private static int teleport(MinecraftServer s, ServerPlayer p, String encoded, boolean paid) {
        try {
            String[] a = encoded.split("\\|");
            ResourceLocation loc = ResourceLocation.parse(a[0]);
            ServerLevel level = s.getLevel(ResourceKey.create(Registries.DIMENSION, loc));
            if (level == null) { msg(p, "Die gespeicherte Dimension ist nicht verfügbar."); return 0; }
            double x = Double.parseDouble(a[1]), y = Double.parseDouble(a[2]), z = Double.parseDouble(a[3]);
            long cost = paid ? Math.max(HOME_BASE_COST, Math.round(Math.sqrt(p.distanceToSqr(x, y, z)) * 0.5)) : 0;
            if (EconomyManager.data(s).get(p.getUUID()) < cost) { msg(p, "Teleport kostet " + Money.format(cost) + ". Dein Guthaben reicht nicht."); return 0; }
            PENDING_TP.put(p.getUUID(), new PendingTeleport(encoded, paid, p.getX(), p.getY(), p.getZ(), 60));
            msg(p, "Teleport startet in 3 Sekunden. Bewege dich nicht – Kosten: " + Money.format(cost) + ".");
            return 1;
        } catch (Exception ex) { msg(p, "Teleport fehlgeschlagen: gespeicherter Ort ist ungültig."); BSBEconomy.LOGGER.warn("Ungültiger BSBEconomy-Teleport", ex); return 0; }
    }

    private static void tickTeleports(MinecraftServer server) {
        var iterator = PENDING_TP.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            PendingTeleport pending = entry.getValue();
            if (player == null) { iterator.remove(); continue; }
            if (player.distanceToSqr(pending.x(), pending.y(), pending.z()) > 0.16) {
                msg(player, "Teleport abgebrochen – du hast dich bewegt."); iterator.remove(); continue;
            }
            int left = pending.ticks() - 1;
            if (left > 0) { entry.setValue(new PendingTeleport(pending.encoded(), pending.paid(), pending.x(), pending.y(), pending.z(), left)); continue; }
            iterator.remove();
            try {
                String[] a = pending.encoded().split("\\|");
                ResourceLocation loc = ResourceLocation.parse(a[0]);
                ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, loc));
                if (level == null) { msg(player, "Teleport-Ziel ist nicht verfügbar."); continue; }
                double x = Double.parseDouble(a[1]), y = Double.parseDouble(a[2]), z = Double.parseDouble(a[3]);
                long cost = pending.paid() ? Math.max(HOME_BASE_COST, Math.round(Math.sqrt(player.distanceToSqr(x, y, z)) * 0.5)) : 0;
                EconomyData eco = EconomyManager.data(server);
                if (eco.get(player.getUUID()) < cost) { msg(player, "Teleport abgebrochen – Guthaben reicht nicht mehr."); continue; }
                if (cost > 0) eco.set(player.getUUID(), eco.get(player.getUUID()) - cost);
                player.teleportTo(level, x, y, z, Set.<Relative>of(), Float.parseFloat(a[4]), Float.parseFloat(a[5]), true);
                EconomyManager.sendBalance(server, player);
                msg(player, "Teleport erfolgreich" + (cost > 0 ? " – bezahlt: " + Money.format(cost) : " – kostenlos") + ".");
            } catch (Exception ex) { msg(player, "Teleport fehlgeschlagen."); }
        }
    }

    private static String guildOf(UltimateData d, UUID id) { return d.get("guildmember:" + id); }
    private static int createGuild(MinecraftServer s, ServerPlayer p, String name) {
        UltimateData d = data(s); if (guildOf(d, p.getUUID()) != null) { msg(p, "Du bist bereits in einer Gilde."); return 0; }
        String n = name.toLowerCase(Locale.ROOT); if (n.length() < 3 || n.length() > 16 || d.get("guild:" + n) != null) { msg(p, "Name ungültig oder bereits vergeben (3–16 Zeichen). "); return 0; }
        d.put("guild:" + n, p.getUUID().toString()); d.put("guildmember:" + p.getUUID(), n); d.put("guildbank:" + n, "0"); d.put("guildname:" + n, name); msg(p, "Gilde '" + name + "' erstellt. Du bist Anführer."); return 1;
    }
    private static int inviteGuild(MinecraftServer s, ServerPlayer p, ServerPlayer target) {
        UltimateData d = data(s); String g = guildOf(d, p.getUUID()); if (g == null || !d.get("guild:" + g, "").equals(p.getUUID().toString())) { msg(p, "Nur der Gilden-Anführer kann aktuell einladen."); return 0; }
        d.put("guildinvite:" + target.getUUID(), g); msg(target, "Du wurdest in die Gilde '" + d.get("guildname:" + g, g) + "' eingeladen. Nutze /guild accept " + g + "."); msg(p, "Einladung gesendet."); return 1;
    }
    private static int joinGuild(MinecraftServer s, ServerPlayer p, String name) {
        UltimateData d = data(s); String g = name.toLowerCase(Locale.ROOT); if (guildOf(d, p.getUUID()) != null || !g.equals(d.get("guildinvite:" + p.getUUID()))) { msg(p, "Keine passende Einladung vorhanden oder du bist schon in einer Gilde."); return 0; }
        d.put("guildmember:" + p.getUUID(), g); d.remove("guildinvite:" + p.getUUID()); msg(p, "Du bist der Gilde beigetreten."); return 1;
    }
    private static int leaveGuild(MinecraftServer s, ServerPlayer p) { UltimateData d = data(s); String g = guildOf(d, p.getUUID()); if (g == null) { msg(p, "Du bist in keiner Gilde."); return 0; } if (d.get("guild:" + g, "").equals(p.getUUID().toString())) { msg(p, "Der Anführer muss die Gilde zuerst übertragen oder auflösen."); return 0; } d.remove("guildmember:" + p.getUUID()); msg(p, "Du hast die Gilde verlassen."); return 1; }
    private static int guildMoney(MinecraftServer s, ServerPlayer p, long amount, boolean deposit) {
        UltimateData d = data(s); String g = guildOf(d, p.getUUID()); if (g == null) { msg(p, "Du bist in keiner Gilde."); return 0; }
        long wallet = EconomyManager.data(s).get(p.getUUID()), bank = Long.parseLong(d.get("guildbank:" + g, "0"));
        if (deposit) { if (wallet < amount) { msg(p, "Nicht genug Guthaben."); return 0; } EconomyManager.data(s).set(p.getUUID(), wallet - amount); d.put("guildbank:" + g, Long.toString(Math.addExact(bank, amount))); }
        else { if (!d.get("guild:" + g, "").equals(p.getUUID().toString())) { msg(p, "Nur der Anführer darf Geld abheben."); return 0; } if (bank < amount) { msg(p, "Die Gildenbank hat nicht genug Guthaben."); return 0; } d.put("guildbank:" + g, Long.toString(bank - amount)); EconomyManager.data(s).set(p.getUUID(), Math.addExact(wallet, amount)); }
        EconomyManager.sendBalance(s, p); msg(p, (deposit ? "Eingezahlt: " : "Abgehoben: ") + Money.format(amount)); return 1;
    }
    private static int guildInfo(MinecraftServer s, ServerPlayer p) { UltimateData d = data(s); String g = guildOf(d, p.getUUID()); if (g == null) { msg(p, "Du bist in keiner Gilde."); return 0; } long members = d.entries().entrySet().stream().filter(e -> e.getKey().startsWith("guildmember:") && e.getValue().equals(g)).count(); msg(p, d.get("guildname:" + g, g) + " | Mitglieder: " + members + " | Bank: " + Money.format(Long.parseLong(d.get("guildbank:" + g, "0"))) + " | Anführer: " + d.get("guild:" + g)); return 1; }
    private static int guildTop(MinecraftServer s, ServerPlayer p) { List<String> rows = data(s).entries().entrySet().stream().filter(e -> e.getKey().startsWith("guildbank:")).sorted(Comparator.comparingLong((java.util.Map.Entry<String,String> e) -> Long.parseLong(e.getValue())).reversed()).limit(5).map(e -> data(s).get("guildname:" + e.getKey().substring(10), e.getKey().substring(10)) + " – " + Money.format(Long.parseLong(e.getValue()))).toList(); msg(p, rows.isEmpty() ? "Noch keine Gilden." : "Gilden-Bestenliste: " + String.join(" | ", rows)); return 1; }

    public static void recordSale(MinecraftServer s, ServerPlayer p, int items, long earned) {
        UltimateData d = data(s); UUID id = p.getUUID();
        d.put("quest:week:items:" + id, Long.toString(Long.parseLong(d.get("quest:week:items:" + id, "0")) + items));
        d.put("quest:month:earned:" + id, Long.toString(Long.parseLong(d.get("quest:month:earned:" + id, "0")) + earned));
        d.put("seasonxp:" + id, Long.toString(Long.parseLong(d.get("seasonxp:" + id, "0")) + Math.max(1, earned / 10)));
    }
    private static int seasonInfo(MinecraftServer s, ServerPlayer p) { UltimateData d = data(s); long xp = Long.parseLong(d.get("seasonxp:" + p.getUUID(), "0")); long tier = xp / 1000; msg(p, "Saisonpass – Saison 1 | XP: " + xp + " | Freigeschaltete Stufen: " + tier + " | /season claim holt deine nächste freie Belohnung ab."); return 1; }
    private static int claimSeason(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s); UUID id = p.getUUID(); long xp = Long.parseLong(d.get("seasonxp:" + id, "0")); long unlocked = xp / 1000; long claimed = Long.parseLong(d.get("seasonclaimed:" + id, "0"));
        if (claimed >= unlocked) { msg(p, "Noch keine neue Saison-Belohnung freigeschaltet. Sammle Saison-XP durch Verkäufe."); return 0; }
        long reward = 200L + (claimed + 1) * 50L; EconomyData eco = EconomyManager.data(s); eco.set(id, Math.addExact(eco.get(id), reward)); d.put("seasonclaimed:" + id, Long.toString(claimed + 1)); EconomyManager.sendBalance(s, p); msg(p, "Saison-Stufe " + (claimed + 1) + " abgeholt: " + Money.format(reward) + "!"); return 1;
    }
    private static int questList(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s); UUID id = p.getUUID(); long sold = Long.parseLong(d.get("quest:week:items:" + id, "0")); long earned = Long.parseLong(d.get("quest:month:earned:" + id, "0"));
        msg(p, "Wochenquest: 100 Items verkaufen (" + Math.min(sold, 100) + "/100, Belohnung 500). Monatsquest: 10.000 Münzen durch Verkäufe verdienen (" + Math.min(earned, 10_000) + "/10.000, Belohnung 2.500)."); return 1;
    }
    private static int claimQuest(MinecraftServer s, ServerPlayer p, String period) {
        boolean weekly = period.equalsIgnoreCase("weekly"); boolean monthly = period.equalsIgnoreCase("monthly");
        if (!weekly && !monthly) { msg(p, "Nutze /quest claim weekly oder /quest claim monthly."); return 0; }
        LocalDate now = LocalDate.now(); String stamp = weekly ? now.get(WeekFields.ISO.weekBasedYear()) + "-W" + now.get(WeekFields.ISO.weekOfWeekBasedYear()) : now.getYear() + "-" + now.getMonthValue();
        UltimateData d = data(s); UUID id = p.getUUID(); String key = "questclaim:" + period.toLowerCase(Locale.ROOT) + ":" + id;
        if (stamp.equals(d.get(key))) { msg(p, "Diese Quest-Belohnung hast du in diesem Zeitraum bereits abgeholt."); return 0; }
        long progress = Long.parseLong(d.get(weekly ? "quest:week:items:" + id : "quest:month:earned:" + id, "0")); long required = weekly ? 100 : 10_000;
        if (progress < required) { msg(p, "Quest noch nicht abgeschlossen. Fortschritt: " + progress + "/" + required + "."); return 0; }
        long reward = weekly ? 500 : 2_500; EconomyData eco = EconomyManager.data(s); eco.set(id, Math.addExact(eco.get(id), reward)); d.put(key, stamp); d.put(weekly ? "quest:week:items:" + id : "quest:month:earned:" + id, "0"); EconomyManager.sendBalance(s, p); ProgressManager.addXp(s, p, weekly ? 100 : 500); msg(p, "Quest abgeschlossen! Belohnung: " + Money.format(reward) + " + Saison-XP."); return 1;
    }

    private static int spinWheel(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        long day = LocalDate.now().toEpochDay();
        String key = "wheel:" + p.getUUID();
        if (Long.toString(day).equals(d.get(key))) { msg(p, "Dein Gratis-Dreh ist bereits verbraucht. Komm morgen wieder!"); return 0; }
        long[] rewards = {25, 50, 75, 100, 150, 250, 500, WHEEL_MAX_REWARD};
        boolean jackpot = RANDOM.nextInt(250) == 0;
        long prize = jackpot ? 10_000L : rewards[RANDOM.nextInt(rewards.length)];
        d.put(key, Long.toString(day));
        String historyKey = "wheel:history:" + p.getUUID();
        String history = d.get(historyKey, "");
        String entry = LocalDate.now() + "=" + prize;
        String[] old = history.isEmpty() ? new String[0] : history.split("\\|");
        List<String> next = new ArrayList<>(); next.add(entry);
        for (int i = 0; i < Math.min(9, old.length); i++) next.add(old[i]);
        d.put(historyKey, String.join("|", next));
        EconomyData eco = EconomyManager.data(s);
        eco.set(p.getUUID(), Math.addExact(eco.get(p.getUUID()), prize));
        EconomyManager.sendBalance(s, p); ProgressManager.addXp(s, p, 10);
        msg(p, jackpot ? "JACKPOT! Glücksrad: " + Money.format(prize) + " gewonnen!" : "Glücksrad: Du hast " + Money.format(prize) + " gewonnen!");
        return 1;
    }
    private static int lottoInfo(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s); long jackpot = Long.parseLong(d.get("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT)));
        msg(p, "Lotto-Jackpot: " + Money.format(jackpot) + " | Ticket: " + Money.format(LOTTO_TICKET_COST) + " | Ziehung: wöchentlich.");
        msg(p, "Nutze /lotto buy für Zufallszahl oder /lotto buy <1-49> für deine Zahl.");
        String last = d.get("lotto:last_draw", "Noch keine Ziehung"); msg(p, "Letzte Ziehung: " + last);
        return 1;
    }
    private static int wheelHistory(MinecraftServer s, ServerPlayer p) {
        String history = data(s).get("wheel:history:" + p.getUUID(), "");
        msg(p, history.isEmpty() ? "Noch keine Drehungen gespeichert." : "Letzte Glücksrad-Drehungen: " + history.replace("|", " · "));
        return 1;
    }
    private static int lottoHistory(MinecraftServer s, ServerPlayer p) {
        String history = data(s).get("lotto:history", "");
        msg(p, history.isEmpty() ? "Noch keine Ziehungen gespeichert." : "Ziehungsverlauf: " + history.replace("\n", " | "));
        return 1;
    }
    private static int lottoWinners(MinecraftServer s, ServerPlayer p) {
        msg(p, "Letzte Gewinner: " + data(s).get("lotto:last_winners", "Keine Gewinner bei der letzten Ziehung."));
        return 1;
    }
    private static int lottoHelp(ServerPlayer p) {
        msg(p, "/lotto info – Jackpot und letzte Ziehung anzeigen");
        msg(p, "/lotto buy – Ticket mit Zufallszahl kaufen");
        msg(p, "/lotto buy <1-49> – Ticket mit eigener Zahl kaufen");
        msg(p, "Die Ziehung erfolgt automatisch wöchentlich; Admins können /lotto draw nutzen.");
        return 1;
    }
    private static int buyTicket(MinecraftServer s, ServerPlayer p, int chosenNumber) {
        UltimateData d = data(s); EconomyData eco = EconomyManager.data(s); long balance = eco.get(p.getUUID());
        if (balance < LOTTO_TICKET_COST) { msg(p, "Ein Ticket kostet " + Money.format(LOTTO_TICKET_COST) + ". Nicht genug Guthaben."); return 0; }
        int number = chosenNumber == 0 ? RANDOM.nextInt(49) + 1 : chosenNumber;
        eco.set(p.getUUID(), balance - LOTTO_TICKET_COST);
        long jackpot = Long.parseLong(d.get("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT)));
        d.put("lotto:jackpot", Long.toString(Math.addExact(jackpot, LOTTO_TICKET_COST)));
        String key = "lotto:tickets:" + p.getUUID(); d.put(key, d.get(key, "") + number + ",");
        EconomyManager.sendBalance(s, p); msg(p, "Lotto-Ticket gekauft! Deine Zahl: " + number + ". Viel Glück!");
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
            if (tickets) drawLotto(s, null);
            else d.put("lotto:last_draw", now + " – keine Tickets");
        }
    }
    private static int drawLotto(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s); int winning = RANDOM.nextInt(49) + 1; List<UUID> winners = new ArrayList<>();
        for (var ticketEntry : d.entries().entrySet()) {
            if (!ticketEntry.getKey().startsWith("lotto:tickets:")) continue;
            for (String ticket : ticketEntry.getValue().split(",")) if (ticket.equals(Integer.toString(winning))) {
                try { winners.add(UUID.fromString(ticketEntry.getKey().substring("lotto:tickets:".length()))); } catch (IllegalArgumentException ignored) {}
                break;
            }
        }
        long jackpot = Long.parseLong(d.get("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT)));
        String outcome;
        if (!winners.isEmpty()) {
            long share = jackpot / winners.size(); EconomyData eco = EconomyManager.data(s);
            for (UUID winnerId : winners) {
                eco.set(winnerId, Math.addExact(eco.get(winnerId), share));
                ServerPlayer online = s.getPlayerList().getPlayer(winnerId);
                if (online != null) { EconomyManager.sendBalance(s, online); msg(online, "Lotto-Gewinn! Zahl " + winning + " – du erhältst " + Money.format(share)); }
            }
            d.put("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT));
            outcome = LocalDate.now() + " – Zahl " + winning + " – " + winners.size() + " Gewinner";
        } else outcome = LocalDate.now() + " – Zahl " + winning + " – kein Gewinner";
        d.put("lotto:last_draw", outcome);
        if (!winners.isEmpty()) {
            List<String> winnerNames = new ArrayList<>();
            for (UUID winnerId : winners) {
                ServerPlayer onlineWinner = s.getPlayerList().getPlayer(winnerId);
                winnerNames.add(onlineWinner != null ? onlineWinner.getName().getString() : winnerId.toString());
            }
            d.put("lotto:last_winners", String.join(", ", winnerNames));
        } else d.put("lotto:last_winners", "Keine Gewinner");
        String oldHistory = d.get("lotto:history", "");
        d.put("lotto:history", outcome + (oldHistory.isEmpty() ? "" : "\n" + oldHistory));
        for (ServerPlayer online : s.getPlayerList().getPlayers()) msg(online, "Lotto-Ziehung: " + outcome + (winners.isEmpty() ? ". Jackpot wächst weiter!" : ". Jackpot wurde verteilt!"));
        for (String key : new ArrayList<>(d.entries().keySet())) if (key.startsWith("lotto:tickets:")) d.remove(key);
        return 1;
    }

}
