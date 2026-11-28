package ai.caramel.support.web;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import ai.caramel.support.AuthHttpTestClient;
import ai.caramel.support.AuthHttpTestClient.Cookies;
import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import reactor.core.publisher.Flux;

/**
 * Checks over a real HTTP port that tokens are flushed as the model produces them (spec SC-001,
 * research R-9). The model is stubbed to emit one chunk every 400 ms. If the stack buffered the
 * reply, every event would arrive together at the end, and the gap between the first token and
 * the done event would be near zero.
 *
 * <p>It also checks research A-14 (User Story 3 scenario 6): a reply that started while signed in
 * finishes with {@code done} even when the user signs out mid-stream, and the next request with
 * the old cookies gets {@code 401}.
 *
 * <p>Uses a placeholder key and a mocked model, so it needs no network and no real key. Each test
 * signs up for real through {@link AuthHttpTestClient}, which sends a random
 * {@code X-Forwarded-For}; trusting it keeps per-address auth limits apart between tests.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.ai.google.genai.api-key=test-key-not-real",
            "support.rate-limit.trust-forwarded-for=true"
        })
@Import(TestcontainersConfiguration.class)
class StreamingFlushTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";

    @LocalServerPort
    private int port;

    @MockitoBean
    private ChatModel chatModel;

    private AuthHttpTestClient client;

    @BeforeEach
    void setUp() {
        client = new AuthHttpTestClient(port);
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.interval(Duration.ofMillis(400)).take(3).map(i -> chunk("tok" + i)));
    }

    @Test
    void tokensArriveWhileTheReplyIsStillBeingGenerated() throws Exception {
        Cookies cookies = client.register(AuthTestSupport.uniqueEmail(), PASSWORD);

        Map<String, Long> firstSeenAtMillis = new HashMap<>();
        long start = System.nanoTime();
        HttpURLConnection connection = openChatStream(cookies);
        try (BufferedReader reader = reader(connection)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("event:")) {
                    long elapsed = (System.nanoTime() - start) / 1_000_000L;
                    firstSeenAtMillis.putIfAbsent(eventName(line), elapsed);
                }
            }
        } finally {
            connection.disconnect();
        }

        assertThat(firstSeenAtMillis).containsKeys("token", "done");
        long firstToken = firstSeenAtMillis.get("token");
        long done = firstSeenAtMillis.get("done");
        assertThat(done - firstToken)
                .as("gap between first token and done, in ms (buffered output would be ~0)")
                .isGreaterThan(500);
    }

    @Test
    void replyStartedWhileSignedInFinishesAfterSignOutAndTheNextRequestIs401() throws Exception {
        Cookies cookies = client.register(AuthTestSupport.uniqueEmail(), PASSWORD);

        List<String> events = new ArrayList<>();
        int logoutStatus = -1;
        HttpURLConnection connection = openChatStream(cookies);
        try (BufferedReader reader = reader(connection)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("event:")) {
                    String name = eventName(line);
                    events.add(name);
                    if (name.equals("token") && logoutStatus == -1) {
                        // Sign out from a second request while this stream is still open.
                        logoutStatus = client.logout(cookies).status();
                    }
                }
            }
        } finally {
            connection.disconnect();
        }

        assertThat(logoutStatus).as("sign-out during the stream").isEqualTo(204);
        assertThat(events).as("the stream still ends with done").isNotEmpty();
        assertThat(events.getLast()).isEqualTo("done");
        assertThat(events).doesNotContain("error");

        AuthHttpTestClient.Response next = client.postJson("/api/chat", chatBody(), cookies, true);
        assertThat(next.status()).as("the next request with the old cookies").isEqualTo(401);
        assertThat(next.body()).contains("UNAUTHENTICATED");
    }

    /** Opens {@code POST /api/chat} as the signed-in user, with the session and CSRF header. */
    private HttpURLConnection openChatStream(Cookies cookies) throws Exception {
        HttpURLConnection connection = (HttpURLConnection)
                URI.create("http://localhost:" + port + "/api/chat").toURL().openConnection();
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Accept", "text/event-stream");
        connection.setRequestProperty("Cookie", cookies.header());
        connection.setRequestProperty("X-XSRF-TOKEN", cookies.xsrfToken());
        try (OutputStream out = connection.getOutputStream()) {
            out.write(chatBody().getBytes(UTF_8));
        }
        assertThat(connection.getResponseCode()).as("chat stream status").isEqualTo(200);
        return connection;
    }

    private static BufferedReader reader(HttpURLConnection connection) throws Exception {
        return new BufferedReader(new InputStreamReader(connection.getInputStream(), UTF_8));
    }

    private static String eventName(String line) {
        return line.substring("event:".length()).trim();
    }

    /** A fresh conversation for each request, so no turn is ever busy. */
    private static String chatBody() {
        return "{\"conversationId\":\"" + UUID.randomUUID() + "\",\"message\":\"hi\"}";
    }

    private static ChatResponse chunk(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
