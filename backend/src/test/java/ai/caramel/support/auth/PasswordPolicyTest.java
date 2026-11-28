package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import org.junit.jupiter.api.Test;

/** FR-003 and research A-4: NFKC, 12 to 128 code points, common-password list, no composition rules. */
class PasswordPolicyTest {

    private final PasswordPolicy policy = new PasswordPolicy();

    @Test
    void elevenCodePointsIsTooShort() {
        PasswordPolicy.Result result = policy.check("abcdefghijk");
        assertThat(result.accepted()).isFalse();
        assertThat(result.fieldMessage()).isEqualTo("Use at least 12 characters.");
    }

    @Test
    void exactlyTwelveIsAccepted() {
        assertThat(policy.check("zqxwvkjhgfdm").accepted()).isTrue();
    }

    @Test
    void exactly128IsAccepted() {
        assertThat(policy.check("q".repeat(64) + "z".repeat(64)).accepted()).isTrue();
    }

    @Test
    void over128IsTooLong() {
        PasswordPolicy.Result result = policy.check("q".repeat(65) + "z".repeat(64));
        assertThat(result.accepted()).isFalse();
        assertThat(result.fieldMessage()).isEqualTo("Use 128 characters or fewer.");
    }

    @Test
    void lengthCountsCodePointsNotUtf16Units() {
        String emoji = "😀😁😂😃😄😅"
                + "😆😇😈😉😊😋";
        assertThat(emoji.length()).isEqualTo(24);
        assertThat(emoji.codePointCount(0, emoji.length())).isEqualTo(12);
        assertThat(policy.check(emoji).accepted()).isTrue();
    }

    @Test
    void commonPasswordsAreRejectedIgnoringCase() {
        for (String common : new String[] {"password1234", "PASSWORD1234"}) {
            PasswordPolicy.Result result = policy.check(common);
            assertThat(result.accepted()).as(common).isFalse();
            assertThat(result.fieldMessage())
                    .isEqualTo("This password is too common. Choose a different one.");
        }
    }

    @Test
    void nfkcRunsBeforeTheChecks() {
        String fullWidth = "ｐａｓｓｗｏｒｄ１２３４";
        PasswordPolicy.Result result = policy.check(fullWidth);
        assertThat(result.accepted()).isFalse();
        assertThat(result.fieldMessage())
                .isEqualTo("This password is too common. Choose a different one.");
    }

    @Test
    void returnsTheNfkcNormalizedPasswordForHashing() {
        String input = "ﬁne-tuned-model-①②";
        PasswordPolicy.Result result = policy.check(input);
        assertThat(result.accepted()).isTrue();
        assertThat(result.normalized()).isEqualTo(Normalizer.normalize(input, Normalizer.Form.NFKC));
    }

    @Test
    void noCompositionRules() {
        assertThat(policy.check("zqxwvkjhgfdm").accepted()).isTrue();
    }
}
