package com.bsbeconomy.client;

import com.bsbeconomy.BSBEconomy;
import com.bsbeconomy.MapColorUtil;
import com.bsbeconomy.Packets;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Moderne, glatte, zoombare Live-Weltkarte ohne Pixel-Look.
 * Rendert Gelaende mit bilinearer Glaettung, Relief-Schattierung und abgerundeten Ecken in eine DynamicTexture
 * und zeichnet alle sichtbaren Spieler live mit weichen kreisfoermigen Markierungen.
 */
public final class LiveMapView {

    private static final class Tile {
        final int[] rgb = new int[256];
        final int[] height = new int[256];
        boolean highRes;
        long sampledAt;
    }

    private static final class SmoothPos {
        double x, z;
        float yaw;
    }

    private static final Identifier TEX_ID = BSBEconomy.id("live_map_canvas");
    private static final double MIN_ZOOM = 0.25;
    private static final double MAX_ZOOM = 6.0;
    private static final int MAP_RADIUS = 11;

    private static final Map<String, Map<Long, Tile>> CACHE = new HashMap<>();
    private static final Map<String, Map<Long, Long>> REQUESTED = new HashMap<>();

    private final Map<UUID, SmoothPos> smoothPlayers = new HashMap<>();

    private DynamicTexture texture;
    private int texW = -1, texH = -1;
    private boolean dirty = true;

    private String selectedDim = "";
    private double camX, camZ, targetCamX, targetCamZ;
    private double zoom = 1.6, targetZoom = 1.6;
    private boolean initializedCam = false;
    private boolean dragging = false;

    private int mapX, mapY, mapW, mapH;
    private long lastSyncReq = 0L;
    private long lastTerrainReq = 0L;
    private long lastRenderBuild = 0L;
    private double renderedCamX = Double.NaN, renderedCamZ = Double.NaN, renderedZoom = -1;
    private String renderedDim = "";
    private int renderedBg = 0;

    private record PinHit(Packets.MapPlayerEntry entry, int sx, int sy) {}
    private final List<PinHit> pinHits = new ArrayList<>();

    public interface ButtonCallback {
        void button(int x, int y, int w, int h, String label, boolean primary, Runnable action);
    }

    public static void clearCache() {
        CACHE.clear();
        REQUESTED.clear();
    }

    public static void onTerrainSync(Packets.MapTerrainSync payload) {
        Map<Long, Tile> dimCache = CACHE.computeIfAbsent(payload.dim(), k -> new HashMap<>());
        for (Packets.MapChunkTile ct : payload.tiles()) {
            long key = chunkKey(ct.cx(), ct.cz());
            Tile existing = dimCache.get(key);
            if (existing != null && existing.highRes) continue;
            byte[] d = ct.data();
            if (d == null || d.length < 64 * 4) continue;
            Tile tile = existing != null ? existing : new Tile();
            // 8x8 Server-Kachel weich auf 16x16 hochskalieren
            int[] sRgb = new int[64];
            int[] sH = new int[64];
            for (int i = 0; i < 64; i++) {
                int base = i * 4;
                sH[i] = d[base] & 0xFF;
                sRgb[i] = ((d[base + 1] & 0xFF) << 16) | ((d[base + 2] & 0xFF) << 8) | (d[base + 3] & 0xFF);
            }
            for (int lz = 0; lz < 16; lz++) {
                float fz = Math.min(7f, lz / 2f);
                int z0 = (int) Math.floor(fz);
                int z1 = Math.min(7, z0 + 1);
                float tz = fz - z0;
                for (int lx = 0; lx < 16; lx++) {
                    float fx = Math.min(7f, lx / 2f);
                    int x0 = (int) Math.floor(fx);
                    int x1 = Math.min(7, x0 + 1);
                    float tx = fx - x0;
                    int c00 = sRgb[z0 * 8 + x0], c10 = sRgb[z0 * 8 + x1];
                    int c01 = sRgb[z1 * 8 + x0], c11 = sRgb[z1 * 8 + x1];
                    int top = MapColorUtil.lerpRgb(c00, c10, tx);
                    int bot = MapColorUtil.lerpRgb(c01, c11, tx);
                    int idx = lz * 16 + lx;
                    tile.rgb[idx] = MapColorUtil.lerpRgb(top, bot, tz);
                    float hTop = sH[z0 * 8 + x0] + (sH[z0 * 8 + x1] - sH[z0 * 8 + x0]) * tx;
                    float hBot = sH[z1 * 8 + x0] + (sH[z1 * 8 + x1] - sH[z1 * 8 + x0]) * tx;
                    tile.height[idx] = Math.round(hTop + (hBot - hTop) * tz);
                }
            }
            tile.highRes = false;
            tile.sampledAt = System.currentTimeMillis();
            dimCache.put(key, tile);
        }
    }

