package com.bsbeconomy;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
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
import net.minecraft.world.level.GameType;

/**
 * Kern-Manager fuer Homes, Warps, Teleports (inkl. Combat-Tag), Gilden,
 * Saisonpass, Quests, Lotto, Admin-Spectate und Minispiel-Belohnungen.
 */
public final class UltimateManager {
    private UltimateManager() {}

    private static final int MAX_HOMES = 8;
    private static final long COMBAT_MS = 15_000L;
    private static final long TP_DELAY_TICKS = 60L; // 3 Sekunden
    private static final long LOTTO_TICKET_PRICE = 100L;
    private static final long LOTTO_START_JACKPOT = 1_000L;
    private static final long LOTTO_PERIOD_TICKS = 20L * 60L * 60L * 24L * 7L;
    private static final long MINIGAME_COOLDOWN_MS = 120_000L;
    private static final long MAX_MONEY = 1_000_000_000_000L;

    private static final Map<UUID, Long> COMBAT_UNTIL = new HashMap<>();
    private static final Map<UUID, PendingTeleport> PENDING_TP = new HashMap<>();
    private static final Map<UUID, GameType> PREV_GAME_MODE = new HashMap<>();
    private static final Map<UUID, Long> LAST_MINIGAME = new HashMap<>();
    private static final Map<UUID, String> GUILD_INVITES = new HashMap<>();

    private record PendingTeleport(
            String dim, double targetX, double targetY, double targetZ, float yaw, float pitch,
            double startX, double startY, double startZ, long executeAtTick, long cost
    ) {}

    public static UltimateData data(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(UltimateData.TYPE);
    }

    private static void tell(ServerPlayer p, String key, Object... args) {
        p.sendSystemMessage(Component.translatable("bsbeconomy.chat.prefix", Component.translatable(key, args)));
    }

