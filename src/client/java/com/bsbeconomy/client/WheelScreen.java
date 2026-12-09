package com.bsbeconomy.client;

import com.bsbeconomy.Packets;
import com.bsbeconomy.WheelDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Grosses Glücksrad. Der Server bestimmt den Gewinn, der Client zeigt nur die Animation. */
public class WheelScreen extends Screen {
    private enum Phase { IDLE, WAITING, LANDING, DONE, USED }

    private static final int[] SLICE_COLORS = {
            0xFF7C5CFF, 0xFF2AA9D6, 0xFF3DD68C, 0xFFF5A524, 0xFFE5484D,
            0xFFFFC400, // Jackpot (Index 5)
            0xFF4C8DFF, 0xFFFF6FB5, 0xFF1FB5A3, 0xFFB26BFF};
    private static final double TAU = Math.PI * 2.0;
    private static final long LAND_MS = 7000L;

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

    private boolean autoSpin;

    public WheelScreen() {
        this(false);
    }

    /** autoSpin = true: das Rad startet sofort (Klick auf DREHEN im Menue). */
    public WheelScreen(boolean autoSpin) {
        super(Component.literal("Glücksrad"));
        this.autoSpin = autoSpin;
        active = this;
    }

    /** Wahr, solange der Gewinn noch nicht enthuellt wurde (Kontostand wird bis dahin zurueckgehalten). */
    public static boolean busy() {
        return active != null && (active.phase == Phase.WAITING || active.phase == Phase.LANDING);
    }

