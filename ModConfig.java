package com.bsbeconomy;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Einstellungen in config/bsbeconomy.properties.
 * Admins koennen dort den angezeigten Namen der Mod aendern (z. B. displayName=MeinServer Economy).
 * Der interne Mod-Name (bsbeconomy) bleibt immer gleich, damit gespeicherte Daten nicht verloren gehen.
 */
public final class ModConfig {
    private ModConfig() {}

    public static final String DEFAULT_NAME = "BSBEconomy";
    public static volatile String displayName = DEFAULT_NAME;

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("bsbeconomy.properties");
        Properties props = new Properties();
        try {
            if (Files.exists(file)) {
                try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    props.load(in);
                }
            } else {
                props.setProperty("displayName", DEFAULT_NAME);
                try (Writer out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                    props.store(out, "BSBEconomy - displayName ist der Name, der im Menue angezeigt wird");
                }
            }
        } catch (IOException e) {
            BSBEconomy.LOGGER.warn("Konnte bsbeconomy.properties nicht lesen/schreiben: {}", e.getMessage());
        }
        String name = props.getProperty("displayName", DEFAULT_NAME).trim();
        if (name.isEmpty() || name.length() > 24) {
            name = DEFAULT_NAME;
        }
        displayName = name;
    }
}
