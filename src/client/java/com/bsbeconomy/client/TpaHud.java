package com.bsbeconomy.client;

import com.bsbeconomy.Packets;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** TPA-Popup unten rechts im HUD. Annehmen/Ablehnen ueber Tasten (Standard Y / N). */
public final class TpaHud {
    private TpaHud() {}

    public static final int HEIGHT = 52;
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

        float t = Math.min(1f, (now - ClientEconomyState.tpaShown) / 300f);
        float ease = 1f - (1f - t) * (1f - t) * (1f - t);
        int w = 216, h = HEIGHT;
        int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
        int x = sw - w - 8 + (int) ((1f - ease) * (w + 14));
        int y = sh - h - 8;
        int accent = Theme.accent();

        Theme.card(g, x, y, x + w, y + h, 9,
                Theme.alpha(Theme.card(), 0.95f),
                Theme.alpha(Theme.mix(Theme.border(), accent, 0.35f), 0.7f));
        Theme.pill(g, x + 3, y + 7, x + 5, y + h - 7, accent);
        g.text(mc.font, tr("tpa.title"), x + 11, y + 7, accent, true);
        String wants = tr("tpa.wants", ClientEconomyState.tpaName);
        while (wants.length() > 1 && mc.font.width(wants) > w - 22) wants = wants.substring(0, wants.length() - 1);
        g.text(mc.font, wants, x + 11, y + 19, Theme.TEXT, false);

        String yes = accept == null ? "Y" : accept.getTranslatedKeyMessage().getString();
        String no = deny == null ? "N" : deny.getTranslatedKeyMessage().getString();
        float blink = 0.6f + 0.4f * (float) Math.sin(now / 260.0);
        g.text(mc.font, "[" + yes + "] " + tr("tpa.accept"), x + 11, y + 32, Theme.alpha(Theme.GREEN, blink), true);
        String denyLabel = "[" + no + "] " + tr("tpa.deny");
        g.text(mc.font, denyLabel, x + w - 11 - mc.font.width(denyLabel), y + 32, Theme.HEALTH, true);

        float left = (ClientEconomyState.tpaExpires - now) / (float) Math.max(1L, ClientEconomyState.tpaTtl);
        int bw = Math.max(4, (int) ((w - 18) * Math.max(0f, Math.min(1f, left))));
        Theme.pill(g, x + 9, y + h - 5, x + 9 + bw, y + h - 3, accent);
    }
}
