package com.bsbeconomy;

import java.text.NumberFormat;
import java.util.Locale;

public final class Money {
    private Money() {}

    /** z. B. 1500 -> "1.500 ¤" */
    public static String format(long amount) {
        return NumberFormat.getIntegerInstance(Locale.GERMANY).format(amount) + " \u00A4";
    }
}
