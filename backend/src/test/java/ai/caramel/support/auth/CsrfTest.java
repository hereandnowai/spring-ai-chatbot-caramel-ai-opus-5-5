package ai.caramel.support.auth;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Research A-5 and A-13: every {@code POST} and {@code DELETE} needs a CSRF token. A visitor's
 * first {@code GET} sets a script-readable {@code XSRF-TOKEN} cookie. A missing token is
 * {@code 403 CSRF_INVALID} for a signed-in user, and for a visitor on the public auth paths.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CsrfTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @Autowired
    private CookieCsrfTokenRepository csrfTokenRepository;

    @Test
    void aVisitorsFirstGetSetsAReadableXsrfCookie() throws Exception {
        mvc.perform(get("/api/auth/me")
                        .with(AuthTestSupport.productionCsrfRepository(csrfTokenRepository)))
                .andExpect(status().isUnauthorized())
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andExpect(cookie().httpOnly("XSRF-TOKEN", false));
    }

    @Test
    void signedInChatPostWithoutTokenIs403() throws Exception {
        mvc.perform(post("/api/chat")
                        .with(user("u1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":\"" + UUID.randomUUID() + "\",\"message\":\"hi\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    void signedInChatDeleteWithoutTokenIs403() throws Exception {
        mvc.perform(delete("/api/chat/" + UUID.randomUUID()).with(user("u1")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    void visitorLoginWithoutTokenIs403() throws Exception {
        mvc.perform(post("/api/auth/login")
                        .with(randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"u-" + UUID.randomUUID() + "@example.com\","
                                + "\"password\":\"not-the-real-one-123\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    /** A random client address, so per-address auth limits are never shared between tests. */
    private static RequestPostProcessor randomClientAddress() {
        return request -> {
            ThreadLocalRandom r = ThreadLocalRandom.current();
            request.setRemoteAddr("10." + r.nextInt(256) + "." + r.nextInt(256) + "." + r.nextInt(1, 255));
            return request;
        };
    }
}
