package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Research A-15: our own {@code UserDetailsService} makes Boot back off, so no generated user is
 * created and no generated password is logged (Constitution II).
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@Import(TestcontainersConfiguration.class)
class DefaultUserBackOffTest {

    @Autowired
    private ConfigurableApplicationContext context;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void bootCreatesNoInMemoryUser() {
        assertThat(context.getBeansOfType(InMemoryUserDetailsManager.class)).isEmpty();
    }

    @Test
    void theOnlyUserDetailsServiceIsDefinedInAuthBeansConfig() {
        String[] names = context.getBeanNamesForType(UserDetailsService.class);

        assertThat(names).hasSize(1);
        assertThat(context.getBeanFactory().getBeanDefinition(names[0]).getFactoryBeanName())
                .isEqualTo("authBeansConfig");
    }
}
