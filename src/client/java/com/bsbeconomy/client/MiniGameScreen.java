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
 * Glattes, abgerundetes Design ohne Pixel-Stil.
 */
public class MiniGameScreen extends Screen {
    private static final String[] GAME_KEYS = {"mini.game.jump", "mini.game.coins", "mini.game.targets"};
    private static final String[] HELP_KEYS = {"mini.help.jump", "mini.help.coins", "mini.help.targets"};

    private enum State { READY, RUNNING, OVER }

    private static int lastGame = -1;
    private static int best = 0;

    private final Random random = new Random();
    private State state = State.READY;
    private int game;
    private long lastNano = System.nanoTime();
    private double score;
    private int lives;
    private int mouseXs;
    private int ax, ay, aw = 320, ah = 156;
    private int startX, startY, startW = 132, startH = 22, backX, backY, backW = 72, backH = 20;

    private double py, vy, speed, nextObstacle;
    private final List<double[]> obstacles = new ArrayList<>();
    private final List<double[]> drops = new ArrayList<>();
    private double spawnTimer;
    private final List<double[]> targets = new ArrayList<>();
    private double targetTimer;

    public MiniGameScreen() {
        super(Component.translatable("bsbeconomy.mini.screen_title"));
        pickGame();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("bsbeconomy." + key, args).getString();
    }

    private void pickGame() {
        int g;
        do { g = random.nextInt(GAME_KEYS.length); } while (g == lastGame);
        game = g;
        lastGame = g;
    }

    private void reset() {
        score = 0; lives = 3; speed = 130; py = 0; vy = 0; nextObstacle = 120;
        obstacles.clear(); drops.clear(); targets.clear();
        spawnTimer = 0; targetTimer = 0.4;
        state = State.RUNNING;
    }

