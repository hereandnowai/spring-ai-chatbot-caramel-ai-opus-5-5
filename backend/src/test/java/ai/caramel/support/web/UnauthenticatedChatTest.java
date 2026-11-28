package ai.caramel.support.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import ai.caramel.support.AuthHttpTestClient;
import ai.caramel.support.AuthHttpTestClient.Cookies;
import ai.caramel.support.AuthHttpTestClient.Response;
import ai.caramel.support.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;

/**
 * Constitution VI, User Story 4 scenario 5: both chat endpoints answer an unauthenticated call with
 * a JSON {@code 401 UNAUTHENTICATED}, never a redirect, a browser login prompt, or a stream. This
 * holds with and without a CSRF token (research A-13). The model is never called and memory is
 * never changed.
 *
 * <p>Runs on a real port, so the responses are exactly what the servlet container sends.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.ai.google.genai.api-key=test-key-not-real",
            "support.rate-limit.trust-forwarded-for=true"
        })
@Import(TestcontainersConfiguration.class)
class UnauthenticatedChatTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @LocalServerPort
    private int port;

    @Autowired
    private ChatMemory chatMemory;

    @MockitoBean
    private ChatModel chatModel;

    private AuthHttpTestClient client;

    @BeforeEach
    void setUp() {
        client = new AuthHttpTestClient(port);
    }

    @AfterEach
    void modelIsNeverCalled() {
        verify(chatModel, never()).stream(any(Prompt.class));
    }

    @Test
    void postWithoutSessionOrCsrfTokenIs401() throws Exception {
        assertUnauthenticated(client.postJson("/api/chat", chatBody(), Cookies.NONE, false));
    }

    @Test
    void postWithoutSessionButWithValidCsrfTokenIs401() throws Exception {
        Cookies visitor = client.visitorCookies();

        assertUnauthenticated(client.postJson("/api/chat", chatBody(), visitor, true));
    }

    @Test
    void deleteWithoutSessionOrCsrfTokenIs401() throws Exception {
        assertUnauthenticated(client.delete("/api/chat/" + UUID.randomUUID(), Cookies.NONE, false));
    }

    @Test
    void deleteWithoutSessionButWithValidCsrfTokenIs401() throws Exception {
        Cookies visitor = client.visitorCookies();

        assertUnauthenticated(client.delete("/api/chat/" + UUID.randomUUID(), visitor, true));
    }

    @Test
    void unauthenticatedDeleteLeavesMemoryUnchanged() throws Exception {
        String id = UUID.randomUUID().toString();
        chatMemory.add(id, new UserMessage("kept"));

        assertUnauthenticated(client.delete("/api/chat/" + id, client.visitorCookies(), true));

        assertThat(chatMemory.get(id)).extracting(Message::getText).containsExactly("kept");
    }

    private void assertUnauthenticated(Response response) {
        assertThat(response.status()).isEqualTo(401);
        assertThat(objectMapper.readTree(response.body()).path("code").asString())
                .isEqualTo("UNAUTHENTICATED");
        assertThat(response.headers().firstValue("WWW-Authenticate")).isEmpty();
        assertThat(response.headers().firstValue("Location")).isEmpty();
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
                .doesNotContain("text/event-stream");
    }

    private static String chatBody() {
        return "{\"conversationId\":\"" + UUID.randomUUID() + "\",\"message\":\"hi\"}";
    }
}
