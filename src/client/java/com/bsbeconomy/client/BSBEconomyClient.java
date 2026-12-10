package com.bsbeconomy.client;

import com.bsbeconomy.BSBEconomy;
import com.bsbeconomy.Packets;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import java.util.ArrayList;
import java.util.List;

/** Client-Einstiegspunkt: Taste zum Oeffnen des Menues und Empfang der Server-Pakete. */
public class BSBEconomyClient implements ClientModInitializer {
    private static KeyMapping openMenuKey;
    private static final List<KeyMapping> tabKeys = new ArrayList<>();

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(BSBEconomy.id("main"));
        registerSocial(category);

        openMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.bsbeconomy.open_menu",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_M,
                category));
        int[] tabCodes={InputConstants.KEY_1,InputConstants.KEY_2,InputConstants.KEY_3,InputConstants.KEY_4,InputConstants.KEY_5,InputConstants.KEY_6,InputConstants.KEY_7,InputConstants.KEY_8,InputConstants.KEY_9,InputConstants.KEY_0};
        for(int i=0;i<tabCodes.length;i++) tabKeys.add(KeyMappingHelper.registerKeyMapping(new KeyMapping("key.bsbeconomy.tab_"+(i+1),InputConstants.Type.KEYBOARD,tabCodes[i],category)));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (openMenuKey.consumeClick()) {
                if (mc.player != null && mc.gui.screen() == null) mc.gui.setScreen(new EconomyScreen());
            }
            if (mc.gui.screen() instanceof EconomyScreen screen) {
                for(int i=0;i<tabKeys.size();i++) while(tabKeys.get(i).consumeClick()) screen.selectTabIndex(i);
            } else {
                for(KeyMapping key:tabKeys) while(key.consumeClick()) { /* consume outside the menu */ }
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(Packets.BalanceSync.TYPE, (payload, context) -> {
            // Waehrend das Glücksrad dreht, wird der neue Stand zurueckgehalten (kein Spoiler).
            if (WheelScreen.busy()) ClientEconomyState.pendingBalance = payload.balance();
            else ClientEconomyState.balance = payload.balance();
            ClientEconomyState.displayName = payload.displayName();
        });

        ClientPlayNetworking.registerGlobalReceiver(Packets.PlayerList.TYPE, (payload, context) ->
                ClientEconomyState.players = payload.players());

        ClientPlayNetworking.registerGlobalReceiver(Packets.ShopSync.TYPE, (payload, context) ->
                ClientEconomyState.shop = payload.entries());

        ClientPlayNetworking.registerGlobalReceiver(Packets.MarketSync.TYPE, (payload, context) ->
                ClientEconomyState.market = payload.entries());


        ClientPlayNetworking.registerGlobalReceiver(Packets.ProgressSync.TYPE, (payload, context) -> {
            ClientEconomyState.level = payload.level();
            ClientEconomyState.xp = payload.xp();
            ClientEconomyState.xpNeeded = payload.xpNeeded();
            ClientEconomyState.streak = payload.streak();
            ClientEconomyState.canClaim = payload.canClaim();
            ClientEconomyState.nextReward = payload.nextReward();
        });

        ClientPlayNetworking.registerGlobalReceiver(Packets.AchievementSync.TYPE, (payload, context) ->
                ClientEconomyState.achievements = payload.unlocked());

        ClientPlayNetworking.registerGlobalReceiver(Packets.Notify.TYPE, (payload, context) ->
                EconomyNotifications.self(payload.title(), payload.message()));

        ClientPlayNetworking.registerGlobalReceiver(Packets.HomeSync.TYPE, (payload, context) -> {
            ClientEconomyState.homes = payload.homes();
            ClientEconomyState.combatUntil = System.currentTimeMillis() + payload.combatSeconds() * 1000L;
            ClientEconomyState.spectating = payload.spectating();
        });

        ClientPlayNetworking.registerGlobalReceiver(Packets.WheelResult.TYPE, (payload, context) ->
                WheelScreen.onResult(payload));

        ClientPlayNetworking.registerGlobalReceiver(Packets.MapSync.TYPE, (payload, context) -> {
            ClientEconomyState.mapSelfVisible = payload.selfVisible();
            ClientEconomyState.mapPlayers = payload.players();
        });

        ClientPlayNetworking.registerGlobalReceiver(Packets.MapTerrainSync.TYPE, (payload, context) ->
                LiveMapView.onTerrainSync(payload));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> LiveMapView.clearCache());
    }
    private void registerSocial(KeyMapping.Category category) {
        TpaHud.accept = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.bsbeconomy.tpa_accept", InputConstants.Type.KEYBOARD, InputConstants.KEY_Y, category));
        TpaHud.deny = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.bsbeconomy.tpa_deny", InputConstants.Type.KEYBOARD, InputConstants.KEY_N, category));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (TpaHud.accept.consumeClick()) TpaHud.respond(true);
            while (TpaHud.deny.consumeClick()) TpaHud.respond(false);
        });

        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, BSBEconomy.id("tpa_popup"),
                (g, tickCounter) -> TpaHud.render(g));
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, BSBEconomy.id("economy_hud"),
                (g, tickCounter) -> EconomyHud.render(g));
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, BSBEconomy.id("custom_notifications"),
                (g, tickCounter) -> EconomyNotifications.render(g));

        ClientPlayNetworking.registerGlobalReceiver(Packets.SocialSync.TYPE, (payload, context) -> {
            ClientEconomyState.friends = payload.friends();
            ClientEconomyState.ignored = payload.ignored();
        });
        ClientPlayNetworking.registerGlobalReceiver(Packets.RankSync.TYPE, (payload, context) ->
                ClientEconomyState.rank = payload.rank());
        ClientPlayNetworking.registerGlobalReceiver(Packets.AdminSync.TYPE, (payload, context) ->
                ClientEconomyState.admins = payload.admins());
        ClientPlayNetworking.registerGlobalReceiver(Packets.TpaPopup.TYPE, (payload, context) ->
                TpaHud.show(payload.from(), payload.name(), payload.ttlMs()));
        ClientPlayNetworking.registerGlobalReceiver(Packets.DirectMessage.TYPE, (payload, context) -> {
            ClientEconomyState.addInbox(payload.from() + ": " + payload.text());
            EconomyNotifications.player(payload.from(), payload.text());
        });
    }
}
