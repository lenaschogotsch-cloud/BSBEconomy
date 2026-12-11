package com.bsbeconomy;

import com.mojang.brigadier.CommandDispatcher;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Serverseitige Logik fuer das Gluecksrad (1 Gratis-Dreh pro Tag + Verlauf). */
public final class WheelManager {
    private WheelManager() {}

    private static final String KEY_DAY = "wheel:day:";
    private static final String KEY_HISTORY = "wheel:history:";
    private static final int MAX_HISTORY = 10;

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(Packets.WheelSpin.TYPE, (payload, context) ->
                spin(context.server(), context.player()));

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                registerCommands(dispatcher));
    }

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("wheel")
                .executes(ctx -> {
                    spin(ctx.getSource().getServer(), ctx.getSource().getPlayerOrException());
                    return 1;
                })
                .then(Commands.literal("history").executes(ctx -> {
                    showHistory(ctx.getSource().getServer(), ctx.getSource().getPlayerOrException());
                    return 1;
                })));
    }

    public static void spin(MinecraftServer server, ServerPlayer player) {
        UUID id = player.getUUID();
        UltimateData udata = UltimateManager.data(server);
        long today = LocalDate.now().toEpochDay();
        long lastDay = parseLong(udata.get(KEY_DAY + id, "-1"), -1L);

        if (lastDay == today) {
            EconomyManager.send(player, new Packets.WheelResult(-1, 0L, false));
            player.sendSystemMessage(Component.translatable("bsbeconomy.chat.prefix",
                    Component.translatable("bsbeconomy.msg.wheel.used")));
            return;
        }

        int segment = rollSegment();
        long prize = WheelDef.PRIZES[segment];
        boolean jackpot = prize >= WheelDef.JACKPOT;

        udata.put(KEY_DAY + id, Long.toString(today));
        appendHistory(udata, id, prize);

        EconomyData eco = EconomyManager.data(server);
        UltimateExpansionManager.recordBalance(server, id, "Wheel spin: +" + prize);
        eco.set(id, eco.get(id) + prize);

        // Kontostand und Ergebnis an den Client senden (Client haelt Kontostand bis Animationsende zurueck)
        EconomyManager.sendBalance(server, player);
        EconomyManager.send(player, new Packets.WheelResult(segment, prize, jackpot));

        String formattedPrize = Money.format(prize);
        player.sendSystemMessage(Component.translatable("bsbeconomy.chat.prefix",
                Component.translatable("bsbeconomy.msg.wheel.won", formattedPrize)));

        if (jackpot) {
            Component broadcast = Component.translatable("bsbeconomy.msg.wheel.jackpot_broadcast",
                    player.getName().getString(), formattedPrize);
            for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                online.sendSystemMessage(broadcast);
            }
        }

        ProgressManager.checkAchievements(server, player);
    }

    private static int rollSegment() {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        if (WheelDef.JACKPOT_ODDS > 0 && rng.nextInt(WheelDef.JACKPOT_ODDS) == 0) {
            return WheelDef.indexOf(WheelDef.JACKPOT);
        }

        int totalChance = 0;
        for (int c : WheelDef.CHANCE) {
            if (c > 0) totalChance += c;
        }
        if (totalChance <= 0) return 0;

        int roll = rng.nextInt(totalChance);
        int acc = 0;
        for (int i = 0; i < WheelDef.CHANCE.length; i++) {
            int c = WheelDef.CHANCE[i];
            if (c <= 0) continue;
            acc += c;
            if (roll < acc) return i;
        }
        return 0;
    }

    private static void appendHistory(UltimateData udata, UUID id, long prize) {
        String raw = udata.get(KEY_HISTORY + id, "");
        List<String> items = new ArrayList<>();
        if (!raw.isBlank()) {
            items.addAll(Arrays.asList(raw.split(",")));
        }
        items.add(0, Long.toString(prize));
        if (items.size() > MAX_HISTORY) {
            items = items.subList(0, MAX_HISTORY);
        }
        udata.put(KEY_HISTORY + id, String.join(",", items));
    }

    public static void showHistory(MinecraftServer server, ServerPlayer player) {
        UltimateData udata = UltimateManager.data(server);
        String raw = udata.get(KEY_HISTORY + player.getUUID(), "");
        if (raw.isBlank()) {
            player.sendSystemMessage(Component.translatable("bsbeconomy.chat.prefix",
                    Component.translatable("bsbeconomy.msg.wheel.history_empty")));
            return;
        }

        List<String> formatted = new ArrayList<>();
        for (String entry : raw.split(",")) {
            long val = parseLong(entry, 0L);
            if (val > 0) formatted.add(Money.format(val));
        }

        if (formatted.isEmpty()) {
            player.sendSystemMessage(Component.translatable("bsbeconomy.chat.prefix",
                    Component.translatable("bsbeconomy.msg.wheel.history_empty")));
            return;
        }

        player.sendSystemMessage(Component.translatable("bsbeconomy.chat.prefix",
                Component.translatable("bsbeconomy.msg.wheel.history", String.join(", ", formatted))));
    }

    private static long parseLong(String value, long fallback) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
