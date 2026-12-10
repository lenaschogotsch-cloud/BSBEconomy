package com.bsbeconomy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;

/** Server-Logik fuer die Live-Karte: Spielerpositionen, Sichtbarkeit und optionale Kartenkacheln. */
public final class LiveMapManager {
    private LiveMapManager() {}

    private static final String HIDDEN_PREFIX = "map:hidden:";
    private static final int MAX_CHUNKS_PER_REQUEST = 20;

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(Packets.MapRequest.TYPE, (payload, context) ->
                sendMapSync(context.server(), context.player()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.MapVisibilitySet.TYPE, (payload, context) ->
                setVisibility(context.server(), context.player(), payload.visible()));

        ServerPlayNetworking.registerGlobalReceiver(Packets.MapTerrainRequest.TYPE, (payload, context) ->
                sendTerrain(context.server(), context.player(), payload.dim(), payload.chunks()));
    }

    public static boolean isVisible(MinecraftServer server, UUID playerId) {
        return !"1".equals(UltimateManager.data(server).get(HIDDEN_PREFIX + playerId, "0"));
    }

    public static void setVisibility(MinecraftServer server, ServerPlayer player, boolean visible) {
        UltimateManager.data(server).put(HIDDEN_PREFIX + player.getUUID(), visible ? "0" : "1");
        sendMapSync(server, player);
        EconomyManager.notifyPlayer(player,
                Component.translatable("bsbeconomy.notify.title.map"),
                Component.translatable(visible ? "bsbeconomy.notify.map_visible" : "bsbeconomy.notify.map_hidden"));
    }

    public static void sendMapSync(MinecraftServer server, ServerPlayer viewer) {
        boolean selfVisible = isVisible(server, viewer.getUUID());
        List<Packets.MapPlayerEntry> entries = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean isSelf = p.getUUID().equals(viewer.getUUID());
            if (!isSelf && !isVisible(server, p.getUUID())) {
                continue; // Versteckte Spieler werden anderen Clients nicht uebermittelt.
            }
            entries.add(new Packets.MapPlayerEntry(
                    p.getUUID(),
                    p.getName().getString(),
                    p.getX(),
                    p.getY(),
                    p.getZ(),
                    p.getYRot(),
                    p.level().dimension().identifier().toString()
            ));
        }
        EconomyManager.send(viewer, new Packets.MapSync(selfVisible, entries));
    }

    private static void sendTerrain(MinecraftServer server, ServerPlayer player, String dimId, List<Long> chunkKeys) {
        if (chunkKeys == null || chunkKeys.isEmpty()) return;
        Identifier dimLoc;
        try {
            dimLoc = Identifier.parse(dimId);
        } catch (Exception e) {
            return;
        }
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimLoc));
        if (level == null) return;

        List<Packets.MapChunkTile> tiles = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int limit = Math.min(MAX_CHUNKS_PER_REQUEST, chunkKeys.size());
        for (int i = 0; i < limit; i++) {
            long packed = chunkKeys.get(i);
            int cx = (int) packed;
            int cz = (int) (packed >> 32);
            // Nur bereits geladene Chunks lesen (erzwingt niemals Chunk-Generierung).
            LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;

            byte[] data = new byte[64 * 4];
            int idx = 0;
            int baseX = cx << 4;
            int baseZ = cz << 4;
            for (int sz = 0; sz < 8; sz++) {
                int wz = baseZ + sz * 2;
                for (int sx = 0; sx < 8; sx++) {
                    int wx = baseX + sx * 2;
                    int sample = MapColorUtil.sampleColumn(level, chunk, wx, wz, pos);
                    data[idx++] = (byte) ((sample >> 24) & 0xFF);
                    data[idx++] = (byte) ((sample >> 16) & 0xFF);
                    data[idx++] = (byte) ((sample >> 8) & 0xFF);
                    data[idx++] = (byte) (sample & 0xFF);
                }
            }
            tiles.add(new Packets.MapChunkTile(cx, cz, data));
        }
        if (!tiles.isEmpty()) {
            EconomyManager.send(player, new Packets.MapTerrainSync(dimId, tiles));
        }
    }
}
