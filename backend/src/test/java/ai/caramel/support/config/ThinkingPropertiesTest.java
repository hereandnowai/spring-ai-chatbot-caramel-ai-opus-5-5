package ai.caramel.support.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** Binding of the thinking switch and route (spec FR-005, data-model.md, research R-4, R-8). */
class ThinkingPropertiesTest {

    private static SupportProperties bind(Map<String, String> map) {
        return new Binder(new MapConfigurationPropertySource(map))
                .bindOrCreate("support", SupportProperties.class);
    }

    @Test
    void defaultsAreEnabledAndNative() {
        SupportProperties props = bind(Map.of());

        assertThat(props.reply().thinking().enabled()).isTrue();
        assertThat(props.reply().thinking().mode()).isEqualTo(SupportProperties.ThinkingMode.NATIVE);
    }

    @Test
    void bindsDisabledAndTags() {
        SupportProperties props = bind(Map.of(
                "support.reply.thinking.enabled", "false",
                "support.reply.thinking.mode", "tags"));

        assertThat(props.reply().thinking().enabled()).isFalse();
        assertThat(props.reply().thinking().mode()).isEqualTo(SupportProperties.ThinkingMode.TAGS);
    }

    @Test
    void unknownModeFailsToBind() {
        assertThatThrownBy(() -> bind(Map.of("support.reply.thinking.mode", "bogus")))
                .isInstanceOf(BindException.class);
    }
}
