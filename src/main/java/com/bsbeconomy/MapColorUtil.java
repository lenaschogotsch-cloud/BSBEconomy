package com.bsbeconomy;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * Gemeinsamer Helfer fuer moderne, harmonische Kartenfarben aus Chunks (Client & Server).
 * Wandelt rohe Blockfarben in ruhige, kartenfreundliche Toene mit Wassertiefe und Hoehenwert um.
 */
public final class MapColorUtil {
    private MapColorUtil() {}

    /**
     * Liefert einen gepackten Wert:
     * Bits 0..23 = RGB-Farbe, Bits 24..31 = Hoehenwert (0..255) fuer sanfte Relief-Schattierung.
     */
    public static int sampleColumn(Level level, LevelChunk chunk, int worldX, int worldZ, BlockPos.MutableBlockPos pos) {
        int minY = level.getMinY();
        int maxY = level.getMaxY() - 1;
        int topY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, worldX & 15, worldZ & 15) - 1;
        if (topY < minY) {
            return (0x80 << 24) | 0x161B24;
        }
        if (topY > maxY) topY = maxY;

        pos.set(worldX, topY, worldZ);
        BlockState state = chunk.getBlockState(pos);

        // Fluessigkeiten (Wasser mit Tiefenverlauf, Lava mit warmem Glut-Ton)
        if (!state.getFluidState().isEmpty()) {
            if (state.getFluidState().is(FluidTags.LAVA)) {
                return (packHeight(topY) << 24) | 0xE86A28;
            }
            int depth = 1;
            while (depth < 18 && topY - depth >= minY) {
                pos.set(worldX, topY - depth, worldZ);
                if (chunk.getBlockState(pos).getFluidState().isEmpty()) break;
                depth++;
            }
            float t = Math.min(1f, depth / 16f);
            int rgb = lerpRgb(0x46A6CC, 0x163E6B, t);
            return (packHeight(topY) << 24) | rgb;
        }

        int rgb = state.getMapColor(level, pos).col;
        int scan = 0;
        while (rgb == 0 && scan < 4 && topY - scan - 1 >= minY) {
            scan++;
            pos.set(worldX, topY - scan, worldZ);
            state = chunk.getBlockState(pos);
            if (!state.getFluidState().isEmpty()) {
                return (packHeight(topY - scan) << 24) | (state.getFluidState().is(FluidTags.LAVA) ? 0xE86A28 : 0x2F7CA6);
            }
            rgb = state.getMapColor(level, pos).col;
        }
        if (rgb == 0) {
            rgb = 0x1D2430;
        } else {
            rgb = stylizeMapRgb(rgb);
        }
        return (packHeight(topY) << 24) | (rgb & 0xFFFFFF);
    }

    private static int packHeight(int y) {
        return Math.max(0, Math.min(255, y + 64));
    }

    /** Macht grelle Standard-Kartenfarben weicher und moderner (weniger greller Vanilla-Look). */
    private static int stylizeMapRgb(int rgb) {
        if (rgb == MapColor.GRASS.col) return 0x62A854;
        if (rgb == MapColor.PLANT.col) return 0x3D8247;
        if (rgb == MapColor.SAND.col) return 0xDFCFA0;
        if (rgb == MapColor.STONE.col) return 0x7A8390;
        if (rgb == MapColor.WATER.col) return 0x358BB8;
        if (rgb == MapColor.SNOW.col) return 0xEAF1F8;
        if (rgb == MapColor.ICE.col) return 0x9AD2EE;
        if (rgb == MapColor.WOOD.col) return 0x8F6B43;
        if (rgb == MapColor.DIRT.col) return 0x8B664B;
        if (rgb == MapColor.NETHER.col) return 0x7A3038;
        // Leichtes Abrunden in Richtung kühles Schiefergrau fuer ein stimmiges Kartenbild
        return lerpRgb(rgb, 0x2A3242, 0.08f);
    }

    public static int lerpRgb(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        int r = (int) (ar + (br - ar) * t);
        int g = (int) (ag + (bg - ag) * t);
        int bl = (int) (ab + (bb - ab) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