    public void onTabOpened(Minecraft mc) {
        if (mc != null && mc.player != null) {
            if (!initializedCam) {
                camX = targetCamX = mc.player.getX();
                camZ = targetCamZ = mc.player.getZ();
                selectedDim = mc.player.level().dimension().identifier().toString();
                initializedCam = true;
            }
            ClientPlayNetworking.send(Packets.MapRequest.INSTANCE);
            lastSyncReq = System.currentTimeMillis();
        }
        dirty = true;
    }

    public void dispose(Minecraft mc) {
        if (texture != null && mc != null) {
            mc.getTextureManager().release(TEX_ID);
            texture.close();
            texture = null;
        }
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("bsbeconomy." + key, args).getString();
    }

    public void render(GuiGraphicsExtractor g, Minecraft mc, Font font, int mx, int my,
                       int x, int y, int w, int h, float p, ButtonCallback btns) {
        if (mc == null || mc.player == null || mc.level == null) return;
        long now = System.currentTimeMillis();

        if (!initializedCam) onTabOpened(mc);
        if (selectedDim.isEmpty()) selectedDim = mc.player.level().dimension().identifier().toString();

        // Regelmaessige Live-Synchronisation (alle 400 ms solange Tab offen)
        if (now - lastSyncReq >= 400L) {
            ClientPlayNetworking.send(Packets.MapRequest.INSTANCE);
            lastSyncReq = now;
        }

        // Geladene Chunks im Client schnell und ruckelfrei abtasten
        sampleLocalChunks(mc, now);

        // Sanfte Kamera- & Zoom-Interpolation
        camX += (targetCamX - camX) * 0.25;
        camZ += (targetCamZ - camZ) * 0.25;
        zoom += (targetZoom - zoom) * 0.28;

        // Obere Werkzeugleiste: Dimensionen + Sichtbarkeitsschalter
        int topH = 20;
        String[] dims = {"minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"};
        String[] dimLabels = {tr("dim.overworld"), tr("dim.nether"), tr("dim.end")};
        int chipW = Math.min(82, Math.max(52, (w - 130) / 3));
        for (int i = 0; i < dims.length; i++) {
            String dId = dims[i];
            int count = countPlayersInDim(dId);
            String lbl = dimLabels[i] + (count > 0 ? " (" + count + ")" : "");
            int bx = x + i * (chipW + 4);
            btns.button(bx, y, chipW, 16, lbl, selectedDim.equals(dId), () -> {
                selectedDim = dId;
                dirty = true;
            });
        }

        // Sichtbarkeits-Schalter rechts
        boolean vis = ClientEconomyState.mapSelfVisible;
        int visW = Math.min(138, Math.max(96, w - 3 * (chipW + 4) - 6));
        int visX = x + w - visW;
        boolean visHover = mx >= visX && mx < visX + visW && my >= y && my < y + 16;
        int visBg = visHover ? Theme.hover() : Theme.card();
        Theme.card(g, visX, y, visX + visW, y + 16, 8, Theme.alpha(visBg, p),
                Theme.alpha(vis ? Theme.GREEN : Theme.HEALTH, 0.65f * p));
        Theme.circle(g, visX + 9, y + 8, 3.3f, Theme.alpha(vis ? Theme.GREEN : Theme.HEALTH, p));
        String visLabel = tr(vis ? "map.visible" : "map.hidden");
        g.text(font, fit(font, visLabel, visW - 20), visX + 16, y + 4, Theme.alpha(Theme.TEXT, p), false);

        // Kartenflaeche
        mapX = x;
        mapY = y + topH + 2;
        mapW = Math.max(120, w);
        mapH = Math.max(90, h - topH - 2);

        // Fehlende Kacheln im aktuellen Blickfeld beim Server anfragen (max. alle 400 ms)
        if (now - lastTerrainReq >= 400L) {
            requestMissingTerrain(now);
            lastTerrainReq = now;
        }

        // Terrain-Textur aktualisieren (bei Bewegung/Zoom oder neuen Chunks)
        ensureTexture(mc);
        int bgCol = Theme.mix(Theme.bg(), 0xFF0A0F18, 0.45f);
        boolean moved = Math.abs(camX - renderedCamX) > 0.04 || Math.abs(camZ - renderedCamZ) > 0.04
                || Math.abs(zoom - renderedZoom) > 0.002 || !selectedDim.equals(renderedDim)
                || bgCol != renderedBg;
        if (texture != null && (dirty || moved || now - lastRenderBuild > 450L)) {
            rebuildMapImage(bgCol, now);
            dirty = false;
            renderedCamX = camX;
            renderedCamZ = camZ;
            renderedZoom = zoom;
            renderedDim = selectedDim;
            renderedBg = bgCol;
            lastRenderBuild = now;
        }

        // Weicher Kartenrahmen
        Theme.card(g, mapX, mapY, mapX + mapW, mapY + mapH, MAP_RADIUS,
                Theme.alpha(bgCol, p), Theme.alpha(Theme.border(), 0.75f * p));

        if (texture != null) {
            g.blit(RenderPipelines.GUI_TEXTURED, TEX_ID, mapX, mapY, 0f, 0f, mapW, mapH, texW, texH);
        }

        // Spieler-Markierungen innerhalb der Karte sauber abschneiden
        g.enableScissor(mapX + 2, mapY + 2, mapX + mapW - 2, mapY + mapH - 2);
        renderPlayers(g, mc, font, mx, my, now, p);
        g.disableScissor();

        // Schwebende Steuerungs-Pills unten rechts (+ / - / Zentrieren)
        int ctrlY = mapY + mapH - 24;
        int plusX = mapX + mapW - 24;
        int minusX = plusX - 22;
        int centerW = 66;
        int centerX = minusX - centerW - 5;
        drawFloatingPill(g, font, mx, my, centerX, ctrlY, centerW, 18, tr("map.center"), false, p);
        drawFloatingPill(g, font, mx, my, minusX, ctrlY, 18, 18, "-", false, p);
        drawFloatingPill(g, font, mx, my, plusX, ctrlY, 18, 18, "+", false, p);

        // Schwebende Koordinaten-Pill unten links
        boolean hoveringMap = inside(mx, my, mapX, mapY, mapW, mapH);
        int dispX = hoveringMap ? (int) Math.floor(screenToWorldX(mx)) : mc.player.getBlockX();
        int dispZ = hoveringMap ? (int) Math.floor(screenToWorldZ(my)) : mc.player.getBlockZ();
        String coordTxt = "X " + dispX + "  Z " + dispZ + "  ·  " + Math.round(zoom * 100) + "%";
        int coordW = Math.min(mapW - 128, font.width(coordTxt) + 16);
        if (coordW >= 44) {
            Theme.card(g, mapX + 8, ctrlY, mapX + 8 + coordW, ctrlY + 18, 9,
                    Theme.alpha(Theme.sidebar(), 0.86f * p), Theme.alpha(Theme.border(), 0.55f * p));
            g.text(font, fit(font, coordTxt, coordW - 12), mapX + 16, ctrlY + 5, Theme.alpha(Theme.TEXT, p), false);
        }

        // Tooltip fuer angefahrenen Spieler
        renderHoveredTooltip(g, mc, font, mx, my, p);
    }

