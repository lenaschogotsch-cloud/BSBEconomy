package com.bsbeconomy.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Hilfsklasse fuer Item-Icons und Namen im Shop (an EINER Stelle, damit Anpassungen leicht sind). */
public final class ItemIcons {
    private ItemIcons() {}

    private static final Map<String, ItemStack> CACHE = new HashMap<>();

    public static ItemStack stack(String id) {
        return CACHE.computeIfAbsent(id, k -> {
            try {
                return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(k)));
            } catch (Exception e) {
                return ItemStack.EMPTY;
            }
        });
    }

    public static String name(String id) {
        ItemStack s = stack(id);
        return s.isEmpty() ? id : s.getHoverName().getString();
    }

    /** Zeichnet das Item-Icon (16x16) an die Position. */
    public static void draw(GuiGraphicsExtractor g, String id, int x, int y) {
        ItemStack s = stack(id);
        if (!s.isEmpty()) {
            g.item(s, x, y);
        }
    }

    /** Anzahl "normaler" Items dieser Sorte im Hauptinventar (wie beim Server). */
    public static int count(Inventory inv, String id) {
        ItemStack ref = stack(id);
        if (ref.isEmpty()) return 0;
        int total = 0;
        int size = Math.min(36, inv.getContainerSize());
        for (int i = 0; i < size; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && s.is(ref.getItem()) && s.getComponentsPatch().isEmpty()) {
                total += s.getCount();
            }
        }
        return total;
    }
}
