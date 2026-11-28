package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.caramel.support.TestSettings;
import ai.caramel.support.config.SupportProperties;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;

/**
 * Thinking routing and memory rules of {@link ChatService} with a stub model (spec FR-001, FR-002,
 * FR-004; SC-002; research R-2, R-3, R-10). Thinking streams as its own event and never reaches
 * memory or the prompt of a later turn.
 */
class ChatServiceThinkingTest {

    private ChatModel chatModel;
    private ChatMemory memory;
    private ChatClient client;
    private ConversationRegistry registry;
    private ChatService service;
    private static final String USER = "user-1";
    private String conversation;

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        // Research R-4: the options must be GoogleGenAiChatOptions, not the generic ChatOptions.
        when(chatModel.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        memory = MessageWindowChatMemory.builder().maxMessages(40).build();
        client = ChatClient.builder(chatModel).defaultSystem("SYSTEM").build();
        registry = new ConversationRegistry(Clock.systemUTC());
        service = newService(TestSettings.defaults(), new NativeThoughtClassifier());
        conversation = UUID.randomUUID().toString();
    }

    @Test
    void thoughtAndAnswerInTheSameResponseGiveThinkingThenToken() {
        ChatResponse both = new ChatResponse(List.of(
                thoughtGeneration("t"), new Generation(new AssistantMessage("a"))));
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(both));