    private void drawFloatingPill(GuiGraphicsExtractor g, Font font, int mx, int my, int x, int y, int w, int h,
                                  String label, boolean primary, float p) {
        boolean hv = inside(mx, my, x, y, w, h);
        int bg = primary ? (hv ? Theme.accentHover() : Theme.accent()) : (hv ? Theme.hover() : Theme.sidebar());
        Theme.card(g, x, y, x + w, y + h, h / 2, Theme.alpha(bg, 0.9f * p),
                Theme.alpha(hv ? Theme.accent() : Theme.border(), 0.7f * p));
        String s = fit(font, label, w - 6);
        g.text(font, s, x + (w - font.width(s)) / 2, y + (h - font.lineHeight) / 2 + 1,
                Theme.alpha(primary ? 0xFF14161C : Theme.TEXT, p), false);
    }

    private int countPlayersInDim(String dimId) {
        int count = 0;
        for (Packets.MapPlayerEntry e : ClientEconomyState.mapPlayers) {
            if (dimId.equals(e.dim())) count++;
        }
        return count;
    }

    private void sampleLocalChunks(Minecraft mc, long now) {
        String dim = mc.level.dimension().identifier().toString();
        Map<Long, Tile> dimCache = CACHE.computeIfAbsent(dim, k -> new HashMap<>());
        int pcx = mc.player.chunkPosition().x();
        int pcz = mc.player.chunkPosition().z();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int sampled = 0;

        for (int r = 0; r <= 10 && sampled < 10; r++) {
            for (int dz = -r; dz <= r && sampled < 10; dz++) {
                for (int dx = -r; dx <= r && sampled < 10; dx++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    int cx = pcx + dx;
                    int cz = pcz + dz;
                    long key = chunkKey(cx, cz);
                    Tile existing = dimCache.get(key);
                    if (existing != null && existing.highRes && now - existing.sampledAt < 3500L) continue;
                    LevelChunk chunk = mc.level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;

                    Tile tile = existing != null ? existing : new Tile();
                    int baseX = cx << 4;
                    int baseZ = cz << 4;
                    for (int lz = 0; lz < 16; lz++) {
                        int wz = baseZ + lz;
                        for (int lx = 0; lx < 16; lx++) {
                            int wx = baseX + lx;
                            int packed = MapColorUtil.sampleColumn(mc.level, chunk, wx, wz, pos);
                            int idx = lz * 16 + lx;
                            tile.height[idx] = (packed >> 24) & 0xFF;
                            tile.rgb[idx] = packed & 0xFFFFFF;
                        }
                    }
                    tile.highRes = true;
                    tile.sampledAt = now;
                    dimCache.put(key, tile);
                    sampled++;
                    dirty = true;
                }
            }
        }
    }

