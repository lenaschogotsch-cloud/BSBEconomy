package com.bsbeconomy;

/** Gemeinsame Definition des Gluecksrads (Server waehlt den Gewinn, Client zeichnet die Felder). */
public final class WheelDef {
    private WheelDef() {}

    public static final long JACKPOT = 1_000_000L;
    /** Reihenfolge der Felder im Rad (im Uhrzeigersinn). Der Jackpot ist ein schmales Feld. */
    public static final long[] PRIZES = {25, 100, 50, 250, 75, JACKPOT, 500, 10, 150, 750};
    /** Breite der Felder (relativ). Das Jackpot-Feld ist absichtlich schmal. */
    public static final float[] WEIGHTS = {1f, 1f, 1f, 1f, 1f, 0.35f, 1f, 1f, 1f, 1f};
    /** Gewichtung der normalen Gewinne (gleiche Reihenfolge wie PRIZES, Jackpot = 0). */
    public static final int[] CHANCE = {20, 14, 17, 7, 15, 0, 4, 24, 9, 2};
    /** Jackpot-Chance: 1 zu JACKPOT_ODDS pro Dreh. */
    public static final int JACKPOT_ODDS = 10_000;

    public static int indexOf(long prize) {
        for (int i = 0; i < PRIZES.length; i++) if (PRIZES[i] == prize) return i;
        return 0;
    }
}
