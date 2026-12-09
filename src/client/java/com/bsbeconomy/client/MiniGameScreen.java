package com.bsbeconomy.client;

import com.bsbeconomy.Packets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Minispiel mit wechselnden Spielen: Jump'n'Run, Muenzen fangen, Ziele treffen.
 * Bedienung nur mit der Maus (Klick/Tap), damit es auch per Touch funktioniert.
 * Die Belohnung begrenzt der Server (Cooldown + Obergrenze).
 */
public class MiniGameScreen extends Screen {
    private static final String[] NAMES = {"JUMP 'N' RUN", "MUENZEN FANGEN", "ZIELE TREFFEN"};
    private static final String[] HELP = {
            "Klicke, um zu springen. Weiche den Huerden aus!",
            "Bewege die Maus und fange Muenzen. Weiche den roten Bomben aus!",
            "Klicke die Ziele, bevor sie verschwinden. 3 Fehler = Ende."};
    private enum State { READY, RUNNING, OVER }

    private static int lastGame = -1;
    private static int best = 0;

    private final Random random = new Random();
    private State state = State.READY;
    private int game;
    private long lastNano = System.nanoTime();
    private long stateAt = System.currentTimeMillis();
    private double score;
    private int lives;
    private int mouseXs, mouseYs;
    private int ax, ay, aw = 320, ah = 156;
    private int startX, startY, startW = 120, startH = 22, backX, backY, backW = 64, backH = 18;

    // Jump 'n' Run
    private double py, vy, speed, nextObstacle;
    private final List<double[]> obstacles = new ArrayList<>(); // x, w, h
    // Muenzen
    private final List<double[]> drops = new ArrayList<>();      // x, y, type(0 muenze, 1 bombe), vy
    private double spawnTimer;
    // Ziele
    private final List<double[]> targets = new ArrayList<>();    // x, y, born(ms), life(ms)
    private double targetTimer;

    public MiniGameScreen() {
        super(Component.literal("Minispiel"));
        pickGame();
    }

    private void pickGame() {
        int g;
        do { g = random.nextInt(NAMES.length); } while (g == lastGame);
        game = g;
        lastGame = g;
    }

    private void reset() {
        score = 0; lives = 3; speed = 130; py = 0; vy = 0; nextObstacle = 120;
        obstacles.clear(); drops.clear(); targets.clear();
        spawnTimer = 0; targetTimer = 0.4;
        state = State.RUNNING; stateAt = System.currentTimeMillis();
    }

    private void gameOver() {
        state = State.OVER; stateAt = System.currentTimeMillis();
        int s = (int) score;
        if (s > best) best = s;
        if (s > 0) ClientPlayNetworking.send(new Packets.MiniGameScore(game, s));
    }

    // ------------------------------------------------------------ Logik

    private void update(double dt) {
        if (state != State.RUNNING) return;
        switch (game) {
            case 0 -> updateJump(dt);
            case 1 -> updateCoins(dt);
            default -> updateTargets(dt);
        }
    }

    private void updateJump(double dt) {
        speed += dt * 6; score += dt * speed / 8.0;
        vy -= 780 * dt; py += vy * dt;
        if (py <= 0) { py = 0; vy = 0; }
        nextObstacle -= speed * dt;
        if (nextObstacle <= 0) {
            double w = 8 + random.nextInt(10), h = 12 + random.nextInt(16);
            obstacles.add(new double[]{aw + 10, w, h});
            nextObstacle = 120 + random.nextInt(130) + speed * 0.25;
        }
        for (double[] o : obstacles) o[0] -= speed * dt;
        obstacles.removeIf(o -> o[0] + o[1] < -4);
        // Spieler: Box x 30..42, Hoehe py..py+14 ueber dem Boden
        for (double[] o : obstacles) {
            boolean overlapX = 30 + 11 > o[0] && 30 < o[0] + o[1];
            boolean overlapY = py < o[2] - 1;
            if (overlapX && overlapY) { gameOver(); return; }
        }
    }

    private void updateCoins(double dt) {
        spawnTimer -= dt;
        double rate = Math.max(0.28, 0.75 - score * 0.012);
        if (spawnTimer <= 0) {
            boolean bomb = random.nextInt(100) < 22;
            drops.add(new double[]{10 + random.nextInt(aw - 20), -8, bomb ? 1 : 0, 70 + random.nextInt(40) + score * 2});
            spawnTimer = rate;
        }
        int padW = 44;
        double padX = Math.max(0, Math.min(aw - padW, mouseXs - ax - padW / 2.0));
        List<double[]> keep = new ArrayList<>();
        for (double[] d : drops) {
            d[1] += d[3] * dt;
            boolean caught = d[1] + 8 >= ah - 12 && d[1] <= ah - 4 && d[0] + 8 > padX && d[0] < padX + padW;
            if (caught) {
                if (d[2] == 1) { lives--; if (lives <= 0) { gameOver(); return; } }
                else score += 1;
                continue;
            }
            if (d[1] > ah) {
                if (d[2] == 0) { lives--; if (lives <= 0) { gameOver(); return; } }
                continue;
            }
            keep.add(d);
        }
        drops.clear(); drops.addAll(keep);
    }