    public static void init() {
        // --- Netzwerk-Pakete (Client -> Server) ---
        ServerPlayNetworking.registerGlobalReceiver(Packets.HomeSave.TYPE, (payload, ctx) ->
                saveHome(ctx.server(), ctx.player(), payload.name()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.HomeTeleport.TYPE, (payload, ctx) ->
                teleportHome(ctx.server(), ctx.player(), payload.name()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.HomeDelete.TYPE, (payload, ctx) ->
                deleteHome(ctx.server(), ctx.player(), payload.name()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.HomeColor.TYPE, (payload, ctx) ->
                colorHome(ctx.server(), ctx.player(), payload.name(), payload.color()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.AdminTeleport.TYPE, (payload, ctx) ->
                adminSpectate(ctx.server(), ctx.player(), payload.target()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.SpectateExit.TYPE, (payload, ctx) ->
                exitSpectate(ctx.server(), ctx.player()));
        ServerPlayNetworking.registerGlobalReceiver(Packets.MiniGameScore.TYPE, (payload, ctx) ->
                rewardMiniGame(ctx.server(), ctx.player(), payload.game(), payload.score()));

        // --- Kampf-Erkennung (Combat-Tag bei Schaden) ---
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (damageTaken <= 0f) return;
            MinecraftServer server = entity.level().getServer();
            if (server == null) return;
            long until = System.currentTimeMillis() + COMBAT_MS;
            if (entity instanceof ServerPlayer victim) {
                COMBAT_UNTIL.put(victim.getUUID(), until);
                sendHomes(server, victim);
            }
            if (source.getEntity() instanceof ServerPlayer attacker) {
                COMBAT_UNTIL.put(attacker.getUUID(), until);
                sendHomes(server, attacker);
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUUID();
            PENDING_TP.remove(id);
            COMBAT_UNTIL.remove(id);
            PREV_GAME_MODE.remove(id);
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            COMBAT_UNTIL.clear();
            PENDING_TP.clear();
            PREV_GAME_MODE.clear();
            LAST_MINIGAME.clear();
            GUILD_INVITES.clear();
        });

        ServerTickEvents.END_SERVER_TICK.register(UltimateManager::tick);

        // --- Chat-Befehle ---
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            // /home, /sethome, /delhome
            dispatcher.register(Commands.literal("sethome")
                    .executes(c -> { saveHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), ""); return 1; })
                    .then(Commands.argument("name", StringArgumentType.word())
                            .executes(c -> { saveHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")); return 1; })));

            dispatcher.register(Commands.literal("delhome")
                    .then(Commands.argument("name", StringArgumentType.word())
                            .executes(c -> { deleteHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")); return 1; })));

            dispatcher.register(Commands.literal("home")
                    .executes(c -> { listHomes(c.getSource().getServer(), c.getSource().getPlayerOrException()); return 1; })
                    .then(Commands.literal("list").executes(c -> { listHomes(c.getSource().getServer(), c.getSource().getPlayerOrException()); return 1; }))
                    .then(Commands.literal("set").then(Commands.argument("name", StringArgumentType.word())
                            .executes(c -> { saveHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")); return 1; })))
                    .then(Commands.literal("del").then(Commands.argument("name", StringArgumentType.word())
                            .executes(c -> { deleteHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")); return 1; })))
                    .then(Commands.argument("name", StringArgumentType.word())
                            .executes(c -> { teleportHome(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")); return 1; })));

            // /warp
            dispatcher.register(Commands.literal("warp")
                    .executes(c -> { listWarps(c.getSource().getServer(), c.getSource().getPlayerOrException()); return 1; })
                    .then(Commands.literal("list").executes(c -> { listWarps(c.getSource().getServer(), c.getSource().getPlayerOrException()); return 1; }))
                    .then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                            .then(Commands.argument("name", StringArgumentType.word())
                                    .executes(c -> { setWarp(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")); return 1; })))
                    .then(Commands.literal("del").requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                            .then(Commands.argument("name", StringArgumentType.word())
                                    .executes(c -> { delWarp(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")); return 1; })))
                    .then(Commands.argument("name", StringArgumentType.word())
                            .executes(c -> { teleportWarp(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")); return 1; })));

            // /guild
            dispatcher.register(Commands.literal("guild")
                    .then(Commands.literal("create").then(Commands.argument("name", StringArgumentType.word())
                            .executes(c -> guildCreate(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("invite").then(Commands.argument("player", EntityArgument.player())
                            .executes(c -> guildInvite(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player")))))
                    .then(Commands.literal("accept").then(Commands.argument("name", StringArgumentType.word())
                            .executes(c -> guildAccept(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name")))))
                    .then(Commands.literal("leave")
                            .executes(c -> guildLeave(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("deposit").then(Commands.argument("amount", LongArgumentType.longArg(1, MAX_MONEY))
                            .executes(c -> guildBank(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c, "amount"), true))))
                    .then(Commands.literal("withdraw").then(Commands.argument("amount", LongArgumentType.longArg(1, MAX_MONEY))
                            .executes(c -> guildBank(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c, "amount"), false))))
                    .then(Commands.literal("info")
                            .executes(c -> guildInfo(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("top")
                            .executes(c -> guildTop(c.getSource().getServer(), c.getSource().getPlayerOrException()))));

            // /season
            dispatcher.register(Commands.literal("season")
                    .executes(c -> seasonInfo(c.getSource().getServer(), c.getSource().getPlayerOrException()))
                    .then(Commands.literal("info").executes(c -> seasonInfo(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("claim").executes(c -> seasonClaim(c.getSource().getServer(), c.getSource().getPlayerOrException()))));

            // /quest
            dispatcher.register(Commands.literal("quest")
                    .executes(c -> questList(c.getSource().getServer(), c.getSource().getPlayerOrException()))
                    .then(Commands.literal("list").executes(c -> questList(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("claim")
                            .executes(c -> { tell(c.getSource().getPlayerOrException(), "bsbeconomy.msg.quest.usage"); return 0; })
                            .then(Commands.argument("type", StringArgumentType.word())
                                    .executes(c -> questClaim(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "type"))))));

            // /lotto
            dispatcher.register(Commands.literal("lotto")
                    .executes(c -> lottoHelp(c.getSource().getPlayerOrException()))
                    .then(Commands.literal("info").executes(c -> lottoInfo(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("help").executes(c -> lottoHelp(c.getSource().getPlayerOrException())))
                    .then(Commands.literal("history").executes(c -> lottoHistory(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("winners").executes(c -> lottoWinners(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("draw").requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                            .executes(c -> lottoDraw(c.getSource().getServer())))
                    .then(Commands.literal("buy")
                            .executes(c -> lottoBuy(c.getSource().getServer(), c.getSource().getPlayerOrException(), -1))
                            .then(Commands.argument("number", IntegerArgumentType.integer(1, 49))
                                    .executes(c -> lottoBuy(c.getSource().getServer(), c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "number"))))));
        });
    }

    // ------------------------------------------------------------------ Combat & Sync

    public static boolean inCombat(ServerPlayer player) {
        return combatSecondsLeft(player.getUUID()) > 0;
    }

    public static int combatSecondsLeft(UUID id) {
        Long until = COMBAT_UNTIL.get(id);
        if (until == null) return 0;
        long left = until - System.currentTimeMillis();
        if (left <= 0) {
            COMBAT_UNTIL.remove(id);
            return 0;
        }
        return (int) Math.ceil(left / 1000.0);
    }

    public static void sendHomes(MinecraftServer server, ServerPlayer player) {
        UltimateData d = data(server);
        String prefix = "home:" + player.getUUID() + ":";
        List<Packets.HomeEntry> list = new ArrayList<>();
        for (String key : d.entries().keySet().stream().filter(k -> k.startsWith(prefix) && k.endsWith(":dim")).sorted().toList()) {
            String name = key.substring(prefix.length(), key.length() - 4);
            String base = prefix + name;
            int color = (int) parseLong(d.get(base + ":color", "0"));
            int x = (int) Math.round(parseDouble(d.get(base + ":x", "0")));
            int y = (int) Math.round(parseDouble(d.get(base + ":y", "64")));
            int z = (int) Math.round(parseDouble(d.get(base + ":z", "0")));
            String dim = d.get(base + ":dim", "minecraft:overworld");
            list.add(new Packets.HomeEntry(name, color, x, y, z, dim));
        }
        boolean spectating = PREV_GAME_MODE.containsKey(player.getUUID()) || player.isSpectator();
        EconomyManager.send(player, new Packets.HomeSync(list, combatSecondsLeft(player.getUUID()), spectating));
    }

    // ------------------------------------------------------------------ Homes

    private static String cleanName(String raw) {
        return raw == null ? "" : raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
    }

    private static List<String> homeNames(UltimateData d, UUID id) {
        String prefix = "home:" + id + ":";
        return d.entries().keySet().stream()
                .filter(k -> k.startsWith(prefix) && k.endsWith(":dim"))
                .map(k -> k.substring(prefix.length(), k.length() - 4))
                .sorted()
                .toList();
    }

    private static void saveHome(MinecraftServer server, ServerPlayer player, String rawName) {
        if (player.isSpectator() || PREV_GAME_MODE.containsKey(player.getUUID())) {
            tell(player, "bsbeconomy.msg.home.spectator");
            return;
        }
        UltimateData d = data(server);
        List<String> existing = homeNames(d, player.getUUID());
        String name = cleanName(rawName);
        if (name.isEmpty()) {
            int n = 1;
            while (existing.contains("haus" + n)) n++;
            name = "haus" + n;
        }
        if (!existing.contains(name) && existing.size() >= MAX_HOMES) {
            tell(player, "bsbeconomy.msg.home.max", MAX_HOMES);
            return;
        }
        String base = "home:" + player.getUUID() + ":" + name;
        d.put(base + ":dim", player.level().dimension().identifier().toString());
        d.put(base + ":x", Double.toString(player.getX()));
        d.put(base + ":y", Double.toString(player.getY()));
        d.put(base + ":z", Double.toString(player.getZ()));
        d.put(base + ":yaw", Float.toString(player.getYRot()));
        d.put(base + ":pitch", Float.toString(player.getXRot()));
        if (d.get(base + ":color") == null) {
            d.put(base + ":color", Integer.toString(existing.size() % 8));
        }
        tell(player, "bsbeconomy.msg.home.saved", name);
        sendHomes(server, player);
    }

    private static void listHomes(MinecraftServer server, ServerPlayer player) {
        List<String> names = homeNames(data(server), player.getUUID());
        if (names.isEmpty()) tell(player, "bsbeconomy.msg.home.empty");
        else tell(player, "bsbeconomy.msg.home.list", String.join(", ", names));
    }

    private static void deleteHome(MinecraftServer server, ServerPlayer player, String rawName) {
        String name = cleanName(rawName);
        UltimateData d = data(server);
        String base = "home:" + player.getUUID() + ":" + name;
        if (d.get(base + ":dim") == null) {
            tell(player, "bsbeconomy.msg.home.missing");
            return;
        }
        for (String suffix : List.of(":dim", ":x", ":y", ":z", ":yaw", ":pitch", ":color")) {
            d.remove(base + suffix);
        }
        tell(player, "bsbeconomy.msg.home.deleted");
        sendHomes(server, player);
    }

    private static void colorHome(MinecraftServer server, ServerPlayer player, String rawName, int color) {
        String name = cleanName(rawName);
        UltimateData d = data(server);
        String base = "home:" + player.getUUID() + ":" + name;
        if (d.get(base + ":dim") == null) return;
        d.put(base + ":color", Integer.toString(Math.max(0, Math.min(7, color))));
        sendHomes(server, player);
    }

    private static void teleportHome(MinecraftServer server, ServerPlayer player, String rawName) {
        String name = cleanName(rawName);
        UltimateData d = data(server);
        String base = "home:" + player.getUUID() + ":" + name;
        String dim = d.get(base + ":dim");
        if (dim == null) {
            tell(player, "bsbeconomy.msg.home.not_found");
            return;
        }
        startTeleport(server, player, dim,
                parseDouble(d.get(base + ":x", "0")),
                parseDouble(d.get(base + ":y", "64")),
                parseDouble(d.get(base + ":z", "0")),
                (float) parseDouble(d.get(base + ":yaw", "0")),
                (float) parseDouble(d.get(base + ":pitch", "0")),
                0L);
    }

    // ------------------------------------------------------------------ Warps

    private static void setWarp(MinecraftServer server, ServerPlayer player, String rawName) {
        String name = cleanName(rawName);
        if (name.isEmpty()) return;
        UltimateData d = data(server);
        String base = "warp:" + name;
        d.put(base + ":dim", player.level().dimension().identifier().toString());
        d.put(base + ":x", Double.toString(player.getX()));
        d.put(base + ":y", Double.toString(player.getY()));
        d.put(base + ":z", Double.toString(player.getZ()));
        d.put(base + ":yaw", Float.toString(player.getYRot()));
        d.put(base + ":pitch", Float.toString(player.getXRot()));
        tell(player, "bsbeconomy.msg.warp.set", name);
    }

    private static void delWarp(MinecraftServer server, ServerPlayer player, String rawName) {
        String name = cleanName(rawName);
        UltimateData d = data(server);
        String base = "warp:" + name;
        for (String suffix : List.of(":dim", ":x", ":y", ":z", ":yaw", ":pitch")) d.remove(base + suffix);
        tell(player, "bsbeconomy.msg.warp.deleted");
    }

    private static void listWarps(MinecraftServer server, ServerPlayer player) {
        UltimateData d = data(server);
        List<String> warps = d.entries().keySet().stream()
                .filter(k -> k.startsWith("warp:") && k.endsWith(":dim"))
                .map(k -> k.substring(5, k.length() - 4))
                .sorted()
                .toList();
        if (warps.isEmpty()) tell(player, "bsbeconomy.msg.warp.empty");
        else tell(player, "bsbeconomy.msg.warp.list", String.join(", ", warps));
    }

    private static void teleportWarp(MinecraftServer server, ServerPlayer player, String rawName) {
        String name = cleanName(rawName);
        UltimateData d = data(server);
        String base = "warp:" + name;
        String dim = d.get(base + ":dim");
        if (dim == null) {
            tell(player, "bsbeconomy.msg.warp.not_found");
            return;
        }
        startTeleport(server, player, dim,
                parseDouble(d.get(base + ":x", "0")),
                parseDouble(d.get(base + ":y", "64")),
                parseDouble(d.get(base + ":z", "0")),
                (float) parseDouble(d.get(base + ":yaw", "0")),
                (float) parseDouble(d.get(base + ":pitch", "0")),
                0L);
    }

    // ------------------------------------------------------------------ Verzoegerter Teleport

    private static void startTeleport(MinecraftServer server, ServerPlayer player, String dim,
                                      double tx, double ty, double tz, float yaw, float pitch, long cost) {
        int combat = combatSecondsLeft(player.getUUID());
        if (combat > 0) {
            tell(player, "bsbeconomy.msg.tp.combat", combat);
            return;
        }
        if (player.isSpectator() || PREV_GAME_MODE.containsKey(player.getUUID())) {
            tell(player, "bsbeconomy.msg.tp.spectator");
            return;
        }
        if (resolveLevel(server, dim) == null) {
            tell(player, "bsbeconomy.msg.tp.dim_unavailable");
            return;
        }
        if (cost > 0 && EconomyManager.data(server).get(player.getUUID()) < cost) {
            tell(player, "bsbeconomy.msg.tp.not_enough", Money.format(cost));
            return;
        }
        PENDING_TP.put(player.getUUID(), new PendingTeleport(
                dim, tx, ty, tz, yaw, pitch,
                player.getX(), player.getY(), player.getZ(),
                server.overworld().getGameTime() + TP_DELAY_TICKS, cost
        ));
        if (cost > 0) tell(player, "bsbeconomy.msg.tp.starting_paid", Money.format(cost));
        else tell(player, "bsbeconomy.msg.tp.starting_free");
    }

    private static ServerLevel resolveLevel(MinecraftServer server, String dimId) {
        try {
            return server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(dimId)));
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ Admin Spectate & Minigame

    private static void adminSpectate(MinecraftServer server, ServerPlayer admin, UUID targetId) {
        if (SocialManager.rank(server, admin.getUUID()) < 1) return;
        if (admin.getUUID().equals(targetId)) return;
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null) {
            EconomyManager.notifyTr(admin, "bsbeconomy.notify.title.admin", "bsbeconomy.notify.player_not_online");
            return;
        }
        PREV_GAME_MODE.putIfAbsent(admin.getUUID(), admin.gameMode.getGameModeForPlayer());
        admin.setGameMode(GameType.SPECTATOR);
        admin.teleportTo((ServerLevel) target.level(), target.getX(), target.getY(), target.getZ(),
                Set.of(), target.getYRot(), target.getXRot(), true);
        EconomyManager.notifyTr(admin, "bsbeconomy.notify.title.spectate",
                "bsbeconomy.notify.spectate_start", target.getName().getString());
        sendHomes(server, admin);
    }

    private static void exitSpectate(MinecraftServer server, ServerPlayer player) {
        GameType prev = PREV_GAME_MODE.remove(player.getUUID());
        if (prev != null) {
            player.setGameMode(prev);
        } else if (player.isSpectator() && SocialManager.rank(server, player.getUUID()) >= 1) {
            player.setGameMode(GameType.SURVIVAL);
        } else {
            return;
        }
        EconomyManager.notifyTr(player, "bsbeconomy.notify.title.spectate", "bsbeconomy.notify.spectate_end");
        sendHomes(server, player);
    }

    private static void rewardMiniGame(MinecraftServer server, ServerPlayer player, int game, int score) {
        if (score <= 0) return;
        long now = System.currentTimeMillis();
        Long last = LAST_MINIGAME.get(player.getUUID());
        if (last != null && now - last < MINIGAME_COOLDOWN_MS) {
            long waitSec = Math.max(1L, (MINIGAME_COOLDOWN_MS - (now - last) + 999L) / 1000L);
            EconomyManager.notifyTr(player, "bsbeconomy.notify.title.minigame",
                    "bsbeconomy.notify.minigame_cooldown", waitSec);
            return;
        }
        LAST_MINIGAME.put(player.getUUID(), now);
        long reward = Math.max(10L, Math.min(250L, score * 5L));
        EconomyData eco = EconomyManager.data(server);
        eco.set(player.getUUID(), Math.min(MAX_MONEY, eco.get(player.getUUID()) + reward));
        EconomyManager.sendBalance(server, player);
        EconomyManager.notifyTr(player, "bsbeconomy.notify.title.minigame",
                "bsbeconomy.notify.minigame_reward", score, Money.format(reward));
    }

    // ------------------------------------------------------------------ Gilden

    private static int guildCreate(MinecraftServer s, ServerPlayer p, String rawName) {
        UltimateData d = data(s);
        if (d.get("guild:player:" + p.getUUID()) != null) {
            tell(p, "bsbeconomy.msg.guild.already");
            return 0;
        }
        String name = cleanName(rawName);
        if (name.length() < 3 || name.length() > 16 || d.get("guild:leader:" + name) != null) {
            tell(p, "bsbeconomy.msg.guild.bad_name");
            return 0;
        }
        d.put("guild:leader:" + name, p.getUUID().toString());
        d.put("guild:leadername:" + name, p.getName().getString());
        d.put("guild:members:" + name, p.getUUID().toString());
        d.put("guild:bank:" + name, "0");
        d.put("guild:player:" + p.getUUID(), name);
        tell(p, "bsbeconomy.msg.guild.created", name);
        return 1;
    }

    private static int guildInvite(MinecraftServer s, ServerPlayer leader, ServerPlayer target) {
        UltimateData d = data(s);
        String guild = d.get("guild:player:" + leader.getUUID());
        if (guild == null || !leader.getUUID().toString().equals(d.get("guild:leader:" + guild))) {
            tell(leader, "bsbeconomy.msg.guild.leader_invite");
            return 0;
        }
        GUILD_INVITES.put(target.getUUID(), guild);
        tell(target, "bsbeconomy.msg.guild.invited", guild, guild);
        tell(leader, "bsbeconomy.msg.guild.invite_sent");
        return 1;
    }

    private static int guildAccept(MinecraftServer s, ServerPlayer p, String rawName) {
        UltimateData d = data(s);
        String name = cleanName(rawName);
        String invited = GUILD_INVITES.get(p.getUUID());
        if (d.get("guild:player:" + p.getUUID()) != null || invited == null || !invited.equals(name)) {
            tell(p, "bsbeconomy.msg.guild.no_invite");
            return 0;
        }
        GUILD_INVITES.remove(p.getUUID());
        String members = d.get("guild:members:" + name, "");
        d.put("guild:members:" + name, members.isEmpty() ? p.getUUID().toString() : members + "," + p.getUUID());
        d.put("guild:player:" + p.getUUID(), name);
        tell(p, "bsbeconomy.msg.guild.joined");
        return 1;
    }

    private static int guildLeave(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        String guild = d.get("guild:player:" + p.getUUID());
        if (guild == null) {
            tell(p, "bsbeconomy.msg.guild.none");
            return 0;
        }
        if (p.getUUID().toString().equals(d.get("guild:leader:" + guild))) {
            tell(p, "bsbeconomy.msg.guild.leader_leave");
            return 0;
        }
        List<String> members = new ArrayList<>(List.of(d.get("guild:members:" + guild, "").split(",")));
        members.remove(p.getUUID().toString());
        d.put("guild:members:" + guild, String.join(",", members));
        d.remove("guild:player:" + p.getUUID());
        tell(p, "bsbeconomy.msg.guild.left");
        return 1;
    }

    private static int guildBank(MinecraftServer s, ServerPlayer p, long amount, boolean deposit) {
        UltimateData d = data(s);
        String guild = d.get("guild:player:" + p.getUUID());
        if (guild == null) {
            tell(p, "bsbeconomy.msg.guild.none");
            return 0;
        }
        EconomyData eco = EconomyManager.data(s);
        long bank = parseLong(d.get("guild:bank:" + guild, "0"));
        if (deposit) {
            if (eco.get(p.getUUID()) < amount) {
                tell(p, "bsbeconomy.msg.common.not_enough_money");
                return 0;
            }
            eco.set(p.getUUID(), eco.get(p.getUUID()) - amount);
            d.put("guild:bank:" + guild, Long.toString(bank + amount));
            EconomyManager.sendBalance(s, p);
            tell(p, "bsbeconomy.msg.guild.deposited", Money.format(amount));
        } else {
            if (!p.getUUID().toString().equals(d.get("guild:leader:" + guild))) {
                tell(p, "bsbeconomy.msg.guild.leader_withdraw");
                return 0;
            }
            if (bank < amount) {
                tell(p, "bsbeconomy.msg.guild.bank_empty");
                return 0;
            }
            d.put("guild:bank:" + guild, Long.toString(bank - amount));
            eco.set(p.getUUID(), eco.get(p.getUUID()) + amount);
            EconomyManager.sendBalance(s, p);
            tell(p, "bsbeconomy.msg.guild.withdrawn", Money.format(amount));
        }
        return 1;
    }

    private static int guildInfo(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        String guild = d.get("guild:player:" + p.getUUID());
        if (guild == null) {
            tell(p, "bsbeconomy.msg.guild.none");
            return 0;
        }
        String rawMembers = d.get("guild:members:" + guild, "");
        int count = rawMembers.isBlank() ? 0 : rawMembers.split(",").length;
        long bank = parseLong(d.get("guild:bank:" + guild, "0"));
        String leaderName = d.get("guild:leadername:" + guild, "?");
        tell(p, "bsbeconomy.msg.guild.info", guild, count, Money.format(bank), leaderName);
        return 1;
    }

    private static int guildTop(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        List<Map.Entry<String, String>> top = d.entries().entrySet().stream()
                .filter(e -> e.getKey().startsWith("guild:bank:"))
                .sorted(Comparator.comparingLong((Map.Entry<String, String> e) -> parseLong(e.getValue())).reversed())
                .limit(5)
                .toList();
        if (top.isEmpty()) {
            tell(p, "bsbeconomy.msg.guild.top_empty");
            return 1;
        }
        List<String> formatted = new ArrayList<>();
        for (var e : top) {
            formatted.add(e.getKey().substring("guild:bank:".length()) + " (" + Money.format(parseLong(e.getValue())) + ")");
        }
        tell(p, "bsbeconomy.msg.guild.top", String.join(", ", formatted));
        return 1;
    }

    // ------------------------------------------------------------------ Saisonpass & Quests

    private static int seasonInfo(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        long xp = parseLong(d.get("seasonxp:" + p.getUUID(), "0"));
        long tiers = xp / 500L;
        tell(p, "bsbeconomy.msg.season.info", xp, tiers);
        return 1;
    }

    private static int seasonClaim(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        long xp = parseLong(d.get("seasonxp:" + p.getUUID(), "0"));
        int unlocked = (int) (xp / 500L);
        int claimed = (int) parseLong(d.get("seasonclaimed:" + p.getUUID(), "0"));
        if (claimed >= unlocked) {
            tell(p, "bsbeconomy.msg.season.none");
            return 0;
        }
        int nextTier = claimed + 1;
        long reward = nextTier * 250L;
        d.put("seasonclaimed:" + p.getUUID(), Integer.toString(nextTier));
        EconomyData eco = EconomyManager.data(s);
        eco.set(p.getUUID(), Math.min(MAX_MONEY, eco.get(p.getUUID()) + reward));
        EconomyManager.sendBalance(s, p);
        tell(p, "bsbeconomy.msg.season.claimed", nextTier, Money.format(reward));
        return 1;
    }

    private static int questList(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        long items = parseLong(d.get("quest:week:items:" + p.getUUID(), "0"));
        long earned = parseLong(d.get("quest:month:earned:" + p.getUUID(), "0"));
        tell(p, "bsbeconomy.msg.quest.list", items, earned);
        return 1;
    }

    private static int questClaim(MinecraftServer s, ServerPlayer p, String rawType) {
        String type = cleanName(rawType);
        UltimateData d = data(s);
        UUID id = p.getUUID();
        long tick = s.overworld().getGameTime();
        if ("weekly".equals(type)) {
            long period = tick / LOTTO_PERIOD_TICKS;
            String claimKey = "quest:week:claimed:" + id;
            if (parseLong(d.get(claimKey, "-1")) == period) {
                tell(p, "bsbeconomy.msg.quest.already");
                return 0;
            }
            long progress = parseLong(d.get("quest:week:items:" + id, "0"));
            if (progress < 100L) {
                tell(p, "bsbeconomy.msg.quest.incomplete", progress, 100L);
                return 0;
            }
            d.put(claimKey, Long.toString(period));
            d.put("quest:week:items:" + id, "0");
            d.put("seasonxp:" + id, Long.toString(parseLong(d.get("seasonxp:" + id, "0")) + 100L));
            EconomyData eco = EconomyManager.data(s);
            eco.set(id, Math.min(MAX_MONEY, eco.get(id) + 500L));
            EconomyManager.sendBalance(s, p);
            tell(p, "bsbeconomy.msg.quest.claimed", Money.format(500L));
            return 1;
        }
        if ("monthly".equals(type)) {
            long period = tick / (LOTTO_PERIOD_TICKS * 4L);
            String claimKey = "quest:month:claimed:" + id;
            if (parseLong(d.get(claimKey, "-1")) == period) {
                tell(p, "bsbeconomy.msg.quest.already");
                return 0;
            }
            long progress = parseLong(d.get("quest:month:earned:" + id, "0"));
            if (progress < 10_000L) {
                tell(p, "bsbeconomy.msg.quest.incomplete", progress, 10_000L);
                return 0;
            }
            d.put(claimKey, Long.toString(period));
            d.put("quest:month:earned:" + id, "0");
            d.put("seasonxp:" + id, Long.toString(parseLong(d.get("seasonxp:" + id, "0")) + 350L));
            EconomyData eco = EconomyManager.data(s);
            eco.set(id, Math.min(MAX_MONEY, eco.get(id) + 2_500L));
            EconomyManager.sendBalance(s, p);
            tell(p, "bsbeconomy.msg.quest.claimed", Money.format(2_500L));
            return 1;
        }
        tell(p, "bsbeconomy.msg.quest.usage");
        return 0;
    }

    // ------------------------------------------------------------------ Lotto

    private static int lottoHelp(ServerPlayer p) {
        tell(p, "bsbeconomy.msg.lotto.help1");
        tell(p, "bsbeconomy.msg.lotto.help2");
        tell(p, "bsbeconomy.msg.lotto.help3");
        tell(p, "bsbeconomy.msg.lotto.help4");
        return 1;
    }

    private static int lottoInfo(MinecraftServer s, ServerPlayer p) {
        UltimateData d = data(s);
        long jackpot = parseLong(d.get("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT)));
        String last = d.get("lotto:last", "");
        tell(p, "bsbeconomy.msg.lotto.info1", Money.format(jackpot), Money.format(LOTTO_TICKET_PRICE));
        tell(p, "bsbeconomy.msg.lotto.info2");
        if (last.isEmpty()) tell(p, "bsbeconomy.msg.lotto.last_none");
        else tell(p, "bsbeconomy.msg.lotto.last", last);
        return 1;
    }

    private static int lottoHistory(MinecraftServer s, ServerPlayer p) {
        String hist = data(s).get("lotto:history", "");
        if (hist.isEmpty()) tell(p, "bsbeconomy.msg.lotto.history_empty");
        else tell(p, "bsbeconomy.msg.lotto.history", hist);
        return 1;
    }

    private static int lottoWinners(MinecraftServer s, ServerPlayer p) {
        String win = data(s).get("lotto:winners", "");
        if (win.isEmpty()) tell(p, "bsbeconomy.msg.lotto.winners_none");
        else tell(p, "bsbeconomy.msg.lotto.winners", win);
        return 1;
    }

    private static int lottoBuy(MinecraftServer s, ServerPlayer p, int chosen) {
        EconomyData eco = EconomyManager.data(s);
        if (eco.get(p.getUUID()) < LOTTO_TICKET_PRICE) {
            tell(p, "bsbeconomy.msg.lotto.not_enough", Money.format(LOTTO_TICKET_PRICE));
            return 0;
        }
        int num = (chosen >= 1 && chosen <= 49) ? chosen : ThreadLocalRandom.current().nextInt(1, 50);
        eco.set(p.getUUID(), eco.get(p.getUUID()) - LOTTO_TICKET_PRICE);
        EconomyManager.sendBalance(s, p);

        UltimateData d = data(s);
        long jackpot = parseLong(d.get("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT))) + LOTTO_TICKET_PRICE;
        d.put("lotto:jackpot", Long.toString(jackpot));
        long count = parseLong(d.get("lotto:tickets", "0")) + 1L;
        d.put("lotto:tickets", Long.toString(count));
        d.put("lotto:ticket:" + count, p.getUUID() + ":" + p.getName().getString() + ":" + num);
        tell(p, "bsbeconomy.msg.lotto.bought", num);
        return 1;
    }

    private static int lottoDraw(MinecraftServer s) {
        UltimateData d = data(s);
        int drawn = ThreadLocalRandom.current().nextInt(1, 50);
        long jackpot = parseLong(d.get("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT)));

        List<UUID> winnerIds = new ArrayList<>();
        List<String> winnerNames = new ArrayList<>();
        List<String> ticketKeys = d.entries().keySet().stream().filter(k -> k.startsWith("lotto:ticket:")).toList();
        for (String key : ticketKeys) {
            String raw = d.get(key, "");
            String[] parts = raw.split(":");
            if (parts.length == 3 && (int) parseLong(parts[2]) == drawn) {
                try {
                    winnerIds.add(UUID.fromString(parts[0]));
                    winnerNames.add(parts[1]);
                } catch (Exception ignored) {}
            }
            d.remove(key);
        }
        d.put("lotto:tickets", "0");
        d.put("lotto:last", Integer.toString(drawn));
        String oldHist = d.get("lotto:history", "");
        List<String> histList = new ArrayList<>();
        if (!oldHist.isBlank()) histList.addAll(Arrays.asList(oldHist.split(", ")));
        histList.add(0, Integer.toString(drawn));
        if (histList.size() > 10) histList = histList.subList(0, 10);
        d.put("lotto:history", String.join(", ", histList));

        if (winnerIds.isEmpty()) {
            d.put("lotto:winners", "");
            for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                tell(p, "bsbeconomy.msg.lotto.draw_none", drawn, 0);
            }
        } else {
            long share = Math.max(1L, jackpot / winnerIds.size());
            EconomyData eco = EconomyManager.data(s);
            for (UUID uid : winnerIds) {
                eco.set(uid, Math.min(MAX_MONEY, eco.get(uid) + share));
                ServerPlayer online = s.getPlayerList().getPlayer(uid);
                if (online != null) {
                    EconomyManager.sendBalance(s, online);
                    tell(online, "bsbeconomy.msg.lotto.won", drawn, Money.format(share));
                }
            }
            d.put("lotto:jackpot", Long.toString(LOTTO_START_JACKPOT));
            d.put("lotto:winners", String.join(", ", winnerNames));
            for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                tell(p, "bsbeconomy.msg.lotto.draw_win", drawn, winnerIds.size());
            }
        }
        d.put("lotto:nextdraw", Long.toString(s.overworld().getGameTime() + LOTTO_PERIOD_TICKS));
        return 1;
    }

    // ------------------------------------------------------------------ Server-Tick (Teleports & Auto-Lotto)

    private static void tick(MinecraftServer server) {
        long nowTick = server.overworld().getGameTime();
        UltimateData d = data(server);

        long nextDraw = parseLong(d.get("lotto:nextdraw", "0"));
        if (nextDraw == 0L) {
            d.put("lotto:nextdraw", Long.toString(nowTick + LOTTO_PERIOD_TICKS));
        } else if (nowTick >= nextDraw) {
            lottoDraw(server);
        }

        if (PENDING_TP.isEmpty()) return;
        Iterator<Map.Entry<UUID, PendingTeleport>> it = PENDING_TP.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, PendingTeleport> entry = it.next();
            UUID id = entry.getKey();
            PendingTeleport tp = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                it.remove();
                continue;
            }
            if (inCombat(player)) {
                tell(player, "bsbeconomy.msg.tp.combat_abort");
                it.remove();
                continue;
            }
            double dx = player.getX() - tp.startX();
            double dy = player.getY() - tp.startY();
            double dz = player.getZ() - tp.startZ();
            if (dx * dx + dy * dy + dz * dz > 0.25) {
                tell(player, "bsbeconomy.msg.tp.moved");
                it.remove();
                continue;
            }
            if (nowTick < tp.executeAtTick()) continue;

            it.remove();
            ServerLevel targetLevel = resolveLevel(server, tp.dim());
            if (targetLevel == null) {
                tell(player, "bsbeconomy.msg.tp.target_unavailable");
                continue;
            }
            if (tp.cost() > 0) {
                EconomyData eco = EconomyManager.data(server);
                if (eco.get(id) < tp.cost()) {
                    tell(player, "bsbeconomy.msg.tp.no_balance_abort");
                    continue;
                }
                eco.set(id, eco.get(id) - tp.cost());
                EconomyManager.sendBalance(server, player);
            }
            player.teleportTo(targetLevel, tp.targetX(), tp.targetY(), tp.targetZ(),
                    Set.of(), tp.yaw(), tp.pitch(), true);
            if (tp.cost() > 0) tell(player, "bsbeconomy.msg.tp.done_paid", Money.format(tp.cost()));
            else tell(player, "bsbeconomy.msg.tp.done_free");
        }
    }

    // ------------------------------------------------------------------ Verkauf-Fortschritt & Helfer

    public static void recordSale(MinecraftServer server, ServerPlayer player, int items, long earned) {
        UltimateData d = data(server);
        UUID playerId = player.getUUID();
        String weeklyItemsKey = "quest:week:items:" + playerId;
        String monthlyEarnedKey = "quest:month:earned:" + playerId;
        String seasonXpKey = "seasonxp:" + playerId;
        d.put(weeklyItemsKey, Long.toString(parseLong(d.get(weeklyItemsKey, "0")) + items));
        d.put(monthlyEarnedKey, Long.toString(parseLong(d.get(monthlyEarnedKey, "0")) + earned));
        d.put(seasonXpKey, Long.toString(parseLong(d.get(seasonXpKey, "0")) + Math.max(1, earned / 10)));
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }
}
