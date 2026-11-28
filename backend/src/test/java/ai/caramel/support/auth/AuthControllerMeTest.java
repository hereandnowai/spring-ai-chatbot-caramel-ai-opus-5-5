package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** US1 and US3: {@code GET /api/auth/me} returns the signed-in user, or {@code 401} for a visitor. */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthControllerMeTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @Autowired
    private CookieCsrfTokenRepository csrfTokenRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void visitorGets401AndAnXsrfCookie() throws Exception {
        mvc.perform(get("/api/auth/me")
                        .with(AuthTestSupport.productionCsrfRepository(csrfTokenRepository)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    void signedInUserGetsExactlyIdAndEmail() throws Exception {
        MvcResult registered = mvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(AuthTestSupport.randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + AuthTestSupport.uniqueEmail()
                                + "\",\"password\":\"correct-horse-battery-staple-42\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        MockHttpSession session = (MockHttpSession) registered.getRequest().getSession(false);
        JsonNode registerBody = objectMapper.readTree(registered.getResponse().getContentAsString());

        String meBody = mvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode me = objectMapper.readTree(meBody);

        assertThat(me.get("id").asString()).isEqualTo(registerBody.get("id").asString());
        assertThat(me.get("email").asString()).isEqualTo(registerBody.get("email").asString());
        List<String> names = new ArrayList<>(me.propertyNames());
        assertThat(names).containsExactlyInAnyOrder("id", "email");
        // MockHttpSession IDs are short counters, so the ID itself is not searched for; the exact
        // key set above already rules out a session field.
        assertThat(meBody).doesNotContain("argon2").doesNotContainIgnoringCase("session");
    }
}
