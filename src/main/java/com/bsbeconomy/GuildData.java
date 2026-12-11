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

/** Gilden, Kassen, Schulden-Deadlines und Gefaengnis-Strafen im Welt-Ordner. */
public class GuildData extends SavedData {

    public static class GuildRecord {
        public String id;
        public String name;
        public UUID leader;
        public boolean isPublic;
        public long treasury;
        public long debtAmount;
        public long deadlineAnnouncedAtMs;
        public long deadlineEpochMs;
        public boolean deadlineResolved;
        public final Set<UUID> members = new LinkedHashSet<>();
        public final Set<UUID> joinRequests = new LinkedHashSet<>();

        public GuildRecord() {
            this.id = UUID.randomUUID().toString();
            this.name = "Guild";
            this.isPublic = true;
        }

        public GuildRecord(String id, String name, UUID leader, boolean isPublic, long treasury,
                           long debtAmount, long deadlineAnnouncedAtMs, long deadlineEpochMs,
                           boolean deadlineResolved, List<String> memberStrs, List<String> requestStrs) {
            this.id = id;
            this.name = name;
            this.leader = leader;
            this.isPublic = isPublic;
            this.treasury = treasury;
            this.debtAmount = debtAmount;
            this.deadlineAnnouncedAtMs = deadlineAnnouncedAtMs;
            this.deadlineEpochMs = deadlineEpochMs;
            this.deadlineResolved = deadlineResolved;
            parseUuids(memberStrs, this.members);
            parseUuids(requestStrs, this.joinRequests);
        }

        private static void parseUuids(List<String> src, Set<UUID> out) {
            for (String s : src) {
                try {
                    out.add(UUID.fromString(s));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        private static List<String> toStrings(Set<UUID> src) {
            List<String> out = new ArrayList<>();
            for (UUID u : src) out.add(u.toString());
            return out;
        }

        static final Codec<GuildRecord> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.STRING.fieldOf("id").forGetter(g -> g.id),
                Codec.STRING.fieldOf("name").forGetter(g -> g.name),
                Codec.STRING.xmap(UUID::fromString, UUID::toString).fieldOf("leader").forGetter(g -> g.leader),
                Codec.BOOL.optionalFieldOf("isPublic", true).forGetter(g -> g.isPublic),
                Codec.LONG.optionalFieldOf("treasury", 0L).forGetter(g -> g.treasury),
                Codec.LONG.optionalFieldOf("debtAmount", 0L).forGetter(g -> g.debtAmount),
                Codec.LONG.optionalFieldOf("deadlineAnnouncedAtMs", 0L).forGetter(g -> g.deadlineAnnouncedAtMs),
                Codec.LONG.optionalFieldOf("deadlineEpochMs", 0L).forGetter(g -> g.deadlineEpochMs),
                Codec.BOOL.optionalFieldOf("deadlineResolved", false).forGetter(g -> g.deadlineResolved),
                Codec.STRING.listOf().optionalFieldOf("members", List.of()).forGetter(g -> toStrings(g.members)),
                Codec.STRING.listOf().optionalFieldOf("joinRequests", List.of()).forGetter(g -> toStrings(g.joinRequests))
        ).apply(inst, GuildRecord::new));
    }

    public record JailRecord(long jailUntilEpochMs, long secondsTotal) {
        static final Codec<JailRecord> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.LONG.fieldOf("jailUntilEpochMs").forGetter(JailRecord::jailUntilEpochMs),
                Codec.LONG.fieldOf("secondsTotal").forGetter(JailRecord::secondsTotal)
        ).apply(inst, JailRecord::new));
    }

    private static final Codec<UUID> UUID_KEY = Codec.STRING.xmap(UUID::fromString, UUID::toString);

    public static final Codec<GuildData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            GuildRecord.CODEC.listOf().optionalFieldOf("guilds", List.of()).forGetter(d -> new ArrayList<>(d.guilds.values())),
            Codec.unboundedMap(UUID_KEY, JailRecord.CODEC).optionalFieldOf("jailed", Map.of()).forGetter(d -> d.jailed)
    ).apply(inst, (loadedGuilds, loadedJailed) -> {
        GuildData data = new GuildData();
        for (GuildRecord g : loadedGuilds) {
            data.guilds.put(g.id, g);
        }
        data.jailed.putAll(loadedJailed);
        return data;
    }));

    public static final SavedDataType<GuildData> TYPE = new SavedDataType<>(
            BSBEconomy.id("guilds"),
            GuildData::new,
            CODEC,
            null);

    public final Map<String, GuildRecord> guilds = new HashMap<>();
    public final Map<UUID, JailRecord> jailed = new HashMap<>();

    public GuildRecord findByMember(UUID playerId) {
        for (GuildRecord g : guilds.values()) {
            if (g.members.contains(playerId)) return g;
        }
        return null;
    }

    public GuildRecord findById(String guildId) {
        return guilds.get(guildId);
    }

    public boolean isNameTaken(String name) {
        String lower = name.trim().toLowerCase();
        for (GuildRecord g : guilds.values()) {
            if (g.name.toLowerCase().equals(lower)) return true;
        }
        return false;
    }

    public void markDirtyNow() {
        setDirty();
    }
}
