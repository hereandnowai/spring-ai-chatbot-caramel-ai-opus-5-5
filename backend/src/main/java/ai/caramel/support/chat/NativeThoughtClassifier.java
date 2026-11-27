package ai.caramel.support.chat;

import java.util.List;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import reactor.core.publisher.Flux;

/**
 * Default route (research R-1, R-2): the Google GenAI starter returns one {@link Generation} per
 * provider part and marks reasoning parts with the {@code isThought} metadata flag. Thought parts
 * become {@link ChatEvent.Thinking}; every other part is answer text and becomes
 * {@link ChatEvent.Token}. Every generation of every response is read, not only the first.
 *
 * <p>Stateless and thread-safe. The bean is created in {@code ChatClientConfig}.
 */
public final class NativeThoughtClassifier implements ReplyPartClassifier {

    private static final String IS_THOUGHT = "isThought";

    public NativeThoughtClassifier() {}

    @Override
    public Flux<ChatEvent> classify(Flux<ChatResponse> responses) {
        return responses
                .flatMapIterable(response -> response.getResults() == null ? List.of() : response.getResults())
                .handle((generation, sink) -> {
                    AssistantMessage output = generation.getOutput();
                    if (output == null) {
                        return;
                    }
                    String text = output.getText();
                    if (text == null || text.isEmpty()) {
                        return;
                    }
                    sink.next(Boolean.TRUE.equals(output.getMetadata().get(IS_THOUGHT))
                            ? new ChatEvent.Thinking(text)
                            : new ChatEvent.Token(text));
                });
    }

    /**
     * With thinking enabled, the configured model defaults already ask for thoughts, so no
     * per-request options are needed. With thinking disabled, the request asks the model for no
     * thoughts (research R-4, R-8). Gemma may still return thought parts, so {@code ChatService}
     * also drops them.
     */
    @Override
    public ChatOptions.Builder<?> requestOptions(boolean thinkingEnabled) {
        return thinkingEnabled ? null : GoogleGenAiChatOptions.builder().includeThoughts(false);
    }
}
