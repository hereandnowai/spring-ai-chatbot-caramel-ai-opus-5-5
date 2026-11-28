package ai.caramel.support.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Account and session settings under {@code support.auth} (research A-7). The idle limit is the
 * container's {@code server.servlet.session.timeout}; the absolute limit since sign-in is here,
 * because the container does not track it.
 */
@ConfigurationProperties("support.auth")
public record AuthProperties(@DefaultValue Session session) {

    /** Session lifetime: the most time a session may live after sign-in, however active. */
    public record Session(@DefaultValue("7d") Duration absoluteTimeout) {}

    /** The defaults, for tests and slices that do not bind properties. */
    public static AuthProperties defaults() {
        return new AuthProperties(new Session(Duration.ofDays(7)));
    }
}
