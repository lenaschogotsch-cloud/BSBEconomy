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

/** Freunde, Ignorieren-Listen, Namen-Cache und Admin-Liste. Gespeichert im Welt-Ordner. */
public class SocialData extends SavedData {

    public static class Entry {
        public String name = "";
        public final Set<UUID> friends = new LinkedHashSet<>();
        public final Set<UUID> ignores = new LinkedHashSet<>();

        public Entry() {
        }

        Entry(String name, List<String> friends, List<String> ignores) {
            this.name = name;
            parse(friends, this.friends);
            parse(ignores, this.ignores);
        }

        private static void parse(List<String> src, Set<UUID> out) {
            for (String s : src) {
                try {
                    out.add(UUID.fromString(s));
                } catch (IllegalArgumentException ignored) {
                    // kaputter Eintrag: ueberspringen
                }
            }
        }

        private static List<String> strings(Set<UUID> in) {
            List<String> out = new ArrayList<>();
            for (UUID u : in) out.add(u.toString());
            return out;
        }

        static final Codec<Entry> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.STRING.optionalFieldOf("name", "").forGetter(e -> e.name),
                Codec.STRING.listOf().optionalFieldOf("friends", List.of()).forGetter(e -> strings(e.friends)),
                Codec.STRING.listOf().optionalFieldOf("ignores", List.of()).forGetter(e -> strings(e.ignores))
        ).apply(inst, Entry::new));
    }

    public static final Codec<SocialData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            Codec.unboundedMap(Codec.STRING, Entry.CODEC).optionalFieldOf("players", Map.of())
                    .forGetter(d -> d.entries),
            Codec.STRING.listOf().optionalFieldOf("admins", List.of())
                    .forGetter(d -> Entry.strings(d.admins))
    ).apply(inst, SocialData::new));

    public static final SavedDataType<SocialData> TYPE = new SavedDataType<>(
            BSBEconomy.id("social"),
            SocialData::new,
            CODEC,
            null);

    private final Map<String, Entry> entries = new HashMap<>();
    private final Set<UUID> admins = new LinkedHashSet<>();

    public SocialData() {
    }

    private SocialData(Map<String, Entry> loaded, List<String> loadedAdmins) {
        this.entries.putAll(loaded);
        Entry.parse(loadedAdmins, this.admins);
    }

    public Entry get(UUID id) {
        return entries.computeIfAbsent(id.toString(), k -> new Entry());
    }

    private Entry peek(UUID id) {
        return entries.get(id.toString());
    }

    public void markChanged() {
        setDirty();
    }

    public String nameOf(UUID id) {
        Entry e = peek(id);
        return (e == null || e.name.isEmpty()) ? "Unbekannt" : e.name;
    }

    public void setName(UUID id, String name) {
        Entry e = get(id);
        if (!name.equals(e.name)) {
            e.name = name;
            setDirty();
        }
    }

    public boolean hasFriend(UUID owner, UUID other) {
        Entry e = peek(owner);
        return e != null && e.friends.contains(other);
    }

    public boolean ignores(UUID owner, UUID other) {
        Entry e = peek(owner);
        return e != null && e.ignores.contains(other);
    }

    public boolean isAdmin(UUID id) {
        return admins.contains(id);
    }

    public void setAdmin(UUID id, boolean value) {
        boolean changed = value ? admins.add(id) : admins.remove(id);
        if (changed) setDirty();
    }

    public List<UUID> admins() {
        return new ArrayList<>(admins);
    }
}
