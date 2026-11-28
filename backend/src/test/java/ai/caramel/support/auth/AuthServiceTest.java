package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.text.Normalizer;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

/** FR-001 to FR-006: the sign-up rules, with the database and the encoder mocked. */
class AuthServiceTest {

    private static final String GOOD_PASSWORD = "correct-horse-battery-staple-42";

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
    private final AuthService service =
            new AuthService(users, encoder, new PasswordPolicy(), authenticationManager);

    @Test
    void badlyFormedEmailIsInvalidRequestOnEmail() {
        assertThatThrownBy(() -> service.register("not-an-email", GOOD_PASSWORD))
                .isInstanceOfSatisfying(AuthException.class, e -> {
                    assertThat(e.code()).isEqualTo(AuthErrorCode.INVALID_REQUEST);
                    assertThat(e.fieldErrors()).singleElement()
                            .satisfies(f -> assertThat(f.field()).isEqualTo("email"));
                });
        verify(users, never()).insert(any(), any(), any());
    }

    @Test
    void shortPasswordIsWeakPasswordOnPassword() {
        assertThatThrownBy(() -> service.register("ana@example.com", "abcdefghijk"))
                .isInstanceOfSatisfying(AuthException.class, e -> {
                    assertThat(e.code()).isEqualTo(AuthErrorCode.WEAK_PASSWORD);
                    assertThat(e.fieldErrors()).singleElement()
                            .satisfies(f -> assertThat(f.field()).isEqualTo("password"));
                });
        verify(users, never()).insert(any(), any(), any());
    }

    @Test
    void existingEmailIsEmailUnavailable() {
        when(users.findByEmail("ana@example.com")).thenReturn(
                Optional.of(new UserRecord(UUID.randomUUID(), "ana@example.com", "{x}y")));
        assertThatThrownBy(() -> service.register("Ana@Example.com", GOOD_PASSWORD))
                .isInstanceOfSatisfying(AuthException.class,
                        e -> assertThat(e.code()).isEqualTo(AuthErrorCode.EMAIL_UNAVAILABLE));
        verify(users, never()).insert(any(), any(), any());
    }

    @Test
    void racingSignUpIsEmailUnavailable() {
        when(users.findByEmail(anyString())).thenReturn(Optional.empty());
        when(encoder.encode(any())).thenReturn("{argon2@SpringSecurity_v5_8}hash");
        doThrow(new DuplicateKeyException("users_email_lower_key"))
                .when(users).insert(any(), any(), any());
        assertThatThrownBy(() -> service.register("ana@example.com", GOOD_PASSWORD))
                .isInstanceOfSatisfying(AuthException.class,
                        e -> assertThat(e.code()).isEqualTo(AuthErrorCode.EMAIL_UNAVAILABLE));
    }

    @Test
    void databaseDownOnLookupIsServiceUnavailable() {
        when(users.findByEmail(anyString()))
                .thenThrow(new CannotGetJdbcConnectionException("down"));
        assertThatThrownBy(() -> service.register("ana@example.com", GOOD_PASSWORD))
                .isInstanceOfSatisfying(AuthException.class,
                        e -> assertThat(e.code()).isEqualTo(AuthErrorCode.SERVICE_UNAVAILABLE));
    }

    @Test
    void databaseDownOnInsertIsServiceUnavailable() {
        when(users.findByEmail(anyString())).thenReturn(Optional.empty());
        when(encoder.encode(any())).thenReturn("{argon2@SpringSecurity_v5_8}hash");
        doThrow(new CannotGetJdbcConnectionException("down"))
                .when(users).insert(any(), any(), any());
        assertThatThrownBy(() -> service.register("ana@example.com", GOOD_PASSWORD))
                .isInstanceOfSatisfying(AuthException.class,
                        e -> assertThat(e.code()).isEqualTo(AuthErrorCode.SERVICE_UNAVAILABLE));
    }

    @Test
    void successInsertsRandomIdLowercaseEmailAndHashOfTheNormalizedPassword() {
        String password = "ﬁne-tuned-model-①②";
        String normalized = Normalizer.normalize(password, Normalizer.Form.NFKC);
        when(users.findByEmail(anyString())).thenReturn(Optional.empty());
        when(encoder.encode(normalized)).thenReturn("{argon2@SpringSecurity_v5_8}hash");

        AuthenticatedUser user = service.register("  Ana@Example.COM ", password);

        ArgumentCaptor<UUID> id = ArgumentCaptor.forClass(UUID.class);
        verify(users).insert(id.capture(), eq("ana@example.com"), eq("{argon2@SpringSecurity_v5_8}hash"));
        verify(encoder).encode(normalized);
        assertThat(id.getValue().version()).isEqualTo(4);
        assertThat(user).isEqualTo(new AuthenticatedUser(id.getValue(), "ana@example.com"));
    }
}
