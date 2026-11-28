package ai.caramel.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import ai.caramel.support.auth.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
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
}
