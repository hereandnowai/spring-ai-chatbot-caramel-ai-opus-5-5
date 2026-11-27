package ai.caramel.support;

import ai.caramel.support.config.SupportProperties;
import java.time.Duration;

/** Builds {@link SupportProperties} for unit tests, with the reply deadlines chosen by the test. */
public final class TestSettings {

    private TestSettings() {}

    public static SupportProperties withReplyLimits(Duration firstToken, Duration deadline) {
        return build(firstToken, deadline,
                new SupportProperties.Thinking(true, SupportProperties.ThinkingMode.NATIVE));
    }

    public static SupportProperties withThinking(boolean enabled, SupportProperties.ThinkingMode mode) {
        return build(Duration.ofSeconds(30), Duration.ofSeconds(60),
                new SupportProperties.Thinking(enabled, mode));
    }

    public static SupportProperties defaults() {
        return withReplyLimits(Duration.ofSeconds(30), Duration.ofSeconds(60));
    }

    private static SupportProperties build(
            Duration firstToken, Duration deadline, SupportProperties.Thinking thinking) {
        return new SupportProperties(
                new SupportProperties.Provider(Duration.ofSeconds(55)),
                new SupportProperties.Reply(firstToken, deadline, thinking),
                new SupportProperties.Memory(40, Duration.ofHours(2)),
                new SupportProperties.RateLimit(20, false));
    }
}