    private void requestMissingTerrain(long now) {
        Map<Long, Tile> dimCache = CACHE.computeIfAbsent(selectedDim, k -> new HashMap<>());
        Map<Long, Long> req = REQUESTED.computeIfAbsent(selectedDim, k -> new HashMap<>());

        int minCx = (int) Math.floor(screenToWorldX(mapX)) >> 4;
        int maxCx = (int) Math.floor(screenToWorldX(mapX + mapW)) >> 4;
        int minCz = (int) Math.floor(screenToWorldZ(mapY)) >> 4;
        int maxCz = (int) Math.floor(screenToWorldZ(mapY + mapH)) >> 4;

        List<Long> missing = new ArrayList<>();
        int centerCx = (minCx + maxCx) / 2;
        int centerCz = (minCz + maxCz) / 2;
        int maxRadius = Math.min(14, Math.max(Math.abs(maxCx - minCx), Math.abs(maxCz - minCz)) / 2 + 1);

        for (int r = 0; r <= maxRadius && missing.size() < 16; r++) {
            for (int dz = -r; dz <= r && missing.size() < 16; dz++) {
                for (int dx = -r; dx <= r && missing.size() < 16; dx++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    int cx = centerCx + dx;
                    int cz = centerCz + dz;
                    if (cx < minCx || cx > maxCx || cz < minCz || cz > maxCz) continue;
                    long key = chunkKey(cx, cz);
                    if (dimCache.containsKey(key)) continue;
                    Long lastReq = req.get(key);
                    if (lastReq != null && now - lastReq < 12_000L) continue;
                    req.put(key, now);
                    missing.add(key);
                }
            }
        }
        if (!missing.isEmpty()) {
            ClientPlayNetworking.send(new Packets.MapTerrainRequest(selectedDim, missing));
        }
    }

