package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * US2 (FR-012): {@code POST /api/auth/logout} ends the session on the server and answers
 * {@code 204}. It is idempotent, and like every {@code POST} it needs a CSRF token.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthControllerLogoutTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void logoutAfterSignUpIs204AndInvalidatesTheSession() throws Exception {
        MockHttpSession session = signedUpSession();

        String body = mvc.perform(post("/api/auth/logout").session(session).with(csrf()))
                .andExpect(status().isNoContent())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).isEmpty();
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void logoutWithoutASessionIs204() throws Exception {
        mvc.perform(post("/api/auth/logout").with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void logoutWithoutACsrfTokenIs403AndKeepsTheSession() throws Exception {
        MockHttpSession session = signedUpSession();

        mvc.perform(post("/api/auth/logout").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));

        assertThat(session.isInvalid()).isFalse();
    }

    private MockHttpSession signedUpSession() throws Exception {
        MockHttpSession session = (MockHttpSession) mvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(AuthTestSupport.randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + AuthTestSupport.uniqueEmail()
                                + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getRequest().getSession(false);
        assertThat(session).isNotNull();
        return session;
    }
}
