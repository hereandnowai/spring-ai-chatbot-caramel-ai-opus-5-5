package ai.caramel.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import ai.caramel.support.auth.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.test.web.support.WebTestUtils;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** MockMvc helpers for signed-in requests and unique test data (tasks.md, "How to work"). */
public final class AuthTestSupport {

    private AuthTestSupport() {
    }

    /**
     * A request from a signed-in user with a valid CSRF token. The principal is the same
     * {@link AuthenticatedUser} a real sign-in stores, so {@code Principal.getName()} is the ID.
     */
    public static RequestPostProcessor signedInAs(String userId) {
        RequestPostProcessor auth = authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthenticatedUser(UUID.fromString(userId), "u-" + userId + "@example.com"),
                null,
                List.of()));
        RequestPostProcessor csrf = csrf();
        return request -> csrf.postProcessRequest(auth.postProcessRequest(request));
    }

    public static String newUserId() {
        return UUID.randomUUID().toString();
    }

    /** The whole test run shares one database, so every created user needs its own email. */
    public static String uniqueEmail() {
        return "u-" + UUID.randomUUID() + "@example.com";
    }

    /** A random client address, so per-address auth limits are never shared between tests. */
    public static RequestPostProcessor randomClientAddress() {
        return request -> {
            ThreadLocalRandom r = ThreadLocalRandom.current();
            request.setRemoteAddr("10." + r.nextInt(256) + "." + r.nextInt(256) + "." + r.nextInt(1, 255));
            return request;
        };
    }

    /**
     * Puts the application's own {@code CookieCsrfTokenRepository} back on the shared
     * {@code CsrfFilter} for this request. spring-security-test's {@code csrf()} replaces the
     * filter's repository with a session-backed test repository and never restores it, so in a
     * cached context a later visitor request would get no {@code XSRF-TOKEN} cookie only because an
     * earlier test used {@code csrf()}. Use this on requests that assert the real cookie.
     */
    public static RequestPostProcessor productionCsrfRepository(CookieCsrfTokenRepository repository) {
        return request -> {
            WebTestUtils.setCsrfTokenRepository(request, repository);
            return request;
        };
    }
}
