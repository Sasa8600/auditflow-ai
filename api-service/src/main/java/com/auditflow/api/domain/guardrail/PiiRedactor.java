package com.auditflow.api.domain.guardrail;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Masks personal data (GDPR) in free text with regular expressions: e-mail, IBAN, payment card
 * (Luhn-checked), personal codice fiscale and phone numbers. A company partita IVA (11 digits) is
 * deliberately kept: it is public business data and the agents need it (ADR 0011).
 *
 * <p>Pure function, no I/O; thread-safe.
 */
public final class PiiRedactor {

    private static final Map<PiiType, Pattern> PATTERNS = new LinkedHashMap<>();

    static {
        // Order matters: IBAN and card digits must be consumed before the phone pattern sees them.
        PATTERNS.put(PiiType.EMAIL, Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"));
        PATTERNS.put(
                PiiType.IBAN, Pattern.compile("\\b[A-Z]{2}\\d{2}(?:[ ]?[A-Z0-9]{4}){2,7}(?:[ ]?[A-Z0-9]{1,4})?\\b"));
        PATTERNS.put(PiiType.PAYMENT_CARD, Pattern.compile("\\b(?:\\d[ -]?){12,18}\\d\\b"));
        PATTERNS.put(
                PiiType.CODICE_FISCALE,
                Pattern.compile(
                        "\\b[A-Z]{6}[0-9LMNPQRSTUV]{2}[A-EHLMPR-T][0-9LMNPQRSTUV]{2}[A-Z][0-9LMNPQRSTUV]{3}[A-Z]\\b",
                        Pattern.CASE_INSENSITIVE));
        PATTERNS.put(
                PiiType.PHONE,
                Pattern.compile(
                        "(?:\\+39[ .-]?\\d{2,4}[ .-]?\\d{3,4}[ .-]?\\d{3,4}\\b)|(?:\\b3\\d{2}[ .-]?\\d{3}[ .-]?\\d{3,4}\\b)"));
    }

    /** Returns the text with every match replaced by its {@link PiiType#placeholder()}. */
    public Redaction redact(String text) {
        if (text == null || text.isEmpty()) {
            return new Redaction(text == null ? "" : text, Map.of());
        }
        Map<PiiType, Integer> counts = new EnumMap<>(PiiType.class);
        String result = text;
        for (Map.Entry<PiiType, Pattern> entry : PATTERNS.entrySet()) {
            PiiType type = entry.getKey();
            Matcher matcher = entry.getValue().matcher(result);
            StringBuilder out = new StringBuilder(result.length());
            int replaced = 0;
            while (matcher.find()) {
                if (type == PiiType.PAYMENT_CARD && !luhn(matcher.group())) {
                    continue;
                }
                matcher.appendReplacement(out, Matcher.quoteReplacement(type.placeholder()));
                replaced++;
            }
            matcher.appendTail(out);
            if (replaced > 0) {
                counts.put(type, replaced);
                result = out.toString();
            }
        }
        return new Redaction(result, counts);
    }

    private static boolean luhn(String candidate) {
        String digits = candidate.replaceAll("[ -]", "");
        int sum = 0;
        boolean twice = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int digit = digits.charAt(i) - '0';
            if (twice) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            twice = !twice;
        }
        return sum % 10 == 0;
    }
}