    private void updateTargets(double dt) {
        long now = System.currentTimeMillis();
        targetTimer -= dt;
        double life = Math.max(650, 1500 - score * 35);
        if (targetTimer <= 0 && targets.size() < 3) {
            targets.add(new double[]{8 + random.nextInt(aw - 40), 8 + random.nextInt(ah - 40), now, life});
            targetTimer = Math.max(0.35, 0.8 - score * 0.01);
        }
        List<double[]> keep = new ArrayList<>();
        for (double[] t : targets) {
            if (now - t[2] > t[3]) { lives--; if (lives <= 0) { gameOver(); return; } continue; }
            keep.add(t);
        }
        targets.clear(); targets.addAll(keep);
    }

    // ------------------------------------------------------------ Zeichnen

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        long nano = System.nanoTime();
        double dt = Math.min(0.05, (nano - lastNano) / 1_000_000_000.0);
        lastNano = nano;
        mouseXs = mouseX; mouseYs = mouseY;
        update(dt);

        long now = System.currentTimeMillis();
        int accent = Theme.accent();
        g.fill(0, 0, this.width, this.height, 0xE80B0D12);
        ax = (this.width - aw) / 2;
        ay = (this.height - ah) / 2 + 6;

        // Kopf
        String title = NAMES[game];
        g.text(this.font, title, ax, ay - 26, accent, true);
        String stat = "Punkte " + (int) score + "   Rekord " + best + (state == State.RUNNING && game != 0 ? "   Leben " + Math.max(0, lives) : "");
        g.text(this.font, stat, ax + aw - this.font.width(stat), ay - 26, Theme.TEXT, true);
        g.fill(ax, ay - 14, ax + 28, ay - 12, accent);

        // Arena
        Theme.round(g, ax - 3, ay - 3, ax + aw + 3, ay + ah + 3, Theme.alpha(accent, 0.55f));
        Theme.round(g, ax, ay, ax + aw, ay + ah, 0xFF171A24);
        // Parallax-Sterne
        for (int i = 0; i < 22; i++) {
            int sx = (int) (((i * 97 + (state == State.RUNNING && game == 0 ? now / 18 * (1 + i % 3) : now / 60)) % aw + aw) % aw);
            int sy = (i * 37) % (ah - 30);
            g.fill(ax + aw - 1 - sx, ay + sy, ax + aw - sx, ay + sy + 1, Theme.alpha(Theme.TEXT, 0.25f + 0.15f * (i % 3)));
        }

        switch (game) {
            case 0 -> drawJump(g, now, accent);
            case 1 -> drawCoins(g, now);
            default -> drawTargets(g, now, accent);
        }

        // Start- / Ende-Ansicht
        startX = ax + (aw - startW) / 2; startY = ay + ah - 40;
        if (state != State.RUNNING) {
            g.fill(ax, ay, ax + aw, ay + ah, 0xAA10131B);
            String head = state == State.READY ? NAMES[game] : "GAME OVER  -  " + (int) score + " Punkte";
            g.text(this.font, head, ax + (aw - this.font.width(head)) / 2, ay + 26, Theme.TEXT, true);
            String help = state == State.READY ? HELP[game] : "Belohnung: max. alle 2 Minuten, wird automatisch gutgeschrieben.";
            int hw = Math.min(aw - 20, this.font.width(help));
            String shown = help;
            while (this.font.width(shown) > aw - 16 && shown.length() > 4) shown = shown.substring(0, shown.length() - 4) + "..";
            g.text(this.font, shown, ax + (aw - this.font.width(shown)) / 2, ay + 44, Theme.MUTED, false);
            boolean hover = mouseX >= startX && mouseX < startX + startW && mouseY >= startY && mouseY < startY + startH;
            int pad = (int) Math.round(1 + Math.sin(now / 240.0));
            Theme.round(g, startX - pad, startY - pad, startX + startW + pad, startY + startH + pad, Theme.alpha(accent, 0.3f));
            Theme.round(g, startX, startY, startX + startW, startY + startH, hover ? Theme.accentHover() : accent);
            String lbl = state == State.READY ? "START" : "NAECHSTES SPIEL";
            g.text(this.font, lbl, startX + (startW - this.font.width(lbl)) / 2, startY + 7, 0xFF14161C, false);
        }

