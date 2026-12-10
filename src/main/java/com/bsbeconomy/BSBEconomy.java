package com.bsbeconomy;

import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Gemeinsamer Einstiegspunkt (laeuft auf Client UND Server). */
public class BSBEconomy implements ModInitializer {
    public static final String MOD_ID = "bsbeconomy";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** Owner-Account (UUID, nicht Name). Hat immer den Rang Owner (siehe SocialManager.rank). */
    public static final UUID OWNER_UUID = UUID.fromString("5b6623a4-5396-48b2-ad27-9c5b6db9bca4");

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ModConfig.load();
        Packets.registerTypes();
        EconomyManager.init();
        WheelManager.init();
        SocialManager.init();
        UltimateManager.init();
        UltimateExpansionManager.init();
        UltimateFinalManager.init();
        LiveMapManager.init();
        // Shop-Preise erst laden, wenn der Server steht (dann sind alle Items sicher registriert).
        ServerLifecycleEvents.SERVER_STARTED.register(server -> ShopConfig.load());
        LOGGER.info("BSBEconomy geladen.");
    }
}
