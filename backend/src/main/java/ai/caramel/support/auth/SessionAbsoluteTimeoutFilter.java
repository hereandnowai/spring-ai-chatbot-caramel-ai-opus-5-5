package ai.caramel.support.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Ends a session that is older than {@code support.auth.session.absolute-timeout} (default 7 days)
 * since sign-in, however active it is (FR-011, research A-7). The container only tracks idle time.
 *
 * <p>It runs before {@code SecurityContextHolderFilter}, so after it invalidates the session the
 * request continues as a visitor and a protected path gets the JSON {@code 401}. Async dispatches
 * are skipped ({@link OncePerRequestFilter} default), so a reply that is already streaming still
 * finishes (research A-14).
 *
 * <p>Not a {@code @Component}: a component filter would also run outside the security chain. It
 * never logs the session ID.
 */
public class SessionAbsoluteTimeoutFilter extends OncePerRequestFilter {

    private final AuthProperties properties;
    private final Clock clock;

    public SessionAbsoluteTimeoutFilter(AuthProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && isExpired(session)) {
            session.invalidate();
        }
        filterChain.doFilter(request, response);
    }

    private boolean isExpired(HttpSession session) {
        Object signedInAt;
        try {
            signedInAt = session.getAttribute(SessionSignIn.SIGNED_IN_AT);
        } catch (IllegalStateException alreadyInvalidated) {
            return false;
        }
        if (!(signedInAt instanceof Instant instant)) {
            return false;
        }
        Instant cutoff = clock.instant().minus(properties.session().absoluteTimeout());
        return instant.isBefore(cutoff);
    }
}
