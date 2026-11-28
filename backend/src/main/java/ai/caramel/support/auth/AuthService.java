package ai.caramel.support.auth;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Account rules (FR-001 to FR-006). Sign-up checks the email and password, refuses a registered
 * address with a neutral code, and stores only the encoder's hash of the NFKC-normalized password.
 * Nothing here logs a password (FR-024).
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuthenticationManager authenticationManager;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder,
                       PasswordPolicy passwordPolicy, AuthenticationManager authenticationManager) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.authenticationManager = authenticationManager;
    }

    /**
     * Creates an account.
     *
     * @throws AuthException {@code INVALID_REQUEST} (email), {@code WEAK_PASSWORD} (password),
     *     {@code EMAIL_UNAVAILABLE}, or {@code SERVICE_UNAVAILABLE} when the database is down
     */
    public AuthenticatedUser register(String rawEmail, String rawPassword) {
        String email;
        try {
            email = EmailAddress.normalize(rawEmail);
        } catch (IllegalArgumentException e) {
            throw AuthException.field(AuthErrorCode.INVALID_REQUEST, "email", e.getMessage());
        }
        PasswordPolicy.Result password = passwordPolicy.check(rawPassword);
        if (!password.accepted()) {
            throw AuthException.field(AuthErrorCode.WEAK_PASSWORD, "password", password.fieldMessage());
        }

        UUID id = UUID.randomUUID();
        try {
            if (users.findByEmail(email).isPresent()) {
                throw AuthException.of(AuthErrorCode.EMAIL_UNAVAILABLE);
            }
            users.insert(id, email, passwordEncoder.encode(password.normalized()));
        } catch (DuplicateKeyException e) {
            // Two sign-ups for the same address raced; the unique index kept one.
            throw AuthException.of(AuthErrorCode.EMAIL_UNAVAILABLE);
        } catch (DataAccessResourceFailureException e) {
            throw AuthException.of(AuthErrorCode.SERVICE_UNAVAILABLE);
        }
        log.info("sign-up user={}", id);
        return new AuthenticatedUser(id, email);
    }
}
