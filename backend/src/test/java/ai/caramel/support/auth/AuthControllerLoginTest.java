package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import reactor.core.publisher.Flux;

/**
 * US2 (FR-007, FR-008, FR-012): {@code POST /api/auth/login} signs a returning user in. A wrong
 * password and an unknown email get the same answer, and the session ID changes at sign-in.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthControllerLoginTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @BeforeEach
    void stubOneToken() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("hello"))))));
    }

    @Test
    void correctEmailAndPasswordGive200WithTheUser() throws Exception {
        String email = AuthTestSupport.uniqueEmail();
        String id = registeredId(email);

        String body = login(email, PASSWORD, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.email").value(email))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(PASSWORD);
    }

    @Test
    void upperCaseEmailSignsInToTheSameAccount() throws Exception {
        String email = AuthTestSupport.uniqueEmail();
        String id = registeredId(email);

        login(email.toUpperCase(Locale.ROOT), PASSWORD, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheIdenticalAnswer() throws Exception {
        String email = AuthTestSupport.uniqueEmail();
        registeredId(email);

        MvcResult wrongPassword = login(email, "not-the-right-password-9", null).andReturn();
        MvcResult unknownEmail = login(AuthTestSupport.uniqueEmail(), PASSWORD, null).andReturn();

        assertThat(wrongPassword.getResponse().getStatus()).isEqualTo(401);
        assertThat(unknownEmail.getResponse().getStatus()).isEqualTo(401);
        String wrongBody = wrongPassword.getResponse().getContentAsString();
        String unknownBody = unknownEmail.getResponse().getContentAsString();
        assertThat(wrongBody).isEqualTo(unknownBody);
        assertThat((String) JsonPath.read(wrongBody, "$.code")).isEqualTo("INVALID_CREDENTIALS");
        assertThat((String) JsonPath.read(wrongBody, "$.message")).isEqualTo("Email or password is incorrect");
        assertThat(wrongBody).doesNotContain("not-the-right-password-9");
        assertThat(unknownBody).doesNotContain(PASSWORD);
    }

    @Test
    void elevenCharacterPasswordIs401Not400() throws Exception {
        String email = AuthTestSupport.uniqueEmail();
        registeredId(email);

        login(email, "abcdefghijk", null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void missingPasswordFieldIs400InvalidRequest() throws Exception {
        mvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(AuthTestSupport.randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + AuthTestSupport.uniqueEmail() + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void malformedJsonIs400InvalidRequest() throws Exception {
        mvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(AuthTestSupport.randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void signInChangesThePreExistingSessionId() throws Exception {
        String email = AuthTestSupport.uniqueEmail();
        registeredId(email);
        MockHttpSession visitorSession = new MockHttpSession();
        String before = visitorSession.getId();

        MvcResult result = login(email, PASSWORD, visitorSession)
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession after = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(after).isNotNull();
        assertThat(after.getId()).isNotEqualTo(before);
        assertThat(after.getAttribute("SPRING_SECURITY_CONTEXT")).isNotNull();
    }

    @Test
    void signInSetsAnXsrfTokenCookie() throws Exception {
        String email = AuthTestSupport.uniqueEmail();
        registeredId(email);

        Cookie[] cookies = login(email, PASSWORD, null)
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookies();

        assertThat(Arrays.stream(cookies)
                .filter(c -> c.getName().equals("XSRF-TOKEN"))
                .filter(c -> c.getValue() != null && !c.getValue().isEmpty() && c.getMaxAge() != 0))
                .isNotEmpty();
    }

    @Test
    void theNewSessionCanChat() throws Exception {
        String email = AuthTestSupport.uniqueEmail();
        registeredId(email);
        MvcResult result = login(email, PASSWORD, null)
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);

        MvcResult chat = mvc.perform(post("/api/chat")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":\"" + UUID.randomUUID()
                                + "\",\"message\":\"How do I stream a reply?\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        mvc.perform(asyncDispatch(chat))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));
    }

    /** Creates an account through the real sign-up endpoint and returns its ID. */
    private String registeredId(String email) throws Exception {
        String body = mvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(AuthTestSupport.randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, PASSWORD)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private ResultActions login(String email, String password, MockHttpSession session) throws Exception {
        var builder = post("/api/auth/login")
                .with(csrf())
                .with(AuthTestSupport.randomClientAddress())
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email, password));
        if (session != null) {
            builder.session(session);
        }
        return mvc.perform(builder);
    }

    private static String credentials(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }
}
