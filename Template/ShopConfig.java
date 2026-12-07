package com.bsbeconomy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/**
 * Preisliste des Shops. Admins bearbeiten die Datei config/bsbeconomy_shop.txt.
 * Format pro Zeile:  item_id = kaufpreis ; verkaufspreis ; kategorie
 * Kaufpreis 0 = nicht kaeuflich, Verkaufspreis 0 = nicht verkaeuflich.
 */
public final class ShopConfig {
    private ShopConfig() {}

    public record ShopItem(String id, long buy, long sell, String category) {}

    public static final List<String> CATEGORIES = List.of("blocks", "ores", "food", "farm", "mobs");

    private static final long MAX_PRICE = 1_000_000_000L;
    private static volatile Map<String, ShopItem> items = new LinkedHashMap<>();

    private static final String[][] DEFAULTS = {
            {"minecraft:cobblestone", "6", "1", "blocks"},
            {"minecraft:stone", "10", "2", "blocks"},
            {"minecraft:oak_log", "12", "4", "blocks"},
            {"minecraft:sand", "8", "2", "blocks"},
            {"minecraft:glass", "12", "3", "blocks"},
            {"minecraft:obsidian", "120", "40", "blocks"},
            {"minecraft:coal", "20", "8", "ores"},
            {"minecraft:copper_ingot", "25", "10", "ores"},
            {"minecraft:iron_ingot", "60", "25", "ores"},
            {"minecraft:gold_ingot", "120", "50", "ores"},
            {"minecraft:redstone", "15", "6", "ores"},
            {"minecraft:lapis_lazuli", "20", "8", "ores"},
            {"minecraft:emerald", "400", "150", "ores"},
            {"minecraft:diamond", "600", "250", "ores"},
            {"minecraft:netherite_ingot", "8000", "3000", "ores"},
            {"minecraft:apple", "20", "6", "food"},
            {"minecraft:bread", "25", "8", "food"},
            {"minecraft:cooked_chicken", "30", "10", "food"},
            {"minecraft:cooked_beef", "40", "15", "food"},
            {"minecraft:golden_apple", "350", "120", "food"},
            {"minecraft:wheat", "8", "3", "farm"},
            {"minecraft:carrot", "8", "3", "farm"},
            {"minecraft:potato", "8", "3", "farm"},
            {"minecraft:sugar_cane", "10", "4", "farm"},
            {"minecraft:pumpkin", "15", "5", "farm"},
            {"minecraft:string", "15", "5", "mobs"},
            {"minecraft:bone", "12", "4", "mobs"},
            {"minecraft:leather", "20", "7", "mobs"},
            {"minecraft:gunpowder", "25", "10", "mobs"},
            {"minecraft:slime_ball", "30", "10", "mobs"},
            {"minecraft:blaze_rod", "80", "30", "mobs"},
            {"minecraft:ender_pearl", "120", "50", "mobs"},
    };

    public static Collection<ShopItem> all() {
        return items.values();
    }

    public static ShopItem get(String id) {
        return items.get(id);
    }

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("bsbeconomy_shop.txt");
        try {
            if (!Files.exists(file)) {
                writeDefaults(file);
            }
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            Map<String, ShopItem> loaded = new LinkedHashMap<>();
            for (String raw : lines) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                ShopItem item = parse(line);
                if (item != null) loaded.put(item.id(), item);
            }
            items = loaded;
            BSBEconomy.LOGGER.info("Shop geladen: {} Items.", loaded.size());
        } catch (IOException e) {
            BSBEconomy.LOGGER.error("Konnte bsbeconomy_shop.txt nicht lesen/schreiben: {}", e.getMessage());
        }
    }

    private static ShopItem parse(String line) {
        try {
            int eq = line.indexOf('=');
            if (eq < 0) throw new IllegalArgumentException("kein '='");
            String id = line.substring(0, eq).trim();
            String[] parts = line.substring(eq + 1).split(";");
            if (parts.length < 2) throw new IllegalArgumentException("Kauf- und Verkaufspreis fehlen");

            if (!BuiltInRegistries.ITEM.containsKey(Identifier.parse(id))) {
                throw new IllegalArgumentException("unbekanntes Item " + id);
            }
            long buy = Long.parseLong(parts[0].trim());
            long sell = Long.parseLong(parts[1].trim());
            String category = parts.length >= 3 ? parts[2].trim().toLowerCase() : "blocks";
            if (!CATEGORIES.contains(category)) category = "blocks";

            if (buy < 0 || sell < 0 || buy > MAX_PRICE || sell > MAX_PRICE) {
                throw new IllegalArgumentException("Preis ausserhalb des erlaubten Bereichs");
            }
            // Schutz vor Geld-Schleifen: man darf nie mehr verdienen, als das Item im Kauf kostet.
            if (buy > 0 && sell > buy) {
                BSBEconomy.LOGGER.warn("Shop: Verkaufspreis von {} war hoeher als der Kaufpreis und wurde gesenkt.", id);
                sell = buy / 2;
            }
            return new ShopItem(id, buy, sell, category);
        } catch (Exception e) {
            BSBEconomy.LOGGER.warn("Shop: Zeile uebersprungen ('{}'): {}", line, e.getMessage());
            return null;
        }
    }

    private static void writeDefaults(Path file) throws IOException {
        List<String> out = new ArrayList<>();
        out.add("# BSBEconomy Shop - Preisliste");
        out.add("# Format: item_id = kaufpreis ; verkaufspreis ; kategorie");
        out.add("# Kaufpreis 0 = nicht kaeuflich, Verkaufspreis 0 = nicht verkaeuflich");
        out.add("# Kategorien: blocks, ores, food, farm, mobs");
        out.add("# Nach einer Aenderung den Server neu starten.");
        out.add("");
        for (String[] d : DEFAULTS) {
            out.add(d[0] + " = " + d[1] + " ; " + d[2] + " ; " + d[3]);
        }
        Files.write(file, out, StandardCharsets.UTF_8);
    }
}
