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
import jakarta.servlet.http.Cookie;
import java.util.Arrays;
import java.util.List;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import reactor.core.publisher.Flux;

/** US1 (FR-001 to FR-006, FR-009): {@code POST /api/auth/register} creates an account and signs in. */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthControllerRegisterTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private ChatModel chatModel;

    @BeforeEach
    void stubOneToken() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("hello"))))));
    }

    @Test
    void signUpCreatesTheAccountSignsInAndCanChat() throws Exception {
        String email = "Ana-" + UUID.randomUUID() + "@Example.com";

        MvcResult result = register(email, PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email.toLowerCase(java.util.Locale.ROOT)))
                .andReturn();

        String id = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        assertThat(UUID.fromString(id)).isNotNull();

        Cookie[] cookies = result.getResponse().getCookies();
        assertThat(Arrays.stream(cookies)
                .filter(c -> c.getName().equals("XSRF-TOKEN"))
                .filter(c -> c.getValue() != null && !c.getValue().isEmpty() && c.getMaxAge() != 0))
                .isNotEmpty();

        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        assertThat(session.getAttribute("SPRING_SECURITY_CONTEXT")).isNotNull();
        assertThat(session.getAttribute("signedInAt")).isNotNull();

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

    @Test
    void badlyFormedEmailIs400InvalidRequestOnEmail() throws Exception {
        String body = register("not-an-email", PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(PASSWORD);
    }

    @Test
    void elevenCharacterPasswordIs400WeakPassword() throws Exception {
        String password = "abcdefghijk";
        String body = register(AuthTestSupport.uniqueEmail(), password)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(password);
    }

    @Test
    void passwordOver128CharactersIsWeakPassword() throws Exception {
        String password = "q".repeat(65) + "z".repeat(64);
        String body = register(AuthTestSupport.uniqueEmail(), password)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value(
                        org.hamcrest.Matchers.containsString("128")))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(password);
    }

    @Test
    void exactlyTwelveAndExactly128CharactersAreAccepted() throws Exception {
        String twelve = "zqxwvkjhgfdm";
        String max = "q".repeat(64) + "z".repeat(64);
        assertThat(register(AuthTestSupport.uniqueEmail(), twelve)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).doesNotContain(twelve);
        assertThat(register(AuthTestSupport.uniqueEmail(), max)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).doesNotContain(max);
    }

    @Test
    void commonPasswordIsWeakPassword() throws Exception {
        register(AuthTestSupport.uniqueEmail(), "password1234")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
    }

    @Test
    void secondSignUpWithDifferentCaseIs409WithANeutralMessage() throws Exception {
        String email = "dup-" + UUID.randomUUID() + "@example.com";
        register(email, PASSWORD).andExpect(status().isCreated());

        String body = register(email.toUpperCase(java.util.Locale.ROOT), PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_UNAVAILABLE"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body.toLowerCase(java.util.Locale.ROOT)).doesNotContain("already");
        assertThat(body).doesNotContain(PASSWORD);
        Long rows = jdbc.sql("select count(*) from users where lower(email) = lower(:e)")
                .param("e", email).query(Long.class).single();
        assertThat(rows).isEqualTo(1L);
    }

    @Test
    void malformedJsonIs400InvalidRequest() throws Exception {
        mvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(AuthTestSupport.randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    private ResultActions register(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/register")
                .with(csrf())
                .with(AuthTestSupport.randomClientAddress())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }
}
