package in.udyamnavigator.core.util;

import java.util.regex.Pattern;

/**
 * Masks sensitive identifiers so logs and audit snapshots reveal at most the last 4 characters.
 */
public final class IdentifierMasker {
    private static final int KEEP_LAST = 4;
    private static final Pattern PAN_PATTERN = Pattern.compile("\\b([A-Za-z]{5}\\d{4}[A-Za-z])\\b");
    private static final Pattern LONG_DIGITS = Pattern.compile("\\b\\d{9,16}\\b");

    private IdentifierMasker() {}

    public static String mask(String raw) {
        if (raw == null) {
            return null;
        }
        String cleaned = raw.replaceAll("\\s+", "");
        if (cleaned.isEmpty()) {
            return "";
        }
        if (cleaned.length() <= KEEP_LAST) {
            return "*".repeat(cleaned.length());
        }
        return "*".repeat(cleaned.length() - KEEP_LAST)
                + cleaned.substring(cleaned.length() - KEEP_LAST);
    }

    public static String scrub(String text) {
        if (text == null) {
            return null;
        }
        String step1 = PAN_PATTERN.matcher(text).replaceAll(m -> mask(m.group(1)));
        return LONG_DIGITS.matcher(step1).replaceAll(m -> mask(m.group(0)));
    }
}
