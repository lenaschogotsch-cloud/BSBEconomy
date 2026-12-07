package com.bsbeconomy.client;

import com.bsbeconomy.BSBEconomy;
import com.bsbeconomy.Packets;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.network.chat.Component;

/** Client-Einstiegspunkt: Taste zum Oeffnen des Menues und Empfang der Server-Pakete. */
public class BSBEconomyClient implements ClientModInitializer {
    private static KeyMapping openMenuKey;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(BSBEconomy.id("main"));
        registerSocial(category);

        openMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.bsbeconomy.open_menu",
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

        ClientPlayNetworking.registerGlobalReceiver(Packets.BalanceSync.TYPE, (payload, context) -> {
            ClientEconomyState.balance = payload.balance();
            ClientEconomyState.displayName = payload.displayName();
        });

        ClientPlayNetworking.registerGlobalReceiver(Packets.PlayerList.TYPE, (payload, context) ->
                ClientEconomyState.players = payload.players());

        ClientPlayNetworking.registerGlobalReceiver(Packets.ShopSync.TYPE, (payload, context) ->
                ClientEconomyState.shop = payload.entries());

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
                context.client().gui.toastManager().addToast(new SystemToast(
                        SystemToast.SystemToastId.NARRATOR_TOGGLE,
                        Component.literal(payload.title()),
                        Component.literal(payload.message()))));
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
            context.client().gui.toastManager().addToast(new SystemToast(
                    SystemToast.SystemToastId.NARRATOR_TOGGLE,
                    Component.literal("Nachricht von " + payload.from()),
                    Component.literal(payload.text())));
        });
    }
}
