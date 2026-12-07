package com.bsbeconomy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Fortschritt aller Spieler: Level, XP, Tagesbelohnungs-Serie, Statistiken, Erfolge. */
public class ProgressData extends SavedData {

    public static class Entry {
        public long xp = 0;
        public int level = 1;
        public int streak = 0;
        public long lastClaimDay = -1;
        public long itemsSold = 0;
        public long totalPaid = 0;
        public final Set<String> achievements = new LinkedHashSet<>();

        public Entry() {
        }

        Entry(long xp, int level, int streak, long lastClaimDay, long itemsSold, long totalPaid, List<String> ach) {
            this.xp = xp;
            this.level = Math.max(1, level);
            this.streak = streak;
            this.lastClaimDay = lastClaimDay;
            this.itemsSold = itemsSold;
            this.totalPaid = totalPaid;
            this.achievements.addAll(ach);
        }

        static final Codec<Entry> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.LONG.optionalFieldOf("xp", 0L).forGetter(e -> e.xp),
                Codec.INT.optionalFieldOf("level", 1).forGetter(e -> e.level),
                Codec.INT.optionalFieldOf("streak", 0).forGetter(e -> e.streak),
                Codec.LONG.optionalFieldOf("lastClaimDay", -1L).forGetter(e -> e.lastClaimDay),
                Codec.LONG.optionalFieldOf("itemsSold", 0L).forGetter(e -> e.itemsSold),
                Codec.LONG.optionalFieldOf("totalPaid", 0L).forGetter(e -> e.totalPaid),
                Codec.STRING.listOf().optionalFieldOf("achievements", List.of())
                        .forGetter(e -> new ArrayList<>(e.achievements))
        ).apply(inst, Entry::new));
    }

    private static final Codec<UUID> UUID_STRING = Codec.STRING.xmap(UUID::fromString, UUID::toString);

    public static final Codec<ProgressData> CODEC = Codec.unboundedMap(UUID_STRING, Entry.CODEC)
            .xmap(ProgressData::new, data -> data.entries);

    public static final SavedDataType<ProgressData> TYPE = new SavedDataType<>(
            BSBEconomy.id("progress"),
            ProgressData::new,
            CODEC,
            null);

    private final Map<UUID, Entry> entries = new HashMap<>();

    public ProgressData() {
    }

    private ProgressData(Map<UUID, Entry> loaded) {
        this.entries.putAll(loaded);
    }

    public Entry get(UUID id) {
        return entries.computeIfAbsent(id, k -> new Entry());
    }

    public void markChanged() {
        setDirty();
    }
}
