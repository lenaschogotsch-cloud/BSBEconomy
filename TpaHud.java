package com.bsbeconomy.client;

import com.bsbeconomy.Packets;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** TPA-Popup unten links im HUD. Annehmen/Ablehnen ueber Tasten (Standard Y / N). */
public final class TpaHud {
    private TpaHud() {}

    static KeyMapping accept;
    static KeyMapping deny;

    static void show(UUID from, String name, long ttlMs) {
        long now = System.currentTimeMillis();
        ClientEconomyState.tpaFrom = from;
        ClientEconomyState.tpaName = name;
        ClientEconomyState.tpaShown = now;
        ClientEconomyState.tpaExpires = now + ttlMs;
        ClientEconomyState.tpaTtl = ttlMs;
    }

    static void respond(boolean yes) {
        UUID from = ClientEconomyState.tpaFrom;
        if (from == null) return;
        if (System.currentTimeMillis() < ClientEconomyState.tpaExpires) {
            ClientPlayNetworking.send(new Packets.TpaRespond(from, yes));
        }
        ClientEconomyState.tpaFrom = null;
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("bsbeconomy." + key, args).getString();
    }

    public static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || ClientEconomyState.tpaFrom == null) return;
        long now = System.currentTimeMillis();
        if (now >= ClientEconomyState.tpaExpires) {
            ClientEconomyState.tpaFrom = null;
            return;
        }

        float t = Math.min(1f, (now - ClientEconomyState.tpaShown) / 250f);
        float ease = 1f - (1f - t) * (1f - t);
        int w = 180, h = 46;
        int x = 8 - (int) ((1f - ease) * (w + 8));
        int y = mc.getWindow().getGuiScaledHeight() - h - 8;

        Theme.round(g, x, y, x + w, y + h, Theme.alpha(Theme.BG, 0.95f));
        g.fill(x + 6, y + 6, x + 8, y + h - 6, Theme.ORANGE);
        g.text(mc.font, tr("tpa.title"), x + 14, y + 6, Theme.ORANGE, true);
        g.text(mc.font, tr("tpa.wants", ClientEconomyState.tpaName), x + 14, y + 18, Theme.TEXT, false);

        String yes = accept == null ? "Y" : accept.getTranslatedKeyMessage().getString();
        String no = deny == null ? "N" : deny.getTranslatedKeyMessage().getString();
        g.text(mc.font, "[" + yes + "] " + tr("tpa.accept"), x + 14, y + 31, Theme.GREEN, false);
        g.text(mc.font, "[" + no + "] " + tr("tpa.deny"), x + 94, y + 31, Theme.HEALTH, false);

        // Restzeit als Balken am unteren Rand
        float left = (ClientEconomyState.tpaExpires - now) / (float) Math.max(1L, ClientEconomyState.tpaTtl);
        int bw = (int) ((w - 16) * Math.max(0f, Math.min(1f, left)));
        g.fill(x + 8, y + h - 4, x + 8 + bw, y + h - 2, Theme.ORANGE);
    }
}
