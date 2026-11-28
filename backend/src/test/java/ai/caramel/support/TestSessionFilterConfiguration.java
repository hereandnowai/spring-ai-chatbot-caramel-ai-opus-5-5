package ai.caramel.support;

import ai.caramel.support.auth.AuthenticatedUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Test only, for real-port tests that need a signed-in session before a sign-in endpoint exists
 * (tasks.md T034). A request with the header {@code X-Test-User-Id} gets a real server session
 * holding that user, before the security chain runs. T090 replaces this with a real sign-up and
 * deletes this class.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestSessionFilterConfiguration {

    public static final String USER_HEADER = "X-Test-User-Id";

    @Bean
    FilterRegistrationBean<OncePerRequestFilter> testSessionFilter() {
        FilterRegistrationBean<OncePerRequestFilter> registration =
                new FilterRegistrationBean<>(new TestSessionFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    private static final class TestSessionFilter extends OncePerRequestFilter {

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                        FilterChain filterChain) throws ServletException, IOException {
            String id = request.getHeader(USER_HEADER);
            if (id != null) {
                AuthenticatedUser user = new AuthenticatedUser(UUID.fromString(id), "u-" + id + "@example.com");
                request.getSession(true).setAttribute(
                        HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                        new SecurityContextImpl(
                                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of())));
            }
            filterChain.doFilter(request, response);
        }
    }
}
