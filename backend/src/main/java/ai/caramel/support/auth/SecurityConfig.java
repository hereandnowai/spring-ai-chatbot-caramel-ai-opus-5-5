package ai.caramel.support.auth;

import jakarta.servlet.DispatcherType;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * The security filter chain (research A-5, A-6, A-13, A-14).
 *
 * <ul>
 *   <li>Sign-up, sign-in, and sign-out are public. Every other path needs an authenticated
 *       session.</li>
 *   <li>Sign-out invalidates the session, clears the context and the CSRF token, and answers
 *       {@code 204}, with or without a session, so it is idempotent.</li>
 *   <li>Async and error dispatches are permitted: the request was authorized at its first
 *       dispatch, so a reply that started while signed in can finish.</li>
 *   <li>CSRF uses the SPA pattern: a script-readable {@code XSRF-TOKEN} cookie, echoed in an
 *       {@code X-XSRF-TOKEN} header on every {@code POST} and {@code DELETE}.</li>
 *   <li>A session older than the absolute limit since sign-in is invalidated before the
 *       context is loaded, so the request continues as a visitor (research A-7).</li>
 *   <li>Unauthenticated is a JSON {@code 401}, a CSRF failure a JSON {@code 403}. Nothing
 *       redirects, and no HTML login page or HTTP Basic prompt exists.</li>
 * </ul>
 *
 * <p>This class references no database bean, so a {@code @WebMvcTest} can import it. The password
 * and user beans live in {@link AuthBeansConfig}.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** Shared so sign-in can rotate the token through the same repository (research A-6). */
    @Bean
    public CookieCsrfTokenRepository csrfTokenRepository() {
        return CookieCsrfTokenRepository.withHttpOnlyFalse();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   CookieCsrfTokenRepository csrfTokenRepository,
                                                   ObjectMapper objectMapper,
                                                   AuthProperties authProperties,
                                                   Clock clock) throws Exception {
        JsonAuthenticationEntryPoint entryPoint = new JsonAuthenticationEntryPoint(objectMapper);
        JsonAccessDeniedHandler accessDeniedHandler = new JsonAccessDeniedHandler(objectMapper, entryPoint);

        http
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                // Ends a session 7 days after sign-in before the context is loaded from it (A-7).
                .addFilterBefore(new SessionAbsoluteTimeoutFilter(authProperties, clock),
                        SecurityContextHolderFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/auth/register", "/api/auth/login", "/api/auth/logout").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                // The CSRF logout handler is added by default and clears the XSRF-TOKEN cookie.
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                // A visitor's 401 must not create a session to remember the refused request.
                .requestCache(cache -> cache.disable());
        return http.build();
    }
}
