package ai.caramel.support.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Component;

/**
 * Puts a user into the server-side session after sign-up or sign-in (research A-6). Our own
 * controller does the sign-in, so Spring Security does none of these steps by itself:
 *
 * <ol>
 *   <li>change the session ID, to prevent session fixation;</li>
 *   <li>rotate the CSRF token and write the new {@code XSRF-TOKEN} cookie in this response;</li>
 *   <li>save the security context in the session explicitly;</li>
 *   <li>record {@code signedInAt} for the absolute session limit (research A-7).</li>
 * </ol>
 *
 * <p>Nothing here logs the session ID or the token.
 */
@Component
public class SessionSignIn {

    /** Session attribute holding the sign-in {@link java.time.Instant}. */
    public static final String SIGNED_IN_AT = "signedInAt";

    private final CookieCsrfTokenRepository csrfTokenRepository;
    private final Clock clock;
    private final HttpSessionSecurityContextRepository contextRepository =
            new HttpSessionSecurityContextRepository();

    public SessionSignIn(CookieCsrfTokenRepository csrfTokenRepository, Clock clock) {
        this.csrfTokenRepository = csrfTokenRepository;
        this.clock = clock;
    }

    public void signIn(AuthenticatedUser user, HttpServletRequest request, HttpServletResponse response) {
        // (1) A new session ID, even when the visitor already had a session.
        request.getSession(true);
        request.changeSessionId();

        // (2) Rotate the CSRF token. The strategy clears the old cookie and installs a deferred new
        // token; reading it once writes the new cookie now. If the request carried no XSRF-TOKEN
        // cookie in this repository, the strategy has nothing to rotate, so a token is issued here.
        Authentication authentication =
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
        boolean hadToken = csrfTokenRepository.loadToken(request) != null;
        new CsrfAuthenticationStrategy(csrfTokenRepository).onAuthentication(authentication, request, response);
        if (hadToken && request.getAttribute(CsrfToken.class.getName()) instanceof CsrfToken token) {
            token.getToken();
        } else {
            csrfTokenRepository.loadDeferredToken(request, response).get();
        }

        // (3) Save the context. Since Spring Security 6 a custom sign-in must do this itself.
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);

        // (4) Start the absolute-lifetime clock.
        request.getSession().setAttribute(SIGNED_IN_AT, clock.instant());
    }
}
