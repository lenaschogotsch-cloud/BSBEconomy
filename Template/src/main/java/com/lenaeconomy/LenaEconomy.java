package com.lenaeconomy;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Gemeinsamer Einstiegspunkt (laeuft auf Client UND Server). */
public class LenaEconomy implements ModInitializer {
    public static final String MOD_ID = "lenaeconomy";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        // Etappe 3: hier kommen Server-Konten, Zahlungen und Netzwerk-Pakete hin.
        LOGGER.info("LenaEconomy geladen.");
    }
}