        StepVerifier.create(service.stream(USER, conversation, "q"))
                .expectNext(new ChatEvent.Thinking("t"))
                .expectNext(new ChatEvent.Token("a"))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();
    }

    @Test
    void thoughtAndAnswerInSeparateResponsesKeepTheirOrder() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(thought("t1"), thought("t2"), answer("a1"), answer("a2")));

        StepVerifier.create(service.stream(USER, conversation, "q"))
                .expectNext(new ChatEvent.Thinking("t1"))
                .expectNext(new ChatEvent.Thinking("t2"))
                .expectNext(new ChatEvent.Token("a1"))
                .expectNext(new ChatEvent.Token("a2"))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();
    }

    @Test
    void thinkingAfterTheAnswerStaysThinking() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(thought("t1"), answer("a1"), thought("t2")));

        StepVerifier.create(service.stream(USER, conversation, "q"))
                .expectNext(new ChatEvent.Thinking("t1"))
                .expectNext(new ChatEvent.Token("a1"))
                .expectNext(new ChatEvent.Thinking("t2"))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();
    }

    @Test
    void memoryHoldsOnlyTheQuestionAndTheAnswer() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(thought("SECRET-REASONING"), answer("The "), answer("answer")));

        service.stream(USER, conversation, "q").blockLast();

        List<Message> stored = memory.get(USER + ":" + conversation);
        assertThat(stored).hasSize(2);
        assertThat(stored.get(0)).isInstanceOf(UserMessage.class);
        assertThat(stored.get(0).getText()).isEqualTo("q");
        assertThat(stored.get(1)).isInstanceOf(AssistantMessage.class);
        assertThat(stored.get(1).getText()).isEqualTo("The answer");
        assertThat(stored).extracting(Message::getText).noneMatch(t -> t.contains("SECRET-REASONING"));
    }

    @Test
    void thinkingOnlyReplyEndsWithDoneAndWritesNothing() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(thought("x")));

        StepVerifier.create(service.stream(USER, conversation, "q"))
                .expectNext(new ChatEvent.Thinking("x"))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();

        assertThat(memory.get(USER + ":" + conversation)).isEmpty();
    }

    @Test
    void historyIsSentWithoutThinking() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(thought("T1"), answer("a1")),
                Flux.just(answer("a2")));

        service.stream(USER, conversation, "q1").blockLast();
        service.stream(USER, conversation, "q2").blockLast();

        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(2)).stream(prompts.capture());
        List<String> second = prompts.getAllValues().get(1).getInstructions().stream()
                .map(Message::getText)
                .toList();
        assertThat(second).containsExactly("SYSTEM", "q1", "a1", "q2");
        assertThat(second).noneMatch(t -> t.contains("T1"));
    }

    @Test
    void disabledThinkingEmitsNoThinkingEvents() {
        // Research R-1 finding 3: Gemma returns thought parts even with includeThoughts=false.
        ChatService disabled = newService(
                TestSettings.withThinking(false, SupportProperties.ThinkingMode.NATIVE), new NativeThoughtClassifier());
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(thought("t"), answer("a"), thought("t2")));

        StepVerifier.create(disabled.stream(USER, conversation, "q"))
                .expectNext(new ChatEvent.Token("a"))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();
    }

    @Test
    void disabledThinkingAsksTheModelForNoThoughts() {
        ChatService disabled = newService(
                TestSettings.withThinking(false, SupportProperties.ThinkingMode.NATIVE), new NativeThoughtClassifier());
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(answer("a")));

        disabled.stream(USER, conversation, "q").blockLast();

        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).stream(prompt.capture());
        assertThat(prompt.getValue().getOptions()).isInstanceOf(GoogleGenAiChatOptions.class);
        assertThat(((GoogleGenAiChatOptions) prompt.getValue().getOptions()).getIncludeThoughts()).isFalse();
    }

    @Test
    void droppedThoughtDoesNotSatisfyTheFirstOutputLimit() {
        // Research R-7: a thought dropped because thinking is disabled is not visible output, so
        // the first-output limit (30 s) still fires.
        ChatService disabled = newService(
                TestSettings.withThinking(false, SupportProperties.ThinkingMode.NATIVE), new NativeThoughtClassifier());
        when(chatModel.stream(any(Prompt.class))).thenAnswer(
                invocation -> Flux.concat(Flux.just(thought("t")), Flux.<ChatResponse>never()));

        StepVerifier.withVirtualTime(() -> disabled.stream(USER, conversation, "q"))
                .expectSubscription()
                .thenAwait(Duration.ofSeconds(31))
                .assertNext(event -> assertThat(((ChatEvent.Failed) event).failure().code())
                        .isEqualTo(ChatErrorCode.TIMEOUT))
                .verifyComplete();
    }

    @Test
    void failureAfterThinkingLeavesMemoryUnchanged() {
        // Spec FR-029: a failed turn writes nothing, even when thinking had already streamed.
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(answer("a1")),
                Flux.concat(Flux.just(thought("t")), Flux.error(new IOException("dropped"))));
        service.stream(USER, conversation, "q1").blockLast();

        StepVerifier.create(service.stream(USER, conversation, "q2"))
                .expectNext(new ChatEvent.Thinking("t"))
                .assertNext(event -> assertThat(((ChatEvent.Failed) event).failure().code())
                        .isEqualTo(ChatErrorCode.PROVIDER_UNAVAILABLE))
                .verifyComplete();

        assertThat(memory.get(USER + ":" + conversation)).extracting(Message::getText).containsExactly("q1", "a1");
    }

    @Test
    void cancelAfterThinkingLeavesMemoryUnchanged() {
        Sinks.Many<ChatResponse> model = Sinks.many().unicast().onBackpressureBuffer();
        when(chatModel.stream(any(Prompt.class))).thenReturn(model.asFlux());

        StepVerifier.create(service.stream(USER, conversation, "q"))
                .then(() -> model.tryEmitNext(thought("t")))
                .expectNext(new ChatEvent.Thinking("t"))
                .then(() -> model.tryEmitNext(answer("a")))
                .expectNext(new ChatEvent.Token("a"))
                .thenCancel()
                .verify();

        assertThat(memory.get(USER + ":" + conversation)).isEmpty();
    }

    @Test
    void firstThinkingSatisfiesTheFirstOutputLimit() {
        // Spec FR-027: the first thinking text is visible output, so a 40 s wait for the answer
        // after it does not trip the 30 s first-output limit (the 60 s deadline still applies).
        when(chatModel.stream(any(Prompt.class))).thenAnswer(invocation -> Flux.concat(
                Flux.just(thought("t")),
                Mono.delay(Duration.ofSeconds(40)).map(i -> answer("a"))));

        StepVerifier.withVirtualTime(() -> service.stream(USER, conversation, "q"))
                .expectSubscription()
                .thenAwait(Duration.ofSeconds(41))
                .expectNext(new ChatEvent.Thinking("t"))
                .expectNext(new ChatEvent.Token("a"))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();
    }

    @Test
    void clearDuringCommitLeavesMemoryEmpty() throws InterruptedException {
        // Research R-6, spec FR-026: New chat arriving while the finished turn is being written
        // must not leave that turn in memory.
        ChatMemory real = memory;
        AtomicReference<ChatService> serviceRef = new AtomicReference<>();
        AtomicReference<Thread> clearThread = new AtomicReference<>();
        CountDownLatch written = new CountDownLatch(1);
        ChatMemory racing = new ChatMemory() {
            @Override
            public void add(String conversationId, List<Message> messages) {
                Thread clearer = new Thread(() -> serviceRef.get().clear(USER, conversation));
                clearThread.set(clearer);
                clearer.start();
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                real.add(conversationId, messages);
                written.countDown();
            }

            @Override
            public List<Message> get(String conversationId) {
                return real.get(conversationId);
            }

            @Override
            public void clear(String conversationId) {
                real.clear(conversationId);
            }
        };
        ChatService racingService = new ChatService(
                client, racing, new ChatErrorMapper(), registry, new NativeThoughtClassifier(), TestSettings.defaults());
        serviceRef.set(racingService);
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(answer("a")));

        racingService.stream(USER, conversation, "q").subscribe();

        assertThat(written.await(5, TimeUnit.SECONDS)).isTrue();
        clearThread.get().join(5000);
        assertThat(clearThread.get().isAlive()).isFalse();
        assertThat(real.get(USER + ":" + conversation)).isEmpty();
    }

    private ChatService newService(SupportProperties props, ReplyPartClassifier classifier) {
        return new ChatService(client, memory, new ChatErrorMapper(), registry, classifier, props);
    }

    private static ChatResponse answer(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    private static Generation thoughtGeneration(String text) {
        return new Generation(AssistantMessage.builder()
                .content(text).properties(Map.of("isThought", true)).build());
    }

    private static ChatResponse thought(String text) {
        return new ChatResponse(List.of(thoughtGeneration(text)));
    }
}
