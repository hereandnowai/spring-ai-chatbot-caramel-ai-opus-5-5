package ai.caramel.support.auth;

import java.text.Normalizer;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Account rules (FR-001 to FR-008). Sign-up checks the email and password, refuses a registered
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

    /**
     * Checks a returning user's email and password through the {@link AuthenticationManager}. A
     * wrong password and an unknown email give the same {@code INVALID_CREDENTIALS} (FR-008). The
     * password is not length-checked here.
     *
     * @throws AuthException {@code INVALID_REQUEST} (a missing or blank field),
     *     {@code INVALID_CREDENTIALS}, {@code SERVICE_UNAVAILABLE} when the database is down, or
     *     {@code INTERNAL_ERROR}
     */
    public AuthenticatedUser login(String rawEmail, String rawPassword) {
        if (rawEmail == null || rawEmail.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            throw AuthException.of(AuthErrorCode.INVALID_REQUEST);
        }
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        String password = Normalizer.normalize(rawPassword, Normalizer.Form.NFKC);

        Authentication result;
        try {
            result = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(email, password));
        } catch (BadCredentialsException | UsernameNotFoundException e) {
            log.info("sign-in failed");
            throw AuthException.of(AuthErrorCode.INVALID_CREDENTIALS);
        } catch (InternalAuthenticationServiceException e) {
            if (e.getCause() instanceof DataAccessResourceFailureException) {
                log.warn("sign-in failed: account database unavailable");
                throw AuthException.of(AuthErrorCode.SERVICE_UNAVAILABLE);
            }
            log.error("sign-in failed: {}", e.getClass().getName());
            throw AuthException.of(AuthErrorCode.INTERNAL_ERROR);
        } catch (AuthenticationException e) {
            // Any other refusal (for example an account-status check) keeps the one generic answer.
            log.info("sign-in failed");
            throw AuthException.of(AuthErrorCode.INVALID_CREDENTIALS);
        }

        AuthenticatedUser user = new AuthenticatedUser(UUID.fromString(result.getName()), email);
        log.info("sign-in user={}", user.id());
        return user;
    }
}