    private void ensureTexture(Minecraft mc) {
        if (mapW <= 0 || mapH <= 0) return;
        if (texture != null && texW == mapW && texH == mapH) return;
        if (texture != null) {
            mc.getTextureManager().release(TEX_ID);
            texture.close();
        }
        texW = mapW;
        texH = mapH;
        texture = new DynamicTexture(() -> "bsbeconomy_live_map", texW, texH, true);
        mc.getTextureManager().register(TEX_ID, texture);
        dirty = true;
    }

    private void rebuildMapImage(int bgCol, long now) {
        NativeImage img = texture.getPixels();
        if (img == null) return;

        Map<Long, Tile> dimCache = CACHE.get(selectedDim);
        double invZoom = 1.0 / zoom;
        double halfW = texW / 2.0;
        double halfH = texH / 2.0;

        int gridStep = zoom >= 1.2 ? 32 : (zoom >= 0.5 ? 64 : 128);
        int gridCol = Theme.mix(bgCol, 0xFF3A4D6B, 0.35f);
        int bgTop = Theme.mix(bgCol, 0xFF1A2536, 0.25f);
        int bgBot = Theme.mix(bgCol, 0xFF070A10, 0.25f);

        for (int py = 0; py < texH; py++) {
            double wz = camZ + (py - halfH) * invZoom;
            int rowBg = MapColorUtil.lerpRgb(bgTop, bgBot, py / (float) Math.max(1, texH - 1));
            for (int px = 0; px < texW; px++) {
                float cornerAlpha = cornerMask(px, py, texW, texH, MAP_RADIUS);
                if (cornerAlpha <= 0.01f) {
                    img.setPixel(px, py, 0);
                    continue;
                }

                double wx = camX + (px - halfW) * invZoom;
                int rgb = sampleBilinear(dimCache, wx, wz);
                if (rgb < 0) {
                    // Unentdeckte Flaeche: dezentes modernes Raster + feine Radar-Ringe
                    rgb = rowBg;
                    double gx = Math.abs(wx % gridStep);
                    double gz = Math.abs(wz % gridStep);
                    if (gx < invZoom || gz < invZoom) {
                        rgb = gridCol;
                    }
                    double distOrigin = Math.hypot(wx - camX, wz - camZ);
                    if (Math.abs((distOrigin % 96.0) - 48.0) < invZoom * 0.85) {
                        rgb = MapColorUtil.lerpRgb(rgb, 0x2B3C55, 0.28f);
                    }
                } else {
                    // Dezentes Gelaende-Gitter bei starker Vergroesserung/Uebersicht
                    double gx = Math.abs(wx % (gridStep * 2));
                    double gz = Math.abs(wz % (gridStep * 2));
                    if (gx < invZoom * 0.7 || gz < invZoom * 0.7) {
                        rgb = MapColorUtil.lerpRgb(rgb, 0xFFFFFF, 0.06f);
                    }
                }

                // Weicher Innenrand
                if (px == 0 || py == 0 || px == texW - 1 || py == texH - 1) {
                    rgb = MapColorUtil.lerpRgb(rgb, 0x557099, 0.3f);
                }

                int a = (int) (cornerAlpha * 255f) & 0xFF;
                img.setPixel(px, py, (a << 24) | (rgb & 0xFFFFFF));
            }
        }
        texture.upload();
    }

