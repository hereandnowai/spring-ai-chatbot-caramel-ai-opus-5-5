package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * SC-007, FR-028: sign-up, sign-in, and sign-out work while the model provider is down, because
 * none of them calls the provider.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthWithoutProviderTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void signUpSignInAndSignOutNeverCallTheProvider() throws Exception {
        when(chatModel.stream(any(Prompt.class))).thenThrow(new RuntimeException("provider down"));
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("provider down"));
        String email = AuthTestSupport.uniqueEmail();
        String credentials = "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}";

        mvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(AuthTestSupport.randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials))
                .andExpect(status().isCreated());

        MockHttpSession session = (MockHttpSession) mvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(AuthTestSupport.randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
        assertThat(session).isNotNull();

        mvc.perform(post("/api/auth/logout").session(session).with(csrf()))
                .andExpect(status().isNoContent());

        verify(chatModel, never()).stream(any(Prompt.class));
        verify(chatModel, never()).call(any(Prompt.class));
    }
}
