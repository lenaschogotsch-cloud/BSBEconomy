package com.lenaeconomy.client;

import com.lenaeconomy.LenaEconomy;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/** Client-Einstiegspunkt: registriert die Taste zum Oeffnen des Menues. */
public class LenaEconomyClient implements ClientModInitializer {
    private static KeyMapping openMenuKey;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(LenaEconomy.id("main"));

        openMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lenaeconomy.open_menu",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_M,
                category));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (openMenuKey.consumeClick()) {
                if (mc.player != null && mc.gui.screen() == null) {
                    mc.gui.setScreen(new EconomyScreen());
                }
            }
        });
    }
}
