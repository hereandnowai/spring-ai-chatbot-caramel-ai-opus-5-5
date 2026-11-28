package ai.caramel.support.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestSettings;
import ai.caramel.support.auth.AuthProperties;
import ai.caramel.support.auth.SecurityConfig;
import ai.caramel.support.chat.ChatErrorCode;
import ai.caramel.support.chat.ChatEvent;
import ai.caramel.support.chat.ChatFailure;
import ai.caramel.support.chat.ChatService;
import ai.caramel.support.config.SupportProperties;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import reactor.core.publisher.Flux;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * SSE framing and request validation for {@code POST /api/chat}, with the service stubbed.
 */
@WebMvcTest(ChatController.class)
@Import(SecurityConfig.class)
class ChatControllerStreamTest {

    private static final String CONVERSATION = "11111111-1111-4111-8111-111111111111";

    @Autowired
    private MockMvc mvc;

    // JUnit creates a new instance per test method, so each method signs in as a fresh user.
    private final String userId = AuthTestSupport.newUserId();

    private final ObjectMapper objectMapper = new ObjectMapper();

    @MockitoBean
    private ChatService chatService;

    /**
     * The slice does not scan {@code AuthBeansConfig}. Without a user service, Boot would create
     * its default in-memory user and log a generated password (research A-15).
     */
    @MockitoBean
    private UserDetailsService userDetailsService;

    /**
     * {@code @WebMvcTest} includes servlet filters, so {@link RateLimitFilter} is created here and
     * needs its settings and clock. The security chain also needs {@link AuthProperties}.
     */
    @TestConfiguration
    static class FilterDependencies {

        @Bean
        SupportProperties supportProperties() {
            return TestSettings.defaults();
        }

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }

        /** The security chain's absolute-timeout filter needs it; the slice does not bind it. */
        @Bean
        AuthProperties authProperties() {
            return AuthProperties.defaults();
        }
    }

    @Test
    void streamsTokensThenDoneAsServerSentEvents() throws Exception {
        when(chatService.stream(eq(userId), eq(CONVERSATION), eq("hi"))).thenReturn(Flux.just(
                new ChatEvent.Token("Hel"), new ChatEvent.Token("lo"), new ChatEvent.Done()));

        String body = streamBody(validRequest("hi"));

        assertThat(body).contains("event:token").contains("\"Hel\"").contains("\"lo\"");
        assertThat(body.indexOf("\"Hel\"")).isLessThan(body.indexOf("\"lo\""));
        assertThat(body.indexOf("\"lo\"")).isLessThan(body.indexOf("event:done"));
    }

    @Test
    void newlinesInTokensAreEncodedInsideTheJsonString() throws Exception {
        when(chatService.stream(any(), any(), any())).thenReturn(Flux.just(
                new ChatEvent.Token("line one\nline two"), new ChatEvent.Done()));

        String body = streamBody(validRequest("hi"));

        // The JSON string carries a literal backslash-n, so the SSE data line is not split.
        assertThat(body).contains("\"line one\\nline two\"");
    }

    @Test
    void streamsThinkingAsItsOwnEventBeforeTokens() throws Exception {
        when(chatService.stream(any(), any(), any())).thenReturn(Flux.just(
                new ChatEvent.Thinking("a\nb"), new ChatEvent.Token("answer"), new ChatEvent.Done()));

        String body = streamBody(validRequest("hi"));

        // Thinking is its own SSE event, and its data is a JSON string with an escaped newline.
        assertThat(body).contains("event:thinking").contains("\"a\\nb\"");
        assertThat(body.indexOf("event:thinking")).isLessThan(body.indexOf("event:token"));
    }

    @Test
    void failureIsSentAsErrorEventWithFixedMessage() throws Exception {
        when(chatService.stream(any(), any(), any())).thenReturn(Flux.just(
                new ChatEvent.Failed(ChatFailure.of(ChatErrorCode.TIMEOUT))));

        String body = streamBody(validRequest("hi"));

        assertThat(body).contains("event:error").contains("\"TIMEOUT\"");
        assertThat(body).contains(ChatErrorCode.TIMEOUT.userMessage());
    }

    @Test
    void thinkingThenProviderFailureIsAnInStreamErrorNot503() throws Exception {
        // Contract "Timing": a first thinking event means the stream has started, so a later
        // provider failure is an in-stream error event, not HTTP 503.
        when(chatService.stream(any(), any(), any())).thenReturn(Flux.just(
                new ChatEvent.Thinking("t"),
                new ChatEvent.Failed(ChatFailure.of(ChatErrorCode.PROVIDER_UNAVAILABLE))));

        String body = streamBody(validRequest("hi")); // asserts HTTP 200

        assertThat(body).contains("event:thinking").contains("event:error").contains("PROVIDER_UNAVAILABLE");
        assertThat(body.indexOf("event:thinking")).isLessThan(body.indexOf("event:error"));
    }

    @Test
    void providerFailureBeforeFirstTokenIsHttp503WithApiError() throws Exception {
        when(chatService.stream(any(), any(), any())).thenReturn(Flux.just(
                new ChatEvent.Failed(ChatFailure.of(ChatErrorCode.PROVIDER_UNAVAILABLE))));

        MvcResult result = mvc.perform(post("/api/chat").with(AuthTestSupport.signedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content(validRequest("hi")))
                .andReturn();
        if (result.getRequest().isAsyncStarted()) {
            result = mvc.perform(asyncDispatch(result)).andReturn();
        }

        assertThat(result.getResponse().getStatus()).isEqualTo(503);
        assertThat(result.getResponse().getContentAsString()).contains("PROVIDER_UNAVAILABLE");
        assertThat(result.getResponse().getContentType()).startsWith("application/json");
    }

    @Test
    void rejectsMalformedConversationIdWith400() throws Exception {
        mvc.perform(post("/api/chat").with(AuthTestSupport.signedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM) // as the real client sends it
                        .content("{\"conversationId\":\"not-a-uuid\",\"message\":\"hi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("INVALID_REQUEST")));
    }

    @Test
    void rejectsBlankMessageWith400() throws Exception {
        mvc.perform(post("/api/chat").with(AuthTestSupport.signedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM) // as the real client sends it
                        .content(validRequest("   ")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsMessageLongerThan4000CharactersWith400() throws Exception {
        String tooLong = "a".repeat(4001);
        mvc.perform(post("/api/chat").with(AuthTestSupport.signedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM) // as the real client sends it
                        .content(validRequest(tooLong)))
                .andExpect(status().isBadRequest());
    }

    /**
     * SC-012, FR-037: with sign-in in place, a reply still uses exactly the 001/003 event names and
     * data shapes (specs/001-tech-support-chat/contracts/sse-events.md).
     */
    @Test
    void signedInReplyKeepsTheThinkingTokenDoneContract() throws Exception {
        when(chatService.stream(eq(userId), eq(CONVERSATION), eq("hi"))).thenReturn(Flux.just(
                new ChatEvent.Thinking("t"), new ChatEvent.Token("a"), new ChatEvent.Done()));

        List<String[]> frames = frames(streamBody(validRequest("hi")));

        assertThat(frames).extracting(frame -> frame[0]).containsExactly("thinking", "token", "done");
        assertThat(jsonOf(frames.get(0)).isString()).isTrue();
        assertThat(jsonOf(frames.get(0)).asString()).isEqualTo("t");
        assertThat(jsonOf(frames.get(1)).isString()).isTrue();
        assertThat(jsonOf(frames.get(1)).asString()).isEqualTo("a");
        JsonNode done = jsonOf(frames.get(2));
        assertThat(done.isObject()).isTrue();
        assertThat(done.size()).as("done data is {}").isZero();
    }

    @Test
    void signedInReplyKeepsTheTokenErrorContract() throws Exception {
        when(chatService.stream(eq(userId), eq(CONVERSATION), eq("hi"))).thenReturn(Flux.just(
                new ChatEvent.Token("a"), new ChatEvent.Failed(ChatFailure.of(ChatErrorCode.TIMEOUT))));

        List<String[]> frames = frames(streamBody(validRequest("hi")));

        assertThat(frames).extracting(frame -> frame[0]).containsExactly("token", "error");
        assertThat(jsonOf(frames.get(0)).asString()).isEqualTo("a");
        JsonNode error = jsonOf(frames.get(1));
        assertThat(error.get("code").asString()).isEqualTo("TIMEOUT");
        assertThat(error.get("message").asString()).isEqualTo(ChatErrorCode.TIMEOUT.userMessage());
        // The error object keeps its 001 shape: no auth-only fieldErrors member.
        assertThat(new ArrayList<>(error.propertyNames()))
                .contains("code", "message")
                .isSubsetOf("code", "message", "retryAfterSeconds");
    }

    /** Each SSE frame as {@code [eventName, dataLine]}, in order. */
    private static List<String[]> frames(String body) {
        List<String[]> frames = new ArrayList<>();
        for (String block : body.split("\n\n")) {
            String event = null;
            StringBuilder data = new StringBuilder();
            for (String line : block.split("\n")) {
                if (line.startsWith("event:")) {
                    event = line.substring("event:".length()).trim();
                } else if (line.startsWith("data:")) {
                    data.append(line.substring("data:".length()).trim());
                }
            }
            if (event != null) {
                frames.add(new String[] {event, data.toString()});
            }
        }
        return frames;
    }

    private JsonNode jsonOf(String[] frame) {
        return objectMapper.readTree(frame[1]);
    }

    private String streamBody(String json) throws Exception {
        MvcResult started = mvc.perform(post("/api/chat").with(AuthTestSupport.signedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content(json))
                .andExpect(request().asyncStarted())
                .andReturn();
        return mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private static String validRequest(String message) {
        return "{\"conversationId\":\"" + CONVERSATION + "\",\"message\":\"" + message + "\"}";
    }
}
