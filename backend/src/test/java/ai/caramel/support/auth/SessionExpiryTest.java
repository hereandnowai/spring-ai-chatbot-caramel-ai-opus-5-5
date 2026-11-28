package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.MutableClock;
import ai.caramel.support.TestcontainersConfiguration;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * User Story 3, FR-011: a session ends after 8 hours idle or 7 days after sign-in, whichever comes
 * first (research A-7).
 *
 * <p>Tomcat counts the idle timeout in whole minutes, so a test cannot wait for it; the idle limit
 * is checked through configuration (quickstart step 15 checks it for real). The absolute limit is
 * checked by moving the application {@link Clock} forward.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE) // a failure dump would print the session and CSRF token
@Import(TestcontainersConfiguration.class)
class SessionExpiryTest {

    /** One clock for the whole context: sign-in stamps it, the filter reads it. */
    private static final MutableClock CLOCK = new MutableClock(Instant.parse("2026-11-28T09:00:00Z"));

    /** Overrides the {@code clock} bean from {@code ClockConfig}. */
    @TestBean(name = "clock")
    private Clock clock;

    static Clock clock() {
        return CLOCK;
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private Environment environment;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void idleLimitIsEightHoursByDefault() {
        assertThat(environment.getProperty("server.servlet.session.timeout", Duration.class))
                .isEqualTo(Duration.ofHours(8));
    }

    @Test
    void sessionEndsSevenDaysAfterSignInEvenWhenActive() throws Exception {
        MvcResult registered = mvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(AuthTestSupport.randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + AuthTestSupport.uniqueEmail()
                                + "\",\"password\":\"correct-horse-battery-staple-42\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        MockHttpSession session = (MockHttpSession) registered.getRequest().getSession(false);
        assertThat(session).isNotNull();

        CLOCK.advance(Duration.ofDays(6).plusHours(23));
        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk());

        CLOCK.advance(Duration.ofHours(2));
        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        assertThat(session.isInvalid()).as("the expired session is invalidated").isTrue();
    }
}
