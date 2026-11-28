package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** data-model.md, sign-up email rule: not blank, at most 254 characters, well formed after trimming. */
class EmailAddressTest {

    @Test
    void trimsAndLowercases() {
        assertThat(EmailAddress.normalize("  Ana@Example.COM ")).isEqualTo("ana@example.com");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "not-an-email", "a@b", "ana maria@example.com"})
    void rejectsBadlyFormedInput(String raw) {
        assertThatThrownBy(() -> EmailAddress.normalize(raw))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsA255CharacterAddress() {
        String address = withLength(255);
        assertThat(address).hasSize(255);
        assertThatThrownBy(() -> EmailAddress.normalize(address))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptsA254CharacterAddress() {
        String address = withLength(254);
        assertThat(address).hasSize(254);
        assertThat(EmailAddress.normalize(address)).isEqualTo(address);
    }

    /** A well-formed address of exactly {@code length} characters. */
    private static String withLength(int length) {
        String domain = "@example.com";
        return "a".repeat(length - domain.length()) + domain;
    }
}
