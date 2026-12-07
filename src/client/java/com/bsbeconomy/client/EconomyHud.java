package com.bsbeconomy.client;

import com.bsbeconomy.Money;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Compacte Konten-/Levelanzeige mit speicherbarer Position. */
public final class EconomyHud {
    private EconomyHud() {}
    private static int x = -1;
    private static int y = 8;
    private static boolean loaded;

    private static void load(Minecraft mc) {
        if (loaded) return;
        loaded = true;
        Path file = configPath(mc);
        if (!Files.isRegularFile(file)) return;
        Properties p = new Properties();
        try (var in = Files.newInputStream(file)) {
            p.load(in); x = Integer.parseInt(p.getProperty("x", "-1")); y = Integer.parseInt(p.getProperty("y", "8"));
        } catch (Exception ignored) { x = -1; y = 8; }
    }
    private static Path configPath(Minecraft mc) {
        return mc.gameDirectory.toPath().resolve("config").resolve("bsbeconomy-hud.properties");
    }
    private static int width(Minecraft mc) {
        String money = Money.format(ClientEconomyState.balance), level = "Lv. " + ClientEconomyState.level;
        return Math.max(112, mc.font.width(money) + mc.font.width(level) + 42);
    }
    public static int x(Minecraft mc) {
        load(mc); return x < 0 ? mc.getWindow().getGuiScaledWidth() - width(mc) - 8 : x;
    }
    public static int y(Minecraft mc) { load(mc); return y; }
    public static boolean contains(Minecraft mc, double mx, double my) {
        int px=x(mc), py=y(mc); return mx>=px && mx<px+width(mc) && my>=py && my<py+27;
    }
    public static void setPosition(Minecraft mc, int nextX, int nextY) {
        load(mc);
        int maxX=Math.max(0,mc.getWindow().getGuiScaledWidth()-width(mc));
        int maxY=Math.max(0,mc.getWindow().getGuiScaledHeight()-27);
        x=Math.max(0,Math.min(maxX,nextX)); y=Math.max(0,Math.min(maxY,nextY));
    }
    public static void savePosition(Minecraft mc) {
        load(mc); Path file=configPath(mc);
        try {
            Files.createDirectories(file.getParent()); Properties p=new Properties();
            p.setProperty("x",Integer.toString(x)); p.setProperty("y",Integer.toString(y));
            try(var out=Files.newOutputStream(file)){p.store(out,"BSBEconomy HUD position");}
        } catch(IOException ex) { /* Position bleibt bis zum Neustart aktiv. */ }
    }
    public static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        String money = Money.format(ClientEconomyState.balance);
        String level = "Lv. " + ClientEconomyState.level;
        int w=width(mc), px=x(mc), py=y(mc);
        Theme.round(g, px, py, px + w, py + 27, Theme.alpha(Theme.BG, 0.86f));
        g.fill(px + 7, py + 6, px + 9, py + 21, Theme.ORANGE);
        g.text(mc.font, money, px + 15, py + 6, Theme.TEXT, true);
        g.text(mc.font, level, px + w - mc.font.width(level) - 8, py + 6, Theme.CYAN, true);
        int barW = w - 16;
        float progress = ClientEconomyState.xpNeeded <= 0 ? 0f : Math.max(0f, Math.min(1f, ClientEconomyState.xp / (float) ClientEconomyState.xpNeeded));
        g.fill(px + 8, py + 21, px + 8 + barW, py + 24, Theme.alpha(Theme.TEXT, 0.18f));
        g.fill(px + 8, py + 21, px + 8 + (int)(barW * progress), py + 24, Theme.CYAN);
    }
}
