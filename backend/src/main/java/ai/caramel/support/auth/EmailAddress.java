package ai.caramel.support.auth;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The sign-up email rule (data-model.md, FR-002): not blank, at most 254 characters, and well
 * formed after trimming. The stored form is lowercase, so letter case never makes a second account.
 */
public final class EmailAddress {

    static final int MAX_LENGTH = 254;

    private static final Pattern WELL_FORMED = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private EmailAddress() {
    }

    /**
     * Returns the trimmed, lowercased address.
     *
     * @throws IllegalArgumentException with a fixed, user-safe message that never echoes the input
     */
    public static String normalize(String raw) {
        if (raw == null) {
            throw invalid();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_LENGTH || !WELL_FORMED.matcher(trimmed).matches()) {
            throw invalid();
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Enter a valid email address.");
    }
}
