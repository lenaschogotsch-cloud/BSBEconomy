package com.bsbeconomy;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Kontostaende aller Spieler, gespeichert im Welt-Ordner (data/bsbeconomy_economy.dat). */
public class EconomyData extends SavedData {
    /** Startgeld fuer jeden Spieler, der noch kein Konto hat. */
    public static final long START_BALANCE = 1000L;

    private static final Codec<UUID> UUID_STRING = Codec.STRING.xmap(UUID::fromString, UUID::toString);

    public static final Codec<EconomyData> CODEC = Codec.unboundedMap(UUID_STRING, Codec.LONG)
            .xmap(EconomyData::new, data -> data.balances);

    public static final SavedDataType<EconomyData> TYPE = new SavedDataType<>(
            BSBEconomy.id("economy"),
            EconomyData::new,
            CODEC,
            null);

    private final Map<UUID, Long> balances = new HashMap<>();

    public EconomyData() {
    }

    private EconomyData(Map<UUID, Long> loaded) {
        this.balances.putAll(loaded);
    }

    public long get(UUID id) {
        return balances.getOrDefault(id, START_BALANCE);
    }

    public void set(UUID id, long value) {
        balances.put(id, value);
        setDirty();
    }
}
