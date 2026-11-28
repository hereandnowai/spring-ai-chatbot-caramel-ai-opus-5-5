package ai.caramel.support.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.ObjectMapper;

/**
 * Answers a refused request (research A-13). No endpoint uses roles, so the only refusal is a CSRF
 * failure, which is {@code 403 CSRF_INVALID}.
 *
 * <p>One ordering rule: {@code CsrfFilter} runs before the session check, so a request with no
 * session and no CSRF token would otherwise get {@code 403}. Constitution VI requires {@code 401}
 * for every unauthenticated call. So on a protected path, a request without an authenticated user
 * is handed to the entry point and gets {@code 401 UNAUTHENTICATED}. A visitor on the public auth
 * paths still gets {@code 403 CSRF_INVALID}.
 *
 * <p>Not a {@code @Component}: {@code SecurityConfig} builds it, so it is used only by the chain.
 */
public class JsonAccessDeniedHandler implements AccessDeniedHandler {

    private static final Set<String> PUBLIC_AUTH_PATHS =
            Set.of("/api/auth/register", "/api/auth/login", "/api/auth/logout");

    private final ObjectMapper objectMapper;
    private final JsonAuthenticationEntryPoint entryPoint;
    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    public JsonAccessDeniedHandler(ObjectMapper objectMapper, JsonAuthenticationEntryPoint entryPoint) {
        this.objectMapper = objectMapper;
        this.entryPoint = entryPoint;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        if (!PUBLIC_AUTH_PATHS.contains(path(request)) && !isAuthenticated()) {
            entryPoint.commence(request, response,
                    new InsufficientAuthenticationException("no authenticated session"));
            return;
        }
        JsonAuthenticationEntryPoint.write(response, AuthErrorCode.CSRF_INVALID, objectMapper);
    }

    private boolean isAuthenticated() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && !trustResolver.isAnonymous(authentication);
    }

    private static String path(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
}