    /** Wird vom Netzwerk-Handler aufgerufen, sobald der Server das Ergebnis meldet. */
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
        // Zeiger oben (-90 Grad): rot + mid == -PI/2  (mod TAU). Mindestens 6 volle Umdrehungen.
        double base = -Math.PI / 2.0 - mid;
        double target = base + Math.ceil((rot + TAU * 6 - base) / TAU) * TAU;
        // Kleine zufaellige Abweichung innerhalb des Feldes, damit es nicht immer mittig stoppt.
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
        if (prize >= WheelDef.JACKPOT) return "1 MIO";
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
                double e = 1.0 - Math.pow(1.0 - t, 4.0); // easeOutQuart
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
        EconomyNotifications.self(resultJackpot ? "JACKPOT!" : "Glücksrad", "+" + BigFont.number(resultPrize) + " Coins gewonnen");
    }

    // ------------------------------------------------------------ Zeichnen

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        long now = System.currentTimeMillis();
        if (autoSpin && phase == Phase.IDLE) { autoSpin = false; spin(); }
        tick(now);
        float open = Math.min(1f, (now - openedAt) / 300f);
        float p = 1f - (1f - open) * (1f - open);
        int accent = Theme.accent();

        g.fill(0, 0, this.width, this.height, Theme.alpha(0xFF0B0D12, 0.92f * p));
        // Hintergrund-Glimmer
        for (int i = 0; i < 24; i++) {
            double a = now / 1800.0 + i * 0.7;
            int sx = (int) (this.width * (0.5 + 0.48 * Math.sin(a * 0.9 + i)));
            int sy = (int) (this.height * (0.5 + 0.46 * Math.cos(a * 0.7 + i * 1.3)));
            g.fill(sx, sy, sx + 2, sy + 2, Theme.alpha(SLICE_COLORS[i % SLICE_COLORS.length], 0.35f * p));
        }

        int cx = this.width / 2;
        int R = Math.max(40, Math.min(125, Math.min(this.height - 100, this.width - 50) / 2));
        int cy = this.height / 2 - 4;

        // Titel
        if (cy - R - 38 >= 4) BigFont.drawCentered(g, "JACKPOT 1 MIO", cx, cy - R - 38, 2, Theme.alpha(0xFFFFC400, p));

        // Aeusserer Ring + Lampen
        drawDisc(g, cx, cy, R + 9, 0xFF1A1D27, 4);
        int bulbs = 28;
        for (int i = 0; i < bulbs; i++) {
            double a = i * TAU / bulbs;
            boolean on = phase == Phase.LANDING || phase == Phase.WAITING ? ((i + now / 90) % 2 == 0) : ((i + now / 400) % 2 == 0);
            int bx = cx + (int) (Math.cos(a) * (R + 6)), by = cy + (int) (Math.sin(a) * (R + 6));
            g.fill(bx - 1, by - 1, bx + 2, by + 2, on ? 0xFFFFE08A : 0xFF4A4330);
        }

        // Felder (Rasterzellen, damit keine Rotation noetig ist)
        int cell = 4;
        for (int dy = -R; dy < R; dy += cell) {
            for (int dx = -R; dx < R; dx += cell) {
                double mx = dx + cell / 2.0, my = dy + cell / 2.0;
                double dist = Math.sqrt(mx * mx + my * my);
                if (dist > R) continue;
                double phi = Math.atan2(my, mx) - rot;
                int idx = sliceAt(phi);
                double pn = ((phi % TAU) + TAU) % TAU;
                double fromStart = (pn - sliceStart(idx)) * dist;
                double toEnd = (sliceStart(idx) + sliceSpan(idx) - pn) * dist;
                int color = SLICE_COLORS[idx % SLICE_COLORS.length];
                if (dist > R - 4) color = Theme.mix(color, 0xFF000000, 0.35f);
                else if (fromStart < 1.6 || toEnd < 1.6) color = Theme.mix(color, 0xFFFFFFFF, 0.55f);
                else color = Theme.mix(color, 0xFF000000, (float) (dist / R) * 0.22f);
                g.fill(cx + dx, cy + dy, cx + dx + cell, cy + dy + cell, Theme.alpha(color, p));
            }
        }

        // Beschriftung der Felder (bleibt waagerecht und gut lesbar)
        for (int i = 0; i < WheelDef.PRIZES.length; i++) {
            double a = rot + sliceMid(i);
            double lr = R * 0.74;
            String s = label(WheelDef.PRIZES[i]);
            int tx = cx + (int) (Math.cos(a) * lr) - this.font.width(s) / 2;
            int ty = cy + (int) (Math.sin(a) * lr) - this.font.lineHeight / 2;
            boolean jp = WheelDef.PRIZES[i] >= WheelDef.JACKPOT;
            g.text(this.font, s, tx, ty, jp ? 0xFF3A2A00 : 0xFFFFFFFF, !jp);
        }

        // Nabe
        drawDisc(g, cx, cy, 15, 0xFF14161C, 3);
        drawDisc(g, cx, cy, 10, accent, 3);

        // Zeiger oben
        int ptop = cy - R - 14;
        for (int r = 0; r < 14; r++) {
            int half = 8 - (r * 8) / 14;
            g.fill(cx - half, ptop + r, cx + half + 1, ptop + r + 1, 0xFFFFFFFF);
        }
        g.fill(cx - 1, ptop + 14, cx + 2, ptop + 16, 0xFFFFFFFF);

        // Button / Status
        btnW = 150; btnH = 24; btnX = cx - btnW / 2; btnY = cy + R + 18;
        backW = 64; backH = 18; backX = 10; backY = 10;
        boolean canSpin = phase == Phase.IDLE;
        boolean hover = canSpin && mouseX >= btnX && mouseX < btnX + btnW && mouseY >= btnY && mouseY < btnY + btnH;
        String label = switch (phase) {
            case IDLE -> "DREHEN";
            case WAITING, LANDING -> "...";
            case DONE -> "FERTIG";
            case USED -> "SCHON GEDREHT";
        };
        int bg = phase == Phase.DONE || phase == Phase.USED ? Theme.HOVER : (hover ? Theme.accentHover() : accent);
        if (phase == Phase.WAITING || phase == Phase.LANDING) bg = Theme.HOVER;
        if (canSpin) { // sanftes Pulsieren, damit der Knopf auffaellt
            int pad = (int) Math.round(1 + Math.sin(now / 260.0));
            Theme.round(g, btnX - pad, btnY - pad, btnX + btnW + pad, btnY + btnH + pad, Theme.alpha(accent, 0.35f));
        }
        Theme.round(g, btnX, btnY, btnX + btnW, btnY + btnH, Theme.alpha(bg, p));
        g.text(this.font, label, cx - this.font.width(label) / 2, btnY + (btnH - this.font.lineHeight) / 2,
                canSpin ? 0xFF14161C : Theme.TEXT, false);

        String hint = switch (phase) {
            case IDLE -> "1 Gratis-Dreh pro Tag. Gewinne meist Geld - der Jackpot ist sehr selten.";
            case WAITING -> "Das Rad dreht sich...";
            case LANDING -> "Gleich ist es soweit...";
            case DONE -> resultJackpot ? "JACKPOT! Unglaublich!" : "Komm morgen wieder fuer den naechsten Dreh.";
            case USED -> "Dein Gratis-Dreh ist heute schon verbraucht. Komm morgen wieder!";
        };
        g.text(this.font, hint, cx - this.font.width(hint) / 2, btnY + btnH + 8, Theme.MUTED, false);

        boolean bh = mouseX >= backX && mouseX < backX + backW && mouseY >= backY && mouseY < backY + backH;
        Theme.round(g, backX, backY, backX + backW, backY + backH, Theme.alpha(bh ? 0xFF30354A : Theme.HOVER, p));
        g.text(this.font, "Zurueck", backX + (backW - this.font.width("Zurueck")) / 2, backY + 5, Theme.TEXT, false);

        // Gewinn gross anzeigen
        if (phase == Phase.DONE) {
            float t = Math.min(1f, (now - doneAt) / 450f);
            float pop = 1f - (float) Math.pow(1f - t, 3);
            String txt = "+" + BigFont.number(resultPrize);
            int scale = Math.max(3, Math.min(resultJackpot ? 8 : 7, (this.width - 40) / Math.max(1, txt.length() * 4)));
            int bw2 = BigFont.width(txt, scale) + 40, bh2 = BigFont.height(scale) + 40;
            int boxW = (int) (bw2 * pop), boxH = (int) (bh2 * pop);
            int bxx = cx - boxW / 2, byy = cy - boxH / 2;
            Theme.round(g, bxx - 2, byy - 2, bxx + boxW + 2, byy + boxH + 2, Theme.alpha(resultJackpot ? 0xFFFFC400 : accent, 0.9f));
            Theme.round(g, bxx, byy, bxx + boxW, byy + boxH, 0xF0121520);
            if (pop > 0.9f) {
                BigFont.drawCentered(g, txt, cx, cy - BigFont.height(scale) / 2 - 4, scale, resultJackpot ? 0xFFFFC400 : 0xFF3DD68C);
                String sub = resultJackpot ? "JACKPOT" : "Coins";
                if (resultJackpot) BigFont.drawCentered(g, sub, cx, byy + boxH - 18, 2, 0xFFFFFFFF);
                else g.text(this.font, sub, cx - this.font.width(sub) / 2, byy + boxH - 15, Theme.MUTED, false);
            }
        }

        // Konfetti
        for (Spark s : sparks) {
            double t = (now - s.born()) / 1000.0;
            int px = (int) (s.x() + s.vx() * t), py = (int) (s.y() + s.vy() * t + 160 * t * t);
            float a = (float) Math.max(0, 1.0 - t / 2.2);
            g.fill(px, py, px + 3, py + 3, Theme.alpha(s.color(), a));
        }
    }

    private static void drawDisc(GuiGraphicsExtractor g, int cx, int cy, int r, int color, int cell) {
        for (int dy = -r; dy < r; dy += cell) {
            for (int dx = -r; dx < r; dx += cell) {
                double mx = dx + cell / 2.0, my = dy + cell / 2.0;
                if (mx * mx + my * my <= (double) r * r) g.fill(cx + dx, cy + dy, cx + dx + cell, cy + dy + cell, color);
            }
        }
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
    public void onClose() {
        if (busy()) return; // waehrend des Drehens nicht schliessen, damit nichts verpasst wird
        if (ClientEconomyState.pendingBalance >= 0) {
            ClientEconomyState.balance = ClientEconomyState.pendingBalance;
            ClientEconomyState.pendingBalance = -1L;
        }
        active = null;
        if (this.minecraft != null) this.minecraft.gui.setScreen(new EconomyScreen());
    }
}