    /** Bilineare Glaettung + sanftes Relief-Shading aus dem benachbarten Hoehenfeld. */
    private static int sampleBilinear(Map<Long, Tile> dimCache, double wx, double wz) {
        if (dimCache == null) return -1;
        double sx = wx - 0.5;
        double sz = wz - 0.5;
        int x0 = (int) Math.floor(sx);
        int z0 = (int) Math.floor(sz);
        float tx = (float) (sx - x0);
        float tz = (float) (sz - z0);

        int s00 = lookup(dimCache, x0, z0);
        if (s00 == -1) return -1;
        int s10 = lookup(dimCache, x0 + 1, z0);
        int s01 = lookup(dimCache, x0, z0 + 1);
        int s11 = lookup(dimCache, x0 + 1, z0 + 1);
        if (s10 == -1) s10 = s00;
        if (s01 == -1) s01 = s00;
        if (s11 == -1) s11 = s00;

        int top = MapColorUtil.lerpRgb(s00 & 0xFFFFFF, s10 & 0xFFFFFF, tx);
        int bot = MapColorUtil.lerpRgb(s01 & 0xFFFFFF, s11 & 0xFFFFFF, tx);
        int rgb = MapColorUtil.lerpRgb(top, bot, tz);

        int h00 = (s00 >>> 24) & 0xFF;
        int h10 = (s10 >>> 24) & 0xFF;
        int h01 = (s01 >>> 24) & 0xFF;
        float slope = ((h00 - h10) + (h00 - h01)) * 0.5f;
        if (slope > 0.1f) {
            rgb = MapColorUtil.lerpRgb(rgb, 0xFFFFFF, Math.min(0.24f, slope * 0.045f));
        } else if (slope < -0.1f) {
            rgb = MapColorUtil.lerpRgb(rgb, 0x050810, Math.min(0.32f, -slope * 0.055f));
        }
        return rgb;
    }

    private static int lookup(Map<Long, Tile> dimCache, int wx, int wz) {
        int cx = wx >> 4;
        int cz = wz >> 4;
        Tile t = dimCache.get(chunkKey(cx, cz));
        if (t == null) return -1;
        int idx = ((wz & 15) << 4) | (wx & 15);
        return (t.height[idx] << 24) | t.rgb[idx];
    }

    private static long chunkKey(int cx, int cz) {
        return (cx & 0xFFFFFFFFL) | ((cz & 0xFFFFFFFFL) << 32);
    }

    private static float cornerMask(int px, int py, int w, int h, int r) {
        int dx = px < r ? (r - 1 - px) : (px >= w - r ? (px - (w - r)) : -1);
        int dy = py < r ? (r - 1 - py) : (py >= h - r ? (py - (h - r)) : -1);
        if (dx < 0 || dy < 0) return 1f;
        double dist = Math.sqrt((dx + 0.5) * (dx + 0.5) + (dy + 0.5) * (dy + 0.5));
        return (float) Math.max(0.0, Math.min(1.0, r - dist + 0.5));
    }

