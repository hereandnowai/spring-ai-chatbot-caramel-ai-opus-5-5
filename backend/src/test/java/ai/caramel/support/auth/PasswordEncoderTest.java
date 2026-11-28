package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Research A-3: Argon2id is the only accepted hash, a 128-character password round-trips in full
 * (no 72-byte cut-off), and one hash stays inside the sign-in latency budget (quickstart step 9).
 */
class PasswordEncoderTest {

    private final PasswordEncoder encoder = new AuthBeansConfig().passwordEncoder();

    @Test
    void encodesWithTheArgon2Id() {
        assertThat(encoder.encode("correct horse battery staple"))
                .startsWith("{argon2@SpringSecurity_v5_8}$argon2id$");
    }

    @Test
    void a128CharacterPasswordMatchesOnlyItself() {
        String password = "p".repeat(127) + "a";
        String almost = "p".repeat(127) + "b";

        String hash = encoder.encode(password);

        assertThat(encoder.matches(password, hash)).isTrue();
        assertThat(encoder.matches(almost, hash)).isFalse();
    }

    @Test
    void encodingsAreSalted() {
        String password = "correct horse battery staple";

        assertThat(encoder.encode(password)).isNotEqualTo(encoder.encode(password));
    }

    @Test
    void aStoredNoopValueNeverMatches() {
        assertThat(encoder.matches("secret", "{noop}secret")).isFalse();
    }

    @Test
    void oneEncodeTakes250MillisecondsOrLess() {
        // One warm-up call, so the measurement is the per-sign-in cost, not class loading.
        encoder.encode("warm-up password value");

        long start = System.nanoTime();
        encoder.encode("correct horse battery staple");
        long ms = (System.nanoTime() - start) / 1_000_000;

        System.out.println("argon2 encode ms=" + ms);
        assertThat(ms).isLessThanOrEqualTo(250);
    }
}
