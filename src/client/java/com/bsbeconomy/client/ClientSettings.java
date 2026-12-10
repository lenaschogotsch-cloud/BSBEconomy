package com.bsbeconomy.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Lokale Einstellungen des Spielers (config/bsbeconomy-client.properties). */
public final class ClientSettings {
    private ClientSettings() {}

    /** Akzentfarben fuer das Menue (ARGB). */
    public static final int[] COLORS = {
            0xFFFF8A1F, 0xFF55D6E8, 0xFF3DD68C, 0xFFA78BFA,
            0xFFFF6FB5, 0xFFE5484D, 0xFF4C8DFF, 0xFFFFC857
    };

    /** Saison-Modi: 0 = Auto (Echtzeit), 1 = Neutral, 2 = Weihnachten, 3 = Winter, 4 = Fruehling, 5 = Sommer, 6 = Herbst, 7 = Halloween. */
    public static final int SEASON_COUNT = 8;

    public static volatile int menuColor = 0;
    public static volatile boolean scoreboard = true;
    public static volatile int scoreboardCorner = 1;
    public static volatile int seasonMode = 0;
    public static volatile boolean seasonalAccent = true;
    private static boolean loaded;

    public static String colorName(int index) {
        int i = clamp(index, 0, COLORS.length - 1);
        return Component.translatable("bsbeconomy.color." + i).getString();
    }

    public static String cornerName(int index) {
        int i = clamp(index, 0, 3);
        return Component.translatable("bsbeconomy.corner." + i).getString();
    }

    public static String seasonModeName(int mode) {
        int m = clamp(mode, 0, SEASON_COUNT - 1);
        return Component.translatable("bsbeconomy.season." + m).getString();
    }

    private static Path file(Minecraft mc) {
        return mc.gameDirectory.toPath().resolve("config").resolve("bsbeconomy-client.properties");
    }

    public static void load(Minecraft mc) {
        if (loaded || mc == null) return;
        loaded = true;
        Path f = file(mc);
        if (!Files.isRegularFile(f)) return;
        Properties p = new Properties();
        try (var in = Files.newInputStream(f)) {
            p.load(in);
            menuColor = clamp(Integer.parseInt(p.getProperty("menuColor", "0")), 0, COLORS.length - 1);
            scoreboard = Boolean.parseBoolean(p.getProperty("scoreboard", "true"));
            scoreboardCorner = clamp(Integer.parseInt(p.getProperty("scoreboardCorner", "1")), 0, 3);
            seasonMode = clamp(Integer.parseInt(p.getProperty("seasonMode", "0")), 0, SEASON_COUNT - 1);
            seasonalAccent = Boolean.parseBoolean(p.getProperty("seasonalAccent", "true"));
        } catch (Exception ignored) { /* Standardwerte bleiben */ }
    }

    public static void save(Minecraft mc) {
        if (mc == null) return;
        Path f = file(mc);
        try {
            Files.createDirectories(f.getParent());
            Properties p = new Properties();
            p.setProperty("menuColor", Integer.toString(menuColor));
            p.setProperty("scoreboard", Boolean.toString(scoreboard));
            p.setProperty("scoreboardCorner", Integer.toString(scoreboardCorner));
            p.setProperty("seasonMode", Integer.toString(seasonMode));
            p.setProperty("seasonalAccent", Boolean.toString(seasonalAccent));
            try (var out = Files.newOutputStream(f)) { p.store(out, "BSBEconomy Client"); }
        } catch (IOException ignored) { /* Einstellung gilt bis zum Neustart */ }
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
