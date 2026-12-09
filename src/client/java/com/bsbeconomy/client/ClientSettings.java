package com.bsbeconomy.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.Minecraft;

/** Lokale Einstellungen des Spielers (config/bsbeconomy-client.properties). */
public final class ClientSettings {
    private ClientSettings() {}

    /** Akzentfarben fuer das Menue (Name, ARGB). */
    public static final String[] COLOR_NAMES = {"Orange", "Cyan", "Gruen", "Lila", "Pink", "Rot", "Blau", "Gold"};
    public static final int[] COLORS = {0xFFFF8A1F, 0xFF55D6E8, 0xFF3DD68C, 0xFFA78BFA, 0xFFFF6FB5, 0xFFE5484D, 0xFF4C8DFF, 0xFFFFC857};
    /** 0 oben links, 1 oben rechts, 2 unten links, 3 unten rechts */
    public static final String[] CORNER_NAMES = {"Oben links", "Oben rechts", "Unten links", "Unten rechts"};

    public static volatile int menuColor = 0;
    public static volatile boolean scoreboard = true;
    public static volatile int scoreboardCorner = 1;
    private static boolean loaded;

    private static Path file(Minecraft mc) {
        return mc.gameDirectory.toPath().resolve("config").resolve("bsbeconomy-client.properties");
    }

    public static void load(Minecraft mc) {
        if (loaded) return;
        loaded = true;
        Path f = file(mc);
        if (!Files.isRegularFile(f)) return;
        Properties p = new Properties();
        try (var in = Files.newInputStream(f)) {
            p.load(in);
            menuColor = clamp(Integer.parseInt(p.getProperty("menuColor", "0")), 0, COLORS.length - 1);
            scoreboard = Boolean.parseBoolean(p.getProperty("scoreboard", "true"));
            scoreboardCorner = clamp(Integer.parseInt(p.getProperty("scoreboardCorner", "1")), 0, 3);
        } catch (Exception ignored) { /* Standardwerte bleiben */ }
    }

    public static void save(Minecraft mc) {
        Path f = file(mc);
        try {
            Files.createDirectories(f.getParent());
            Properties p = new Properties();
            p.setProperty("menuColor", Integer.toString(menuColor));
            p.setProperty("scoreboard", Boolean.toString(scoreboard));
            p.setProperty("scoreboardCorner", Integer.toString(scoreboardCorner));
            try (var out = Files.newOutputStream(f)) { p.store(out, "BSBEconomy Client"); }
        } catch (IOException ignored) { /* Einstellung gilt bis zum Neustart */ }
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
