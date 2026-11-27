package ai.caramel.support.chat;

import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import reactor.core.publisher.Flux;

/**
 * Splits a streamed provider reply into reasoning and answer text (research R-8). The native
 * implementation routes parts by their {@code isThought} metadata. The tag fallback splits
 * {@code <thinking>} blocks out of the answer text. The bean is chosen by
 * {@code support.reply.thinking.mode}.
 */
public interface ReplyPartClassifier {

    /** Turns provider responses into Thinking and Token events only. Never emits empty text. */
    Flux<ChatEvent> classify(Flux<ChatResponse> responses);

    /** Per-request options, or null for none. Keeps provider classes out of ChatService. */
    ChatOptions.Builder<?> requestOptions(boolean thinkingEnabled);
}
