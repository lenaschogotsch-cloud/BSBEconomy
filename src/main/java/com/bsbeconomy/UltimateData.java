package com.bsbeconomy;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Persistente Ablage fuer Homes, Warps, Gilden, Saison, Quests und Spiele. */
public final class UltimateData extends SavedData {
    public static final Codec<UltimateData> CODEC = Codec.unboundedMap(Codec.STRING, Codec.STRING)
            .xmap(UltimateData::new, d -> d.values);
    public static final SavedDataType<UltimateData> TYPE = new SavedDataType<>(
            BSBEconomy.id("ultimate"), UltimateData::new, CODEC, null);

    private final Map<String, String> values = new HashMap<>();

    public UltimateData() {}
    private UltimateData(Map<String, String> loaded) { values.putAll(loaded); }

    public String get(String key) { return values.get(key); }
    public String get(String key, String fallback) { return values.getOrDefault(key, fallback); }
    public void put(String key, String value) { values.put(key, value); setDirty(); }
    public void remove(String key) { if (values.remove(key) != null) setDirty(); }
    public Map<String, String> entries() { return Map.copyOf(values); }
}
