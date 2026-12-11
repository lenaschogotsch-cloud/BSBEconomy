package com.bsbeconomy.client;

import com.bsbeconomy.Packets;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/**
 * Haelt den Gilden- & Gefaengnis-Zustand auf dem Client aktuell und registriert
 * die zugehoerigen Client-Paket-Empfaenger.
 */
public final class ClientGuildBridge {
    private ClientGuildBridge() {}

    public static String guildId = "";
    public static String guildName = "";
    public static boolean isLeader = false;
    public static long treasury = 0L;
    public static long debt = 0L;
    public static long combinedMoney = 0L;
    public static String deadlineText = "";
    public static List<Packets.GuildMemberEntry> members = List.of();
    public static List<Packets.PlayerEntry> joinRequests = List.of();
    public static List<Packets.GuildSummary> publicGuilds = List.of();

    public static String pendingInviteGuildId = "";
    public static String pendingInviteGuildName = "";
    public static String pendingInviteFrom = "";
    public static long pendingInviteExpiresMs = 0L;

    public static boolean jailed = false;
    public static long jailSecondsLeft = 0L;
    public static long jailSecondsTotal = 0L;

    private static boolean registered = false;

    public static void initClientReceivers() {
        if (registered) return;
        registered = true;

        ClientPlayNetworking.registerGlobalReceiver(Packets.GuildSync.TYPE, (payload, ctx) -> {
            ctx.client().execute(() -> {
                guildId = payload.guildId();
                guildName = payload.guildName();
                isLeader = payload.isLeader();
                treasury = payload.treasury();
                debt = payload.debt();
                combinedMoney = payload.combinedMoney();
                deadlineText = payload.deadlineText();
                members = new ArrayList<>(payload.members());
                joinRequests = new ArrayList<>(payload.joinRequests());
                publicGuilds = new ArrayList<>(payload.publicGuilds());
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(Packets.GuildInvitePrompt.TYPE, (payload, ctx) -> {
            ctx.client().execute(() -> {
                pendingInviteGuildId = payload.guildId();
                pendingInviteGuildName = payload.guildName();
                pendingInviteFrom = payload.inviterName();
                pendingInviteExpiresMs = System.currentTimeMillis() + payload.ttlMs();
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(Packets.JailSync.TYPE, (payload, ctx) -> {
            ctx.client().execute(() -> {
                jailed = payload.jailed();
                jailSecondsLeft = payload.secondsLeft();
                jailSecondsTotal = payload.secondsTotal();
                Minecraft mc = Minecraft.getInstance();
                if (jailed && mc.gui.screen() instanceof EconomyScreen) {
                    mc.gui.setScreen(null);
                }
            });
        });
    }

    public static boolean hasActiveInvite() {
        if (pendingInviteGuildId == null || pendingInviteGuildId.isEmpty()) return false;
        if (System.currentTimeMillis() > pendingInviteExpiresMs) {
            clearInvite();
            return false;
        }
        return true;
    }

    public static void clearInvite() {
        pendingInviteGuildId = "";
        pendingInviteGuildName = "";
        pendingInviteFrom = "";
        pendingInviteExpiresMs = 0L;
    }
}
