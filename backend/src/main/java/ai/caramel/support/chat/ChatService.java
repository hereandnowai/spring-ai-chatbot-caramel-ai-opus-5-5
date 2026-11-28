package ai.caramel.support.chat;

import ai.caramel.support.config.SupportProperties;
import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Service layer: runs one customer turn through the support {@link ChatClient} and returns the
 * reply as a stream of {@link ChatEvent}s. Nothing is sent to the model until the returned
 * {@link Flux} is subscribed.
 *
 * <p>Each provider part is routed by a {@link ReplyPartClassifier} into {@link ChatEvent.Thinking}
 * or {@link ChatEvent.Token} (research R-2, R-8). Conversation memory is read and written here,
 * not by an advisor, so that it only ever holds the customer's message and the answer text
 * (spec FR-004, research R-3).
 *
 * <p>When {@code support.reply.thinking.enabled=false}, the request asks the model for no thoughts
 * and every {@link ChatEvent.Thinking} is dropped, so no thinking reaches the client (spec FR-005,
 * research R-4).
 */
@Service
public class ChatService {

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final ChatErrorMapper errorMapper;
    private final ConversationRegistry conversations;
    private final ReplyPartClassifier classifier;
    private final SupportProperties.Reply replyLimits;
    private final boolean thinkingEnabled;

    public ChatService(
            ChatClient chatClient,
            ChatMemory chatMemory,
            ChatErrorMapper errorMapper,
            ConversationRegistry conversations,
            ReplyPartClassifier classifier,
            SupportProperties properties) {
        this.chatClient = chatClient;
        this.chatMemory = chatMemory;
        this.errorMapper = errorMapper;
        this.conversations = conversations;
        this.classifier = classifier;
        this.replyLimits = properties.reply();
        this.thinkingEnabled = properties.reply().thinking().enabled();
    }

    /**
     * Streams the reply to one message in the given conversation. The conversation's history is
     * sent with the message, and thinking and answer text stream as separate events.
     *
     * <p>Memory is written only after the reply completes normally, and only when the answer is
     * not blank: the customer's message and the answer text, never thinking. A turn that fails,
     * times out, or is cancelled writes nothing, so memory stays as it was before the turn and a
     * retry does not duplicate the message (research R-3, R-10).
     *
     * <p>Memory is keyed by {@code userId + ":" + conversationId}, so two users can never share
     * a history, even if the ownership check had a bug (research A-10).
     *
     * @throws ConversationNotFoundException synchronously, before any streaming, if the
     *     conversation belongs to another user. The controller maps this to HTTP 404.
     * @throws ConversationBusyException synchronously, before any streaming, if a turn is already
     *     in flight for this conversation. The controller maps this to HTTP 409.
     */
    public Flux<ChatEvent> stream(String userId, String conversationId, String message) {
        if (!conversations.tryBeginTurn(userId, conversationId)) {
            throw new ConversationBusyException();
        }
        String memoryKey = memoryKey(userId, conversationId);
        return Flux.defer(() -> {
                    List<Message> history = chatMemory.get(memoryKey);
                    StringBuilder answer = new StringBuilder();
                    var spec = chatClient.prompt().messages(history).user(message);
                    ChatOptions.Builder<?> options = classifier.requestOptions(thinkingEnabled);
                    if (options != null) {
                        spec = spec.options(options);
                    }
                    Flux<ChatEvent> events = classifier.classify(spec.stream().chatResponse())
                            // Disabled thinking is dropped before the timeouts, so a dropped
                            // thought cannot satisfy the first-output limit (research R-4, R-7).
                            .filter(event -> thinkingEnabled || !(event instanceof ChatEvent.Thinking))
                            .doOnNext(event -> {
                                if (event instanceof ChatEvent.Token token) {
                                    answer.append(token.text());
                                }
                            })
                            // First-output deadline (research R-7): the first thinking or answer
                            // event must arrive in time. Later events have no per-item limit.
                            .timeout(Mono.delay(replyLimits.firstTokenTimeout()), ignored -> Mono.never())
                            // Overall deadline for the whole reply, thinking included.
                            .takeUntilOther(Mono.delay(replyLimits.deadline())
                                    .then(Mono.error(() -> new ChatFailureException(ChatErrorCode.TIMEOUT))));
                    return events
                            .concatWith(Mono.<ChatEvent>fromRunnable(() -> {
                                String text = answer.toString();
                                if (!text.isBlank()) {
                                    // Guarded so New chat racing this write cannot resurrect a
                                    // cleared turn (research R-6, spec FR-026).
                                    conversations.commitTurn(conversationId, () -> chatMemory.add(memoryKey, List.of(
                                            new UserMessage(message),
                                            AssistantMessage.builder().content(text).build())));
                                }
                            }))
                            .concatWith(Flux.just(new ChatEvent.Done()))
                            .onErrorResume(error -> Flux.just(new ChatEvent.Failed(errorMapper.map(error))));
                })
                .doOnSubscribe(subscription -> conversations.attachTurn(conversationId, subscription::cancel))
                // doOnTerminate and doOnCancel run before the terminal signal reaches the caller.
                // doFinally would run after it, so a caller that starts the next turn as soon as
                // the reply completes could still see the turn as in flight.
                .doOnTerminate(() -> conversations.endTurn(conversationId))
                .doOnCancel(() -> conversations.endTurn(conversationId));
    }

    /**
     * New chat: cancels any in-flight turn, forgets the conversation, and clears its memory.
     *
     * <p>{@code remove} runs first and cancels the in-flight turn, which then writes nothing. If
     * that turn is already writing memory, {@code remove} waits for the write, and clearing memory
     * after that removes it (research R-6).
     *
     * @throws ConversationNotFoundException if the conversation is unknown or belongs to another
     *     user. No memory is touched (research A-10).
     */
    public void clear(String userId, String conversationId) {
        if (!conversations.remove(userId, conversationId)) {
            throw new ConversationNotFoundException();
        }
        chatMemory.clear(memoryKey(userId, conversationId));
    }

    private static String memoryKey(String userId, String conversationId) {
        return userId + ":" + conversationId;
    }
}
