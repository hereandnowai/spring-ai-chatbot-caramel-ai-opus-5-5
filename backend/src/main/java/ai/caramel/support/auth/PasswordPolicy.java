package ai.caramel.support.auth;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * The sign-up password rule (FR-003, research A-4, Constitution VI). The password is normalized
 * with Unicode NFKC, then its length is counted in code points (12 to 128), then it is checked
 * against the bundled common-password list, ignoring letter case. There are no composition rules.
 */
@Component
public class PasswordPolicy {

    static final int MIN_LENGTH = 12;
    static final int MAX_LENGTH = 128;

    static final String TOO_SHORT = "Use at least 12 characters.";
    static final String TOO_LONG = "Use 128 characters or fewer.";
    static final String TOO_COMMON = "This password is too common. Choose a different one.";

    private static final String LIST = "auth/common-passwords.txt";

    private final Set<String> common;

    public PasswordPolicy() {
        this.common = load();
    }

    /** Checks a raw password. The result holds either the normalized password or one field message. */
    public Result check(String raw) {
        String normalized = Normalizer.normalize(raw == null ? "" : raw, Normalizer.Form.NFKC);
        int length = normalized.codePointCount(0, normalized.length());
        if (length < MIN_LENGTH) {
            return Result.rejected(TOO_SHORT);
        }
        if (length > MAX_LENGTH) {
            return Result.rejected(TOO_LONG);
        }
        if (common.contains(normalized.toLowerCase(Locale.ROOT))) {
            return Result.rejected(TOO_COMMON);
        }
        return new Result(normalized, null);
    }

    private static Set<String> load() {
        Set<String> entries = new HashSet<>();
        try (InputStream in = new ClassPathResource(LIST).getInputStream();
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String entry = line.strip();
                if (!entry.isEmpty() && !entry.startsWith("#")) {
                    entries.add(entry.toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("common-password list is missing from the classpath", e);
        }
        return Set.copyOf(entries);
    }

    /**
     * Either {@code normalized} (accepted, the value to hash) or {@code fieldMessage} (rejected)
     * is set. {@link #toString()} never prints the password.
     */
    public record Result(String normalized, String fieldMessage) {

        static Result rejected(String fieldMessage) {
            return new Result(null, fieldMessage);
        }

        public boolean accepted() {
            return fieldMessage == null;
        }

        @Override
        public String toString() {
            return accepted() ? "Result[accepted]" : "Result[rejected: " + fieldMessage + "]";
        }
    }
}
