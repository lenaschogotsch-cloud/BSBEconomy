package com.bsbeconomy;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Core server-side API for the other economy managers.
 *
 * <p>The expanded command systems live in {@link UltimateExpansionManager} and
 * {@link UltimateFinalManager}; this class owns shared data access and callbacks.
 */
public final class UltimateManager {
    private UltimateManager() {}

    public static UltimateData data(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(UltimateData.TYPE);
    }

    public static void init() {
        // The expansion and final managers register their own commands and events.
    }

    public static boolean inCombat(ServerPlayer player) {
        return false;
    }

    public static void sendHomes(MinecraftServer server, ServerPlayer player) {
        // Home synchronization is handled by the core manager when enabled.
    }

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
}
    }
}
