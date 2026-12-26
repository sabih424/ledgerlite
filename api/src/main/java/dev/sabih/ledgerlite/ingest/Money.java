package dev.sabih.ledgerlite.ingest;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Parses bank-export amounts into integer cents. Money is never handled as a double. */
public final class Money {
    private static final int MAX_LENGTH = 15;

    private Money() {}

    /**
     * Accepts "12.34", "-12.34", "1,234.56", "$12.34", "-$12.34" and accounting negatives "(12.34)".
     * Rejects more than two decimal places instead of silently rounding.
     */
    public static long parseCents(String raw) {
        if (raw == null) throw new IllegalArgumentException("amount is missing");
        String s = raw.trim();
        if (s.isEmpty()) throw new IllegalArgumentException("amount is missing");
        boolean negative = false;
        if (s.startsWith("(") && s.endsWith(")")) {
            negative = true;
            s = s.substring(1, s.length() - 1).trim();
        }
        if (s.startsWith("-")) {
            negative = !negative;
            s = s.substring(1).trim();
        } else if (s.startsWith("+")) {
            s = s.substring(1).trim();
        }
        if (s.startsWith("$")) s = s.substring(1).trim();
        s = s.replace(",", "");
        // 12 digits is a trillion dollars: a limit keeps monthly sums inside a long and parsing cheap.
        if (s.length() > MAX_LENGTH || !s.matches("\\d{1,12}(\\.\\d{1,2})?")) {
            String shown = raw.trim();
            if (shown.length() > 40) shown = shown.substring(0, 40) + "...";
            throw new IllegalArgumentException("not a valid amount: \"" + shown + "\"");
        }
        long cents = new BigDecimal(s).movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact();
        return negative ? -cents : cents;
    }

    public static String format(long cents) {
        String sign = cents < 0 ? "-" : "";
        long abs = Math.abs(cents);
        return String.format("%s$%d.%02d", sign, abs / 100, abs % 100);
    }
}