    private void gameOver() {
        state = State.OVER;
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
            double w = 10 + random.nextInt(10), h = 12 + random.nextInt(16);
            obstacles.add(new double[]{aw + 10, w, h});
            nextObstacle = 120 + random.nextInt(130) + speed * 0.25;
        }
        for (double[] o : obstacles) o[0] -= speed * dt;
        obstacles.removeIf(o -> o[0] + o[1] < -4);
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
            drops.add(new double[]{12 + random.nextInt(aw - 24), -8, bomb ? 1 : 0, 70 + random.nextInt(40) + score * 2});
            spawnTimer = rate;
        }
        int padW = 46;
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
            targets.add(new double[]{10 + random.nextInt(aw - 44), 10 + random.nextInt(ah - 44), now, life});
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
        mouseXs = mouseX;
        update(dt);

        long now = System.currentTimeMillis();
        int accent = Theme.accent();
        g.fill(0, 0, this.width, this.height, Theme.alpha(Theme.bg(), 0.94f));
        ax = (this.width - aw) / 2;
        ay = (this.height - ah) / 2 + 6;

        // Kopf
        String title = tr(GAME_KEYS[game]);
        g.text(this.font, title, ax, ay - 26, accent, true);
        String stat = tr("mini.score", (int) score) + "   " + tr("mini.best", best)
                + (state == State.RUNNING && game != 0 ? "   " + tr("mini.lives", Math.max(0, lives)) : "");
        g.text(this.font, stat, ax + aw - this.font.width(stat), ay - 26, Theme.TEXT, true);
        Theme.pill(g, ax, ay - 14, ax + 34, ay - 11, accent);

        // Arena (rund & glatt)
        Theme.card(g, ax, ay, ax + aw, ay + ah, 12, Theme.card(), Theme.alpha(accent, 0.55f));
        g.enableScissor(ax + 1, ay + 1, ax + aw - 1, ay + ah - 1);
        for (int i = 0; i < 20; i++) {
            int sx = (int) (((i * 97 + (state == State.RUNNING && game == 0 ? now / 18 * (1 + i % 3) : now / 60)) % aw + aw) % aw);
            int sy = 8 + (i * 37) % (ah - 34);
            Theme.circle(g, ax + aw - 1 - sx, ay + sy, 1.2f, Theme.alpha(Theme.TEXT, 0.22f + 0.12f * (i % 3)));
        }

        switch (game) {
            case 0 -> drawJump(g, now, accent);
            case 1 -> drawCoins(g, now);
            default -> drawTargets(g, now, accent);
        }
        g.disableScissor();

        // Start- / Ende-Ansicht
        startX = ax + (aw - startW) / 2; startY = ay + ah - 40;
        if (state != State.RUNNING) {
            Theme.round(g, ax, ay, ax + aw, ay + ah, 12, Theme.alpha(Theme.bg(), 0.72f));
            String head = state == State.READY ? title : tr("mini.game_over", (int) score);
            g.text(this.font, head, ax + (aw - this.font.width(head)) / 2, ay + 26, Theme.TEXT, true);
            String help = tr(state == State.READY ? HELP_KEYS[game] : "mini.reward_hint");
            String shown = help;
            while (this.font.width(shown) > aw - 20 && shown.length() > 4) shown = shown.substring(0, shown.length() - 4) + "..";
            g.text(this.font, shown, ax + (aw - this.font.width(shown)) / 2, ay + 44, Theme.MUTED, false);
            boolean hover = mouseX >= startX && mouseX < startX + startW && mouseY >= startY && mouseY < startY + startH;
            int pad = (int) Math.round(1.5 + Math.sin(now / 240.0));
            Theme.pill(g, startX - pad, startY - pad, startX + startW + pad, startY + startH + pad, Theme.alpha(accent, 0.3f));
            Theme.pill(g, startX, startY, startX + startW, startY + startH, hover ? Theme.accentHover() : accent);
            String lbl = tr(state == State.READY ? "mini.start" : "mini.next_game");
            g.text(this.font, lbl, startX + (startW - this.font.width(lbl)) / 2, startY + 7, 0xFF14161C, false);
        }

        backX = 10; backY = 10;
        boolean bh = mouseX >= backX && mouseX < backX + backW && mouseY >= backY && mouseY < backY + backH;
        Theme.pill(g, backX, backY, backX + backW, backY + backH, bh ? Theme.hover() : Theme.card());
        String backTxt = tr("common.back");
        g.text(this.font, backTxt, backX + (backW - this.font.width(backTxt)) / 2, backY + 6, Theme.TEXT, false);
        String foot = tr("mini.footer");
        g.text(this.font, foot, ax + (aw - this.font.width(foot)) / 2, ay + ah + 10, Theme.MUTED, false);
    }

    private void drawJump(GuiGraphicsExtractor g, long now, int accent) {
        int ground = ay + ah - 22;
        Theme.round(g, ax, ground, ax + aw, ay + ah, 8, Theme.hover());
        Theme.pill(g, ax + 2, ground, ax + aw - 2, ground + 2, accent);
        for (double[] o : obstacles) {
            int ox = ax + (int) o[0], ow = (int) o[1], oh = (int) o[2];
            Theme.round(g, ox, ground - oh, ox + ow, ground, 4, Theme.HEALTH);
        }
        int px = ax + 30, pyy = ground - 14 - (int) py;
        Theme.round(g, px, pyy, px + 12, pyy + 14, 5, accent);
        Theme.circle(g, px + 8, pyy + 5, 1.6f, 0xFF14161C);
        int legs = state == State.RUNNING && py == 0 ? (int) (now / 90 % 2) : 0;
        Theme.circle(g, px + 3 + legs, pyy + 14, 2.0f, Theme.mix(accent, 0xFF000000, 0.35f));
        Theme.circle(g, px + 9 - legs, pyy + 14, 2.0f, Theme.mix(accent, 0xFF000000, 0.35f));
    }

    private void drawCoins(GuiGraphicsExtractor g, long now) {
        for (double[] d : drops) {
            int cx = ax + (int) d[0] + 4, cy = ay + (int) d[1] + 4;
            if (d[2] == 1) {
                Theme.circle(g, cx, cy, 4.5f, 0xFF2A2D38);
                Theme.circle(g, cx, cy - 5, 1.5f, Theme.HEALTH);
            } else {
                Theme.circle(g, cx, cy, 4.5f, 0xFFFFC400);
                Theme.circle(g, cx, cy, 2.0f, 0xFFFFE08A);
            }
        }
        int padW = 46;
        double padX = Math.max(0, Math.min(aw - padW, mouseXs - ax - padW / 2.0));
        int px = ax + (int) padX;
        Theme.pill(g, px, ay + ah - 12, px + padW, ay + ah - 5, Theme.accent());
    }

    private void drawTargets(GuiGraphicsExtractor g, long now, int accent) {
        for (double[] t : targets) {
            double left = 1.0 - (now - t[2]) / t[3];
            float r = (float) (5.0 + 8.0 * Math.max(0, left));
            int cx = ax + (int) t[0] + 13, cy = ay + (int) t[1] + 13;
            int col = left > 0.35 ? accent : Theme.HEALTH;
            Theme.circle(g, cx, cy, r + 2.5f, Theme.alpha(col, 0.30f));
            Theme.circle(g, cx, cy, r, col);
            Theme.circle(g, cx, cy, 2.2f, 0xFF14161C);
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
                lives--;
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
