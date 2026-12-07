package com.bsbeconomy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Level, XP, Tagesbelohnung mit Serie und Erfolge. Alles serverseitig. */
public final class ProgressManager {
    private ProgressManager() {}

    public record Achievement(String id, String name, long reward, BiPredicate<ProgressData.Entry, Long> condition) {}

    public static final List<Achievement> ACHIEVEMENTS = List.of(
            new Achievement("first_sale", "Erster Verkauf", 50, (e, bal) -> e.itemsSold >= 1),
            new Achievement("trader", "H\u00e4ndler", 500, (e, bal) -> e.itemsSold >= 500),
            new Achievement("rich", "Wohlhabend", 500, (e, bal) -> bal >= 10_000),
            new Achievement("generous", "Gro\u00dfz\u00fcgig", 200, (e, bal) -> e.totalPaid >= 1_000),
            new Achievement("streak3", "Dranbleiber", 150, (e, bal) -> e.streak >= 3),
            new Achievement("streak7", "Stammspieler", 500, (e, bal) -> e.streak >= 7),
            new Achievement("level5", "Level 5", 300, (e, bal) -> e.level >= 5),
            new Achievement("level10", "Level 10", 1000, (e, bal) -> e.level >= 10)
    );

    public static ProgressData data(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(ProgressData.TYPE);
    }

    public static long xpNeeded(int level) {
        return 100L + 75L * level;
    }

    public static long rewardFor(int streak) {
        return 100L + 50L * (Math.min(Math.max(streak, 1), 7) - 1);
    }

    private static long today() {
        return LocalDate.now().toEpochDay();
    }

    // ------------------------------------------------------------ Sync

    public static void sendProgress(MinecraftServer server, ServerPlayer player) {
        ProgressData.Entry e = data(server).get(player.getUUID());
        long today = today();
        boolean canClaim = e.lastClaimDay != today;
        int nextStreak;
        if (e.lastClaimDay == today) {
            nextStreak = e.streak + 1;
        } else if (e.lastClaimDay == today - 1) {
            nextStreak = e.streak + 1;
        } else {
            nextStreak = 1;
        }
        int shownStreak = (e.lastClaimDay == today || e.lastClaimDay == today - 1) ? e.streak : 0;

        EconomyManager.send(player, new Packets.ProgressSync(
                e.level, e.xp, xpNeeded(e.level), shownStreak, canClaim, rewardFor(nextStreak)));
        EconomyManager.send(player, new Packets.AchievementSync(new ArrayList<>(e.achievements)));
    }

    // ------------------------------------------------------------ Aktionen

    public static void claimDaily(MinecraftServer server, ServerPlayer player) {
        UUID id = player.getUUID();
        ProgressData pd = data(server);
        ProgressData.Entry e = pd.get(id);
        long today = today();

        if (e.lastClaimDay == today) {
            EconomyManager.notifyPlayer(player, "Tägliche Belohnung", "Die hast du heute schon abgeholt. Komm morgen wieder!");
            return;
        }

        e.streak = (e.lastClaimDay == today - 1) ? e.streak + 1 : 1;
        e.lastClaimDay = today;
        long reward = rewardFor(e.streak);

        EconomyData eco = EconomyManager.data(server);
        eco.set(id, eco.get(id) + reward);
        pd.markChanged();

        EconomyManager.notifyPlayer(player, "Tägliche Belohnung",
                "Tag " + e.streak + ": +" + Money.format(reward));

        addXp(server, player, 20);
        checkAchievements(server, player);
        EconomyManager.sendBalance(server, player);
        sendProgress(server, player);
    }

    public static void addXp(MinecraftServer server, ServerPlayer player, long amount) {
        if (amount <= 0) return;
        UUID id = player.getUUID();
        ProgressData pd = data(server);
        ProgressData.Entry e = pd.get(id);
        e.xp += amount;

        EconomyData eco = EconomyManager.data(server);
        while (e.xp >= xpNeeded(e.level)) {
            e.xp -= xpNeeded(e.level);
            e.level++;
            long bonus = e.level * 100L;
            eco.set(id, eco.get(id) + bonus);
            EconomyManager.notifyPlayer(player, "Level-Up!",
                    "Du bist jetzt Level " + e.level + " (+" + Money.format(bonus) + ")");
        }
        pd.markChanged();
    }

    public static void onSold(MinecraftServer server, ServerPlayer player, int items, long earned) {
        ProgressData pd = data(server);
        ProgressData.Entry e = pd.get(player.getUUID());
        e.itemsSold += items;
        pd.markChanged();
        UltimateManager.recordSale(server, player, items, earned);

        addXp(server, player, Math.max(1, earned / 20));
        checkAchievements(server, player);
        EconomyManager.sendBalance(server, player);
        sendProgress(server, player);
    }

    public static void onPaid(MinecraftServer server, ServerPlayer player, long amount) {
        ProgressData pd = data(server);
        ProgressData.Entry e = pd.get(player.getUUID());
        e.totalPaid += amount;
        pd.markChanged();

        checkAchievements(server, player);
        EconomyManager.sendBalance(server, player);
        sendProgress(server, player);
    }

    public static void checkAchievements(MinecraftServer server, ServerPlayer player) {
        UUID id = player.getUUID();
        ProgressData pd = data(server);
        ProgressData.Entry e = pd.get(id);
        EconomyData eco = EconomyManager.data(server);

        boolean changed;
        do {
            changed = false;
            for (Achievement a : ACHIEVEMENTS) {
                if (!e.achievements.contains(a.id()) && a.condition().test(e, eco.get(id))) {
                    e.achievements.add(a.id());
                    eco.set(id, eco.get(id) + a.reward());
                    EconomyManager.notifyPlayer(player, "Erfolg freigeschaltet!",
                            a.name() + " (+" + Money.format(a.reward()) + ")");
                    changed = true;
                }
            }
        } while (changed);
        pd.markChanged();
    }
}
