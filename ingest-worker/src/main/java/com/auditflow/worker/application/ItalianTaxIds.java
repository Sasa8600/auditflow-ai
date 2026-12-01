package com.auditflow.worker.application;

import java.util.Locale;
import java.util.regex.Pattern;

/** Check-digit validation for Italian tax identifiers. Pure functions, no I/O. */
public final class ItalianTaxIds {

    private static final Pattern ELEVEN_DIGITS = Pattern.compile("\\d{11}");
    private static final Pattern PERSONAL_CF =
            Pattern.compile("[A-Z]{6}[0-9LMNPQRSTUV]{2}[A-Z][0-9LMNPQRSTUV]{2}[A-Z][0-9LMNPQRSTUV]{3}[A-Z]");

    /** Values of characters in odd positions (1st, 3rd, ...) for the codice fiscale check char. */
    private static final int[] ODD = {
        1, 0, 5, 7, 9, 13, 15, 17, 19, 21, 2, 4, 18, 20, 11, 3, 6, 8, 12, 14, 16, 10, 22, 25, 24, 23
    };

    private ItalianTaxIds() {}

    /** Partita IVA: 11 digits with a Luhn-style check digit. */
    public static boolean isValidPartitaIva(String value) {
        if (value == null || !ELEVEN_DIGITS.matcher(value).matches()) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 10; i++) {
            int digit = value.charAt(i) - '0';
            if (i % 2 == 1) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
        }
        return (10 - sum % 10) % 10 == value.charAt(10) - '0';
    }

    /**
     * Codice fiscale: 16 characters for people (with check letter), or 11 digits for companies (same
     * rule as the partita IVA).
     */
    public static boolean isValidCodiceFiscale(String value) {
        if (value == null) {
            return false;
        }
        String cf = value.trim().toUpperCase(Locale.ROOT);
        if (cf.length() == 11) {
            return isValidPartitaIva(cf);
        }
        if (!PERSONAL_CF.matcher(cf).matches()) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 15; i++) {
            int index = index(cf.charAt(i));
            sum += i % 2 == 0 ? ODD[index] : index;
        }
        return (char) ('A' + sum % 26) == cf.charAt(15);
    }

    private static int index(char c) {
        return Character.isDigit(c) ? c - '0' : c - 'A';
    }
}
