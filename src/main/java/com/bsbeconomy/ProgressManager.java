package com.bsbeconomy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Level, XP, Tagesbelohnung mit Serie und Erfolge. Alles serverseitig. */
public final class ProgressManager {
    private ProgressManager() {}

    public record Achievement(String id, long reward, BiPredicate<ProgressData.Entry, Long> condition) {}

    public static final List<Achievement> ACHIEVEMENTS = List.of(
            new Achievement("first_sale", 50, (e, bal) -> e.itemsSold >= 1),
            new Achievement("trader", 500, (e, bal) -> e.itemsSold >= 500),
            new Achievement("rich", 500, (e, bal) -> bal >= 10_000),
            new Achievement("generous", 200, (e, bal) -> e.totalPaid >= 1_000),
            new Achievement("streak3", 150, (e, bal) -> e.streak >= 3),
            new Achievement("streak7", 500, (e, bal) -> e.streak >= 7),
            new Achievement("level5", 300, (e, bal) -> e.level >= 5),
            new Achievement("level10", 1000, (e, bal) -> e.level >= 10)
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
            EconomyManager.notifyTr(player, "bsbeconomy.notify.title.daily", "bsbeconomy.notify.daily.already");
            return;
        }

        e.streak = (e.lastClaimDay == today - 1) ? e.streak + 1 : 1;
        e.lastClaimDay = today;
        long reward = rewardFor(e.streak);

        EconomyData eco = EconomyManager.data(server);
        eco.set(id, eco.get(id) + reward);
        pd.markChanged();

        EconomyManager.notifyTr(player, "bsbeconomy.notify.title.daily",
                "bsbeconomy.notify.daily.claimed", e.streak, Money.format(reward));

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
            EconomyManager.notifyTr(player, "bsbeconomy.notify.title.levelup",
                    "bsbeconomy.notify.levelup", e.level, Money.format(bonus));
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
                    EconomyManager.notifyTr(player, "bsbeconomy.notify.title.achievement",
                            "bsbeconomy.notify.achievement",
                            Component.translatable("bsbeconomy.ach." + a.id()),
                            Money.format(a.reward()));
                    changed = true;
                }
            }
        } while (changed);
        pd.markChanged();
    }
}