    private void renderPlayers(GuiGraphicsExtractor g, Minecraft mc, Font font, int mx, int my, long now, float p) {
        pinHits.clear();
        UUID selfId = mc.player.getUUID();

        for (Packets.MapPlayerEntry e : ClientEconomyState.mapPlayers) {
            if (!selectedDim.equals(e.dim())) continue;
            SmoothPos sp = smoothPlayers.computeIfAbsent(e.id(), k -> {
                SmoothPos n = new SmoothPos();
                n.x = e.x();
                n.z = e.z();
                n.yaw = e.yaw();
                return n;
            });
            sp.x += (e.x() - sp.x) * 0.35;
            sp.z += (e.z() - sp.z) * 0.35;
            sp.yaw = e.yaw();

            int sx = (int) Math.round(worldToScreenX(sp.x));
            int sy = (int) Math.round(worldToScreenZ(sp.z));
            if (sx < mapX - 24 || sx > mapX + mapW + 24 || sy < mapY - 24 || sy > mapY + mapH + 24) continue;

            boolean isSelf = e.id().equals(selfId);
            boolean isFriend = isFriend(e.id());
            boolean hiddenSelf = isSelf && !ClientEconomyState.mapSelfVisible;
            int pinCol = isSelf ? (hiddenSelf ? Theme.MUTED : Theme.accent())
                    : (isFriend ? Theme.GREEN : 0xFF60A5FA);

            // Sanft pulsierender Glow-Ring
            float pulse = 0.5f + 0.5f * (float) Math.sin(now / 360.0 + e.name().length());
            Theme.circle(g, sx, sy, 9.5f + pulse * 2.2f, Theme.alpha(pinCol, (isSelf ? 0.30f : 0.22f) * p));

            // Blickrichtung als kleiner weicher Punkt am Rand
            double rad = Math.toRadians(sp.yaw);
            int dirX = (int) Math.round(sx - Math.sin(rad) * 7.8);
            int dirY = (int) Math.round(sy + Math.cos(rad) * 7.8);
            Theme.circle(g, dirX, dirY, 2.3f, Theme.alpha(0xFFFFFFFF, 0.95f * p));

            // Weisser Aussenring + farbiger Kreis
            Theme.circle(g, sx, sy, 5.8f, Theme.alpha(0xFFFFFFFF, p));
            Theme.circle(g, sx, sy, 4.2f, Theme.alpha(pinCol, p));

            // Name als runde Pill unter dem Marker
            String label = e.name() + (hiddenSelf ? " (" + tr("map.hidden_short") + ")" : "");
            int lw = font.width(label) + 10;
            int lx = sx - lw / 2;
            int ly = sy + 9;
            Theme.pill(g, lx, ly, lx + lw, ly + 12, Theme.alpha(Theme.sidebar(), 0.85f * p));
            g.text(font, label, lx + 5, ly + 2, Theme.alpha(isSelf ? Theme.TEXT : 0xFFD9DFEC, p), false);

            pinHits.add(new PinHit(e, sx, sy));
        }
    }

    private void renderHoveredTooltip(GuiGraphicsExtractor g, Minecraft mc, Font font, int mx, int my, float p) {
        if (!inside(mx, my, mapX, mapY, mapW, mapH)) return;
        for (int i = pinHits.size() - 1; i >= 0; i--) {
            PinHit hit = pinHits.get(i);
            if (Math.hypot(mx - hit.sx(), my - hit.sy()) <= 10.0) {
                Packets.MapPlayerEntry e = hit.entry();
                String line1 = e.name();
                int dist = (int) Math.round(Math.hypot(e.x() - mc.player.getX(), e.z() - mc.player.getZ()));
                String line2 = (int) Math.floor(e.x()) + ", " + (int) Math.floor(e.y()) + ", " + (int) Math.floor(e.z())
                        + (e.id().equals(mc.player.getUUID()) ? "" : "  ·  " + dist + "m");
                int tw = Math.max(font.width(line1), font.width(line2)) + 14;
                int th = 26;
                int tx = Math.min(mapX + mapW - tw - 6, Math.max(mapX + 6, hit.sx() + 10));
                int ty = Math.max(mapY + 6, hit.sy() - th - 6);
                Theme.card(g, tx, ty, tx + tw, ty + th, 7,
                        Theme.alpha(Theme.sidebar(), 0.94f * p), Theme.alpha(Theme.accent(), 0.6f * p));
                g.text(font, line1, tx + 7, ty + 4, Theme.alpha(Theme.TEXT, p), true);
                g.text(font, line2, tx + 7, ty + 14, Theme.alpha(Theme.MUTED, p), false);
                return;
            }
        }
    }

    private static boolean isFriend(UUID id) {
        for (Packets.FriendEntry f : ClientEconomyState.friends) {
            if (f.id().equals(id)) return true;
        }
        return false;
    }

