package com.bsbeconomy.client;

import com.bsbeconomy.Packets;
import java.util.List;

/** Das, was der Server dem Client zuletzt mitgeteilt hat. */
public final class ClientEconomyState {
    private ClientEconomyState() {}

    public static volatile long balance = 0L;
    public static volatile String displayName = "BSBEconomy";
    public static volatile List<Packets.PlayerEntry> players = List.of();
    public static volatile List<Packets.ShopEntry> shop = List.of();
    public static volatile List<Packets.MarketEntry> market = List.of();

    public static volatile int level = 1;
    public static volatile long xp = 0L;
    public static volatile long xpNeeded = 100L;
    public static volatile int streak = 0;
    public static volatile boolean canClaim = false;
    public static volatile long nextReward = 100L;
    public static volatile List<String> achievements = List.of();

    // Soziales / Rang
    public static volatile int rank = 0; // 0 Spieler, 1 Admin, 2 Owner
    public static volatile List<Packets.FriendEntry> friends = List.of();
    public static volatile List<Packets.PlayerEntry> ignored = List.of();
    public static volatile List<Packets.PlayerEntry> admins = List.of();
    public static volatile List<String> inbox = List.of();

    // TPA-Popup
    public static volatile java.util.UUID tpaFrom = null;
    public static volatile String tpaName = "";
    public static volatile long tpaShown = 0L;
    public static volatile long tpaExpires = 0L;
    public static volatile long tpaTtl = 60_000L;

    // Homes / Kampf / Zuschauer
    public static volatile List<Packets.HomeEntry> homes = List.of();
    public static volatile long combatUntil = 0L;
    public static volatile boolean spectating = false;

    // Live-Karte
    public static volatile boolean mapSelfVisible = true;
    public static volatile List<Packets.MapPlayerEntry> mapPlayers = List.of();

    // Kontostand-Anzeige: waehrend der Glücksrad-Animation wird der neue Stand zurueckgehalten.
    public static volatile long pendingBalance = -1L;

    public static int combatLeftSeconds() {
        return (int) Math.max(0L, (combatUntil - System.currentTimeMillis() + 999L) / 1000L);
    }

    public static void addInbox(String line) {
        List<String> next = new java.util.ArrayList<>();
        next.add(line);
        next.addAll(inbox);
        inbox = next.size() > 20 ? List.copyOf(next.subList(0, 20)) : List.copyOf(next);
    }
}
