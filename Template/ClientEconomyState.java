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

    public static volatile int level = 1;
    public static volatile long xp = 0L;
    public static volatile long xpNeeded = 100L;
    public static volatile int streak = 0;
    public static volatile boolean canClaim = false;
    public static volatile long nextReward = 100L;
    public static volatile List<String> achievements = List.of();
}