        backX = 10; backY = 10;
        boolean bh = mouseX >= backX && mouseX < backX + backW && mouseY >= backY && mouseY < backY + backH;
        Theme.round(g, backX, backY, backX + backW, backY + backH, bh ? 0xFF30354A : Theme.HOVER);
        g.text(this.font, "Zurueck", backX + (backW - this.font.width("Zurueck")) / 2, backY + 5, Theme.TEXT, false);
        String foot = "Die Spiele wechseln nach jeder Runde.";
        g.text(this.font, foot, ax + (aw - this.font.width(foot)) / 2, ay + ah + 10, Theme.MUTED, false);
    }

    private void drawJump(GuiGraphicsExtractor g, long now, int accent) {
        int ground = ay + ah - 22;
        g.fill(ax, ground, ax + aw, ay + ah, 0xFF222736);
        g.fill(ax, ground, ax + aw, ground + 2, accent);
        for (double[] o : obstacles) {
            int ox = ax + (int) o[0], ow = (int) o[1], oh = (int) o[2];
            g.fill(ox, ground - oh, ox + ow, ground, Theme.RED);
            g.fill(ox, ground - oh, ox + ow, ground - oh + 2, 0xFFFF8A8F);
        }
        int px = ax + 30, pyy = ground - 14 - (int) py;
        g.fill(px, pyy, px + 11, pyy + 14, accent);
        g.fill(px + 6, pyy + 3, px + 9, pyy + 6, 0xFF14161C); // Auge
        int legs = state == State.RUNNING && py == 0 ? (int) (now / 90 % 2) : 0;
        g.fill(px + 1 + legs, pyy + 14, px + 4 + legs, pyy + 16, Theme.mix(accent, 0xFF000000, 0.35f));
        g.fill(px + 7 - legs, pyy + 14, px + 10 - legs, pyy + 16, Theme.mix(accent, 0xFF000000, 0.35f));
    }

    private void drawCoins(GuiGraphicsExtractor g, long now) {
        for (double[] d : drops) {
            int x = ax + (int) d[0], y = ay + (int) d[1];
            if (d[2] == 1) {
                g.fill(x, y + 2, x + 8, y + 8, 0xFF2A2D38);
                g.fill(x + 1, y + 1, x + 7, y + 9, 0xFF2A2D38);
                g.fill(x + 3, y - 1, x + 5, y + 1, Theme.RED);
            } else {
                boolean flip = (now / 150 + (int) d[0]) % 2 == 0;
                g.fill(x + (flip ? 0 : 1), y, x + (flip ? 8 : 7), y + 8, 0xFFFFC400);
                g.fill(x + 3, y + 2, x + 5, y + 6, 0xFFFFE08A);
            }
        }
        int padW = 44;
        double padX = Math.max(0, Math.min(aw - padW, mouseXs - ax - padW / 2.0));
        int px = ax + (int) padX;
        g.fill(px, ay + ah - 12, px + padW, ay + ah - 6, Theme.accent());
        g.fill(px + 2, ay + ah - 6, px + padW - 2, ay + ah - 4, Theme.mix(Theme.accent(), 0xFF000000, 0.4f));
    }

    private void drawTargets(GuiGraphicsExtractor g, long now, int accent) {
        for (double[] t : targets) {
            double left = 1.0 - (now - t[2]) / t[3];
            int size = (int) (10 + 16 * Math.max(0, left));
            int cx = ax + (int) t[0] + 13, cy = ay + (int) t[1] + 13;
            int col = left > 0.35 ? accent : Theme.RED;
            Theme.round(g, cx - size / 2 - 2, cy - size / 2 - 2, cx + size / 2 + 2, cy + size / 2 + 2, Theme.alpha(col, 0.35f));
            Theme.round(g, cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2, col);
            g.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xFF14161C);
        }
    }

    // ------------------------------------------------------------ Eingabe

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 || event.button() == 1) {
            double x = event.x(), y = event.y();
            if (x >= backX && x < backX + backW && y >= backY && y < backY + backH) { this.onClose(); return true; }
            if (state != State.RUNNING) {
                if (x >= startX && x < startX + startW && y >= startY && y < startY + startH) {
                    if (state == State.OVER) pickGame();
                    reset();
                    return true;
                }
                return true;
            }
            if (game == 0 && py <= 0.01) { vy = 270; return true; }
            if (game == 2) {
                for (int i = targets.size() - 1; i >= 0; i--) {
                    double[] t = targets.get(i);
                    double cx = ax + t[0] + 13, cy = ay + t[1] + 13;
                    if (Math.abs(x - cx) <= 14 && Math.abs(y - cy) <= 14) { targets.remove(i); score += 1; return true; }
                }
                lives--; // Fehlklick
                if (lives <= 0) gameOver();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.gui.setScreen(new EconomyScreen());
    }
}
