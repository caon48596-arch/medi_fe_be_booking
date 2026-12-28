package com.emedical.booking.util;

public final class ClinicTextUtils {

    private ClinicTextUtils() {
    }

    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String normalizePhoneDigits(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        String digits = rawPhone.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? null : digits;
    }

    public static boolean containsWholePhrase(String text, String phrase) {
        if (text == null || text.isEmpty() || phrase == null || phrase.isEmpty()) {
            return false;
        }
        int idx = 0;
        while ((idx = text.indexOf(phrase, idx)) >= 0) {
            boolean startOk = idx == 0 || !Character.isLetterOrDigit(text.charAt(idx - 1));
            int endIdx = idx + phrase.length();
            boolean endOk = endIdx == text.length() || !Character.isLetterOrDigit(text.charAt(endIdx));
            if (startOk && endOk) {
                return true;
            }
            idx += 1;
        }
        return false;
    }
}
