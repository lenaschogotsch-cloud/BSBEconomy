package com.bsbeconomy.client;

import com.bsbeconomy.BSBEconomy;
import com.bsbeconomy.Packets;
import com.bsbeconomy.WheelDef;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Grosses Glücksrad im glatten, abgerundeten Design. Der Server bestimmt den Gewinn, der Client animiert. */
public class WheelScreen extends Screen {
    private enum Phase { IDLE, WAITING, LANDING, DONE, USED }

    private static final int[] SLICE_COLORS = {
            0xFF7C5CFF, 0xFF2AA9D6, 0xFF3DD68C, 0xFFF5A524, 0xFFE5484D,
            0xFFFFC400, // Jackpot (Index 5)
            0xFF4C8DFF, 0xFFFF6FB5, 0xFF1FB5A3, 0xFFB26BFF};
    private static final double TAU = Math.PI * 2.0;
    private static final long LAND_MS = 7000L;
    private static final Identifier WHEEL_TEX_ID = BSBEconomy.id("wheel_disc");
    private static final int TEX_SIZE = 256;

    private record Spark(double x, double y, double vx, double vy, int color, long born) {}

    private Phase phase = Phase.IDLE;
    private double rot = 0.0;
    private long lastTick = System.currentTimeMillis();
    private long openedAt = System.currentTimeMillis();
    private long landStart;
    private double landFrom, landTo;
    private int resultSegment = -1;
    private long resultPrize;
    private boolean resultJackpot;
    private long doneAt;
    private final List<Spark> sparks = new ArrayList<>();
    private final Random random = new Random();
    private int btnX, btnY, btnW, btnH, backX, backY, backW, backH;
    private static WheelScreen active;
    private DynamicTexture wheelTex;
    private boolean autoSpin;

    public WheelScreen() {
        this(false);
    }

    public WheelScreen(boolean autoSpin) {
        super(Component.translatable("bsbeconomy.wheel.screen_title"));
        this.autoSpin = autoSpin;
        active = this;
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("bsbeconomy." + key, args).getString();
    }

    public static boolean busy() {
        return active != null && (active.phase == Phase.WAITING || active.phase == Phase.LANDING);
    }

