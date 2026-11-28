package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.AuthHttpTestClient;
import ai.caramel.support.AuthHttpTestClient.Cookies;
import ai.caramel.support.AuthHttpTestClient.Response;
import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Constitution VI, User Story 3 scenario 5: the session cookie is {@code HttpOnly},
 * {@code SameSite=Lax}, and {@code Secure} by default (research A-8). The session ID never appears
 * in a response body, and the {@code XSRF-TOKEN} cookie stays readable by the SPA.
 *
 * <p>Runs on a real port: only the servlet container writes the {@code JSESSIONID} header. No
 * cookie property is set here, so the defaults apply. If a developer's {@code .env} sets
 * {@code SESSION_COOKIE_SECURE=false}, this test fails by design: that override is for local
 * HTTP only and must never be the default.
 *
 * <p>Assertion messages never include the cookie values.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.ai.google.genai.api-key=test-key-not-real",
            "support.rate-limit.trust-forwarded-for=true"
        })
@Import(TestcontainersConfiguration.class)
class SessionCookieFlagsTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";

    @LocalServerPort
    private int port;

    @MockitoBean
    private ChatModel chatModel;

    private AuthHttpTestClient client;

    @BeforeEach
    void setUp() {
        client = new AuthHttpTestClient(port);
    }

    @Test
    void registerAndLoginSetAHardenedSessionCookie() throws Exception {
        String email = AuthTestSupport.uniqueEmail();

        Response registered = signInResponse("/api/auth/register", email);
        assertThat(registered.status()).as("register status").isEqualTo(201);
        assertHardenedSessionCookie(registered, "register");

        Response loggedIn = signInResponse("/api/auth/login", email);
        assertThat(loggedIn.status()).as("login status").isEqualTo(200);
        assertHardenedSessionCookie(loggedIn, "login");
    }

    private Response signInResponse(String path, String email) throws Exception {
        Cookies visitor = client.visitorCookies();
        String json = "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}";
        return client.postJson(path, json, visitor, true);
    }

    private static void assertHardenedSessionCookie(Response response, String step) {
        String sessionCookie = onlyCookieHeader(response.setCookies(), "JSESSIONID=", step);
        String sessionId = response.cookie("JSESSIONID").orElseThrow();
        List<String> attributes = attributes(sessionCookie);

        assertThat(attributes).as(step + ": JSESSIONID has HttpOnly").contains("httponly");
        assertThat(attributes).as(step + ": JSESSIONID has SameSite=Lax").contains("samesite=lax");
        assertThat(attributes).as(step + ": JSESSIONID has Secure").contains("secure");

        assertThat(response.body().contains(sessionId))
                .as(step + ": the response body does not contain the session ID")
                .isFalse();

        String xsrfCookie = onlyCookieHeader(response.setCookies(), "XSRF-TOKEN=", step);
        assertThat(attributes(xsrfCookie))
                .as(step + ": XSRF-TOKEN is readable by the SPA (no HttpOnly)")
                .doesNotContain("httponly");
    }

    /** The last {@code Set-Cookie} header for the cookie, never echoed in a failure message. */
    private static String onlyCookieHeader(List<String> setCookies, String prefix, String step) {
        String found = null;
        for (String header : setCookies) {
            if (header.startsWith(prefix)) {
                found = header;
            }
        }
        assertThat(found != null).as(step + ": a Set-Cookie header starts with " + prefix).isTrue();
        return found;
    }

    /** The attribute names and {@code name=value} pairs after the cookie value, lower case. */
    private static List<String> attributes(String setCookie) {
        String[] parts = setCookie.split(";");
        return java.util.Arrays.stream(parts)
                .skip(1)
                .map(part -> part.trim().toLowerCase(java.util.Locale.ROOT).replace(" ", ""))
                .toList();
    }
}
