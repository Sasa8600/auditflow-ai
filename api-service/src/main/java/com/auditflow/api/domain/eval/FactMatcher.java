package com.auditflow.api.domain.eval;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks whether an answer states an expected fact. Numbers are compared by value whatever the
 * format ({@code 1028}, {@code 1028.00}, {@code 1.028,00}, {@code 1,028.00}); text is compared
 * case-insensitively with collapsed whitespace.
 */
public final class FactMatcher {

    private static final Pattern NUMBER_FACT = Pattern.compile("-?\\d+(?:[.,]\\d+)?");
    private static final Pattern NUMBER_IN_TEXT = Pattern.compile("-?\\d[\\d.,]*");

    private FactMatcher() {}

    public static boolean contains(String answer, String fact) {
        if (answer == null || fact == null || fact.isBlank()) {
            return false;
        }
        String f = fact.strip();
        if (NUMBER_FACT.matcher(f).matches()) {
            BigDecimal expected = parse(f);
            Matcher m = NUMBER_IN_TEXT.matcher(answer);
            while (m.find()) {
                BigDecimal actual = parse(trimPunctuation(m.group()));
                if (actual != null && expected != null && actual.compareTo(expected) == 0) {
                    return true;
                }
            }
            return false;
        }
        return normalize(answer).contains(normalize(f));
    }

    /** Parses EN ({@code 1,028.50}) and IT ({@code 1.028,50}) number formats; {@code null} if not a number. */
    static BigDecimal parse(String raw) {
        String s = raw;
        int dot = s.lastIndexOf('.');
        int comma = s.lastIndexOf(',');
        if (dot >= 0 && comma >= 0) {
            // The last separator is the decimal one.
            s = dot > comma ? s.replace(",", "") : s.replace(".", "").replace(',', '.');
        } else if (comma >= 0) {
            // "176,00" decimal; "1,028" thousands (exactly 3 digits after the only comma).
            s = s.length() - comma - 1 == 3 && s.indexOf(',') == comma ? s.replace(",", "") : s.replace(',', '.');
        } else if (dot >= 0 && s.indexOf('.') != dot) {
            s = s.replace(".", ""); // "1.028.000"
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String trimPunctuation(String s) {
        String r = s;
        while (!r.isEmpty() && !Character.isDigit(r.charAt(r.length() - 1))) {
            r = r.substring(0, r.length() - 1);
        }
        return r;
    }

    private static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }
}