    public static void onResult(Packets.WheelResult r) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (!(mc.gui.screen() instanceof WheelScreen)) {
            mc.gui.setScreen(new WheelScreen());
        }
        if (mc.gui.screen() instanceof WheelScreen ws) ws.receive(r);
    }

    private void receive(Packets.WheelResult r) {
        if (r.segment() < 0) { phase = Phase.USED; return; }
        resultSegment = r.segment();
        resultPrize = r.prize();
        resultJackpot = r.jackpot();
        double mid = sliceMid(resultSegment);
        double base = -Math.PI / 2.0 - mid;
        double target = base + Math.ceil((rot + TAU * 6 - base) / TAU) * TAU;
        double span = sliceSpan(resultSegment);
        target += (random.nextDouble() - 0.5) * span * 0.55;
        landFrom = rot;
        landTo = target;
        landStart = System.currentTimeMillis();
        phase = Phase.LANDING;
    }

    // ------------------------------------------------------------ Geometrie

    private static double totalWeight() {
        double t = 0;
        for (float w : WheelDef.WEIGHTS) t += w;
        return t;
    }

    private static double sliceStart(int i) {
        double acc = 0;
        for (int k = 0; k < i; k++) acc += WheelDef.WEIGHTS[k];
        return acc / totalWeight() * TAU;
    }

    private static double sliceSpan(int i) { return WheelDef.WEIGHTS[i] / totalWeight() * TAU; }
    private static double sliceMid(int i) { return sliceStart(i) + sliceSpan(i) / 2.0; }

    private static int sliceAt(double phi) {
        double p = ((phi % TAU) + TAU) % TAU;
        double acc = 0, tw = totalWeight();
        for (int i = 0; i < WheelDef.WEIGHTS.length; i++) {
            acc += WheelDef.WEIGHTS[i] / tw * TAU;
            if (p < acc) return i;
        }
        return WheelDef.WEIGHTS.length - 1;
    }

    private static String label(long prize) {
        if (prize >= WheelDef.JACKPOT) return tr("wheel.jackpot_short");
        return Long.toString(prize);
    }

    // ------------------------------------------------------------ Logik

    private void spin() {
        if (phase != Phase.IDLE) return;
        phase = Phase.WAITING;
        ClientPlayNetworking.send(Packets.WheelSpin.INSTANCE);
    }

    private void tick(long now) {
        double dt = Math.min(0.1, (now - lastTick) / 1000.0);
        lastTick = now;
        switch (phase) {
            case IDLE, USED -> rot += dt * 0.35;
            case WAITING -> rot += dt * 16.0;
            case LANDING -> {
                float t = Math.min(1f, (now - landStart) / (float) LAND_MS);
                double e = 1.0 - Math.pow(1.0 - t, 4.0);
                rot = landFrom + (landTo - landFrom) * e;
                if (t >= 1f) {
                    phase = Phase.DONE;
                    doneAt = now;
                    finish();
                }
            }
            default -> { }
        }
        sparks.removeIf(s -> now - s.born() > 2200);
    }

    private void finish() {
        if (ClientEconomyState.pendingBalance >= 0) {
            ClientEconomyState.balance = ClientEconomyState.pendingBalance;
            ClientEconomyState.pendingBalance = -1L;
        }
        int n = resultJackpot ? 140 : 40;
        double cx = this.width / 2.0, cy = this.height / 2.0;
        for (int i = 0; i < n; i++) {
            double a = random.nextDouble() * TAU, sp = 40 + random.nextDouble() * (resultJackpot ? 230 : 130);
            sparks.add(new Spark(cx, cy, Math.cos(a) * sp, Math.sin(a) * sp - 40, SLICE_COLORS[random.nextInt(SLICE_COLORS.length)], System.currentTimeMillis()));
        }
        EconomyNotifications.self(
                Component.translatable(resultJackpot ? "bsbeconomy.wheel.jackpot" : "bsbeconomy.wheel.screen_title"),
                Component.translatable("bsbeconomy.wheel.won_notify", BigFont.number(resultPrize)));
    }

    private void ensureWheelTexture() {
        if (wheelTex != null || this.minecraft == null) return;
        wheelTex = new DynamicTexture(() -> "bsbeconomy_wheel", TEX_SIZE, TEX_SIZE, true);
        NativeImage img = wheelTex.getPixels();
        if (img != null) {
            double half = TEX_SIZE / 2.0;
            double rad = half - 2.0;
            for (int py = 0; py < TEX_SIZE; py++) {
                double dy = py + 0.5 - half;
                for (int px = 0; px < TEX_SIZE; px++) {
                    double dx = px + 0.5 - half;
                    double dist = Math.hypot(dx, dy);
                    if (dist > rad + 1.0) {
                        img.setPixel(px, py, 0);
                        continue;
                    }
                    double edgeAlpha = Math.max(0.0, Math.min(1.0, rad + 0.5 - dist));
                    double phi = Math.atan2(dy, dx);
                    int idx = sliceAt(phi);
                    double pn = ((phi % TAU) + TAU) % TAU;
                    double fromStart = (pn - sliceStart(idx)) * dist;
                    double toEnd = (sliceStart(idx) + sliceSpan(idx) - pn) * dist;
                    int color = SLICE_COLORS[idx % SLICE_COLORS.length];
                    if (dist > rad - 5.0) color = Theme.mix(color, 0xFF000000, 0.35f);
                    else if (fromStart < 1.8 || toEnd < 1.8) color = Theme.mix(color, 0xFFFFFFFF, 0.55f);
                    else color = Theme.mix(color, 0xFF000000, (float) (dist / rad) * 0.20f);
                    int a = (int) (edgeAlpha * 255.0) & 0xFF;
                    img.setPixel(px, py, (a << 24) | (color & 0xFFFFFF));
                }
            }
            wheelTex.upload();
        }
        this.minecraft.getTextureManager().register(WHEEL_TEX_ID, wheelTex);
    }

    // ------------------------------------------------------------ Zeichnen

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        ensureWheelTexture();
        long now = System.currentTimeMillis();
        if (autoSpin && phase == Phase.IDLE) { autoSpin = false; spin(); }
        tick(now);
        float open = Math.min(1f, (now - openedAt) / 300f);
        float p = 1f - (1f - open) * (1f - open);
        int accent = Theme.accent();

        g.fill(0, 0, this.width, this.height, Theme.alpha(Theme.bg(), 0.94f * p));
        // Weiche schwebende Hintergrund-Lichter
        for (int i = 0; i < 22; i++) {
            double a = now / 1800.0 + i * 0.7;
            int sx = (int) (this.width * (0.5 + 0.48 * Math.sin(a * 0.9 + i)));
            int sy = (int) (this.height * (0.5 + 0.46 * Math.cos(a * 0.7 + i * 1.3)));
            Theme.circle(g, sx, sy, 2.0f, Theme.alpha(SLICE_COLORS[i % SLICE_COLORS.length], 0.32f * p));
        }

        int cx = this.width / 2;
        int R = Math.max(44, Math.min(124, Math.min(this.height - 104, this.width - 50) / 2));
        int cy = this.height / 2 - 4;

        // Titel (glatt skaliert statt Pixelschrift)
        if (cy - R - 34 >= 4) {
            drawScaledCentered(g, tr("wheel.banner"), cx, cy - R - 34, 1.8f, Theme.alpha(0xFFFFC400, p));
        }

        // Glatter Aussenring + runde Lampen
        Theme.circle(g, cx, cy, R + 10f, Theme.alpha(Theme.sidebar(), p));
        Theme.ring(g, cx, cy, R + 10f, 1.5f, Theme.alpha(Theme.border(), p));
        int bulbs = 28;
        for (int i = 0; i < bulbs; i++) {
            double a = i * TAU / bulbs;
            boolean on = phase == Phase.LANDING || phase == Phase.WAITING ? ((i + now / 90) % 2 == 0) : ((i + now / 400) % 2 == 0);
            int bx = cx + (int) Math.round(Math.cos(a) * (R + 6));
            int by = cy + (int) Math.round(Math.sin(a) * (R + 6));
            Theme.circle(g, bx, by, 1.8f, Theme.alpha(on ? 0xFFFFE08A : 0xFF4A4330, p));
        }

        // Glattes rotierendes Rad aus DynamicTexture
        if (wheelTex != null) {
            float scale = (R * 2f) / (float) TEX_SIZE;
            g.pose().pushMatrix();
            g.pose().translate(cx, cy);
            g.pose().rotate((float) rot);
            g.pose().scale(scale, scale);
            g.blit(RenderPipelines.GUI_TEXTURED, WHEEL_TEX_ID, -TEX_SIZE / 2, -TEX_SIZE / 2, 0f, 0f, TEX_SIZE, TEX_SIZE, TEX_SIZE, TEX_SIZE);
            g.pose().popMatrix();
        }

        // Beschriftung der Felder (waagerecht und gut lesbar)
        for (int i = 0; i < WheelDef.PRIZES.length; i++) {
            double a = rot + sliceMid(i);
            double lr = R * 0.72;
            String s = label(WheelDef.PRIZES[i]);
            int tx = cx + (int) (Math.cos(a) * lr) - this.font.width(s) / 2;
            int ty = cy + (int) (Math.sin(a) * lr) - this.font.lineHeight / 2;
            boolean jp = WheelDef.PRIZES[i] >= WheelDef.JACKPOT;
            g.text(this.font, s, tx, ty, Theme.alpha(jp ? 0xFF3A2A00 : 0xFFFFFFFF, p), !jp);
        }

        // Runde Nabe
        Theme.circle(g, cx, cy, 15f, Theme.alpha(Theme.bg(), p));
        Theme.circle(g, cx, cy, 10f, Theme.alpha(accent, p));

        // Glatter Zeiger oben
        int ptop = cy - R - 14;
        for (int r = 0; r < 14; r++) {
            int half = Math.max(1, 7 - (r * 7) / 14);
            Theme.pill(g, cx - half, ptop + r, cx + half + 1, ptop + r + 1, Theme.alpha(0xFFFFFFFF, p));
        }

        // Button / Status (weiche Pill-Form)
        btnW = 160; btnH = 24; btnX = cx - btnW / 2; btnY = cy + R + 18;
        backW = 72; backH = 20; backX = 10; backY = 10;
        boolean canSpin = phase == Phase.IDLE;
        boolean hover = canSpin && mouseX >= btnX && mouseX < btnX + btnW && mouseY >= btnY && mouseY < btnY + btnH;
        String label = switch (phase) {
            case IDLE -> tr("wheel.spin");
            case WAITING, LANDING -> "...";
            case DONE -> tr("wheel.done");
            case USED -> tr("wheel.used");
        };
        int bg = phase == Phase.DONE || phase == Phase.USED ? Theme.hover() : (hover ? Theme.accentHover() : accent);
        if (phase == Phase.WAITING || phase == Phase.LANDING) bg = Theme.hover();
        if (canSpin) {
            int pad = (int) Math.round(1.5 + Math.sin(now / 260.0));
            Theme.pill(g, btnX - pad, btnY - pad, btnX + btnW + pad, btnY + btnH + pad, Theme.alpha(accent, 0.35f * p));
        }
        Theme.pill(g, btnX, btnY, btnX + btnW, btnY + btnH, Theme.alpha(bg, p));
        g.text(this.font, label, cx - this.font.width(label) / 2, btnY + (btnH - this.font.lineHeight) / 2 + 1,
                Theme.alpha(canSpin ? 0xFF14161C : Theme.TEXT, p), false);

        String hint = switch (phase) {
            case IDLE -> tr("wheel.hint_idle");
            case WAITING -> tr("wheel.hint_waiting");
            case LANDING -> tr("wheel.hint_landing");
            case DONE -> tr(resultJackpot ? "wheel.hint_jackpot" : "wheel.hint_done");
            case USED -> tr("wheel.hint_used");
        };
        g.text(this.font, hint, cx - this.font.width(hint) / 2, btnY + btnH + 8, Theme.alpha(Theme.MUTED, p), false);

        boolean bh = mouseX >= backX && mouseX < backX + backW && mouseY >= backY && mouseY < backY + backH;
        Theme.pill(g, backX, backY, backX + backW, backY + backH, Theme.alpha(bh ? Theme.hover() : Theme.card(), p));
        String backTxt = tr("common.back");
        g.text(this.font, backTxt, backX + (backW - this.font.width(backTxt)) / 2, backY + 6, Theme.alpha(Theme.TEXT, p), false);

        // Gewinn-Overlay (glatt & abgerundet)
        if (phase == Phase.DONE) {
            float t = Math.min(1f, (now - doneAt) / 450f);
            float pop = 1f - (float) Math.pow(1f - t, 3);
            String txt = "+" + BigFont.number(resultPrize);
            float scale = Math.max(2.0f, Math.min(resultJackpot ? 4.2f : 3.6f, (this.width - 60f) / Math.max(1f, this.font.width(txt) * 1.4f)));
            int bw2 = (int) (this.font.width(txt) * scale) + 46;
            int bh2 = (int) (this.font.lineHeight * scale) + 38;
            int boxW = Math.max(24, (int) (bw2 * pop));
            int boxH = Math.max(24, (int) (bh2 * pop));
            int bxx = cx - boxW / 2, byy = cy - boxH / 2;
            Theme.card(g, bxx, byy, bxx + boxW, byy + boxH, 14, 0xF2121622,
                    Theme.alpha(resultJackpot ? 0xFFFFC400 : accent, 0.9f));
            if (pop > 0.9f) {
                drawScaledCentered(g, txt, cx, cy - (int) (this.font.lineHeight * scale / 2f) - 4, scale,
                        resultJackpot ? 0xFFFFC400 : Theme.GREEN);
                String sub = tr(resultJackpot ? "wheel.jackpot" : "common.coins");
                g.text(this.font, sub, cx - this.font.width(sub) / 2, byy + boxH - 16,
                        resultJackpot ? 0xFFFFFFFF : Theme.MUTED, resultJackpot);
            }
        }

        // Weiche Konfetti-Kreise
        for (Spark s : sparks) {
            double t = (now - s.born()) / 1000.0;
            int px = (int) (s.x() + s.vx() * t), py = (int) (s.y() + s.vy() * t + 160 * t * t);
            float a = (float) Math.max(0, 1.0 - t / 2.2);
            Theme.circle(g, px, py, 2.2f, Theme.alpha(s.color(), a));
        }
    }

    private void drawScaledCentered(GuiGraphicsExtractor g, String s, int cx, int y, float scale, int color) {
        int w = this.font.width(s);
        g.pose().pushMatrix();
        g.pose().translate(cx - (w * scale) / 2f, y);
        g.pose().scale(scale, scale);
        g.text(this.font, s, 0, 0, color, true);
        g.pose().popMatrix();
    }

    // ------------------------------------------------------------ Eingabe

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 || event.button() == 1) {
            double x = event.x(), y = event.y();
            if (x >= backX && x < backX + backW && y >= backY && y < backY + backH) { this.onClose(); return true; }
            if (phase == Phase.IDLE && x >= btnX && x < btnX + btnW && y >= btnY && y < btnY + btnH) { spin(); return true; }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() {
        if (wheelTex != null && this.minecraft != null) {
            this.minecraft.getTextureManager().release(WHEEL_TEX_ID);
            wheelTex.close();
            wheelTex = null;
        }
        super.removed();
    }

    @Override
    public void onClose() {
        if (busy()) return;
        if (ClientEconomyState.pendingBalance >= 0) {
            ClientEconomyState.balance = ClientEconomyState.pendingBalance;
            ClientEconomyState.pendingBalance = -1L;
        }
        active = null;
        if (this.minecraft != null) this.minecraft.gui.setScreen(new EconomyScreen());
    }
}
