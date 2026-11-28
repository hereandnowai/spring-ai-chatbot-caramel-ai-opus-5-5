package ai.caramel.support.auth;

import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * The password and sign-in beans (research A-3, A-6, A-15). They live apart from
 * {@code SecurityConfig}, so a {@code @WebMvcTest} can import the filter chain without a database.
 * Defining our own {@code UserDetailsService} and {@code AuthenticationManager} makes Boot back
 * off, so it creates no generated user and logs no generated password.
 */
@Configuration(proxyBeanMethods = false)
public class AuthBeansConfig {

    private static final String ARGON2_ID = "argon2@SpringSecurity_v5_8";

    /**
     * Argon2id is the only accepted algorithm. The factory default would be bcrypt, which ignores
     * everything after 72 bytes, so it is not used. A stored value with any other id (for example
     * {@code {noop}}) never matches, instead of failing the request.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        DelegatingPasswordEncoder encoder = new DelegatingPasswordEncoder(
                ARGON2_ID, Map.of(ARGON2_ID, Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()));
        encoder.setDefaultPasswordEncoderForMatches(new NeverMatchesPasswordEncoder());
        return encoder;
    }

    /**
     * Looks an account up by email. The authenticated name is the user ID, never the email, so the
     * rest of the app keys everything by ID.
     */
    @Bean
    public UserDetailsService userDetailsService(UserRepository users) {
        return email -> users.findByEmail(email.trim())
                .map(record -> User.withUsername(record.id().toString())
                        .password(record.passwordHash())
                        .authorities(List.of())
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException("unknown account"));
    }

    @Bean
    public AuthenticationManager authenticationManager(UserDetailsService userDetailsService,
                                                       PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    /** Used for stored hashes with an unknown or missing id: they never match. */
    private static final class NeverMatchesPasswordEncoder implements PasswordEncoder {

        @Override
        public String encode(CharSequence rawPassword) {
            throw new UnsupportedOperationException("encoding goes through the Argon2 encoder");
        }

        @Override
        public boolean matches(CharSequence rawPassword, String encodedPassword) {
            return false;
        }
    }
}