    private double worldToScreenX(double wx) { return mapX + mapW / 2.0 + (wx - camX) * zoom; }
    private double worldToScreenZ(double wz) { return mapY + mapH / 2.0 + (wz - camZ) * zoom; }
    private double screenToWorldX(double sx) { return camX + (sx - (mapX + mapW / 2.0)) / zoom; }
    private double screenToWorldZ(double sy) { return camZ + (sy - (mapY + mapH / 2.0)) / zoom; }

    public boolean mouseClicked(Minecraft mc, double mx, double my, int x, int y, int w) {
        // Sichtbarkeits-Pill oben rechts pruefen
        int chipW = Math.min(82, Math.max(52, (w - 130) / 3));
        int visW = Math.min(138, Math.max(96, w - 3 * (chipW + 4) - 6));
        int visX = x + w - visW;
        if (inside(mx, my, visX, y, visW, 16)) {
            boolean next = !ClientEconomyState.mapSelfVisible;
            ClientEconomyState.mapSelfVisible = next;
            ClientPlayNetworking.send(new Packets.MapVisibilitySet(next));
            return true;
        }

        // Schwebende Steuerungs-Pills unten rechts
        int ctrlY = mapY + mapH - 24;
        int plusX = mapX + mapW - 24;
        int minusX = plusX - 22;
        int centerW = 66;
        int centerX = minusX - centerW - 5;
        if (inside(mx, my, centerX, ctrlY, centerW, 18)) {
            if (mc != null && mc.player != null) {
                targetCamX = mc.player.getX();
                targetCamZ = mc.player.getZ();
                selectedDim = mc.player.level().dimension().identifier().toString();
                dirty = true;
            }
            return true;
        }
        if (inside(mx, my, minusX, ctrlY, 18, 18)) {
            targetZoom = Math.max(MIN_ZOOM, targetZoom / 1.35);
            return true;
        }
        if (inside(mx, my, plusX, ctrlY, 18, 18)) {
            targetZoom = Math.min(MAX_ZOOM, targetZoom * 1.35);
            return true;
        }

        if (inside(mx, my, mapX, mapY, mapW, mapH)) {
            // Klick auf einen Spieler zentriert weich auf ihn
            for (int i = pinHits.size() - 1; i >= 0; i--) {
                PinHit hit = pinHits.get(i);
                if (Math.hypot(mx - hit.sx(), my - hit.sy()) <= 9.0) {
                    targetCamX = hit.entry().x();
                    targetCamZ = hit.entry().z();
                    return true;
                }
            }
            dragging = true;
            return true;
        }
        return false;
    }

    public boolean mouseReleased() {
        boolean was = dragging;
        dragging = false;
        return was;
    }

    public boolean mouseDragged(double dragX, double dragY) {
        if (!dragging) return false;
        targetCamX -= dragX / zoom;
        targetCamZ -= dragY / zoom;
        camX = targetCamX;
        camZ = targetCamZ;
        return true;
    }

    public boolean mouseScrolled(double mx, double my, double scrollY) {
        if (!inside(mx, my, mapX, mapY, mapW, mapH) || scrollY == 0) return false;
        double worldXBefore = screenToWorldX(mx);
        double worldZBefore = screenToWorldZ(my);
        double factor = scrollY > 0 ? 1.2 : (1.0 / 1.2);
        targetZoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, targetZoom * factor));
        zoom = targetZoom;
        targetCamX = worldXBefore - (mx - (mapX + mapW / 2.0)) / zoom;
        targetCamZ = worldZBefore - (my - (mapY + mapH / 2.0)) / zoom;
        camX = targetCamX;
        camZ = targetCamZ;
        dirty = true;
        return true;
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static String fit(Font font, String s, int maxW) {
        if (s == null) return "";
        if (font.width(s) <= maxW) return s;
        String cut = s;
        while (cut.length() > 1 && font.width(cut + "..") > maxW) cut = cut.substring(0, cut.length() - 1);
        return cut + "..";
    }
}
