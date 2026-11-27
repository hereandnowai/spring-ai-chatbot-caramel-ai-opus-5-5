package ai.caramel.support.chat;

import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

/**
 * Routing of provider parts by their {@code isThought} metadata (research R-2, R-8). Thought parts
 * become {@link ChatEvent.Thinking}, every other part becomes {@link ChatEvent.Token}.
 */
class NativeThoughtClassifierTest {

    private final NativeThoughtClassifier classifier = new NativeThoughtClassifier();

    @Test
    void thoughtAndAnswerInOneResponseGiveThinkingThenToken() {
        ChatResponse both = new ChatResponse(List.of(
                thoughtGeneration("t"), new Generation(new AssistantMessage("a"))));

        StepVerifier.create(classifier.classify(Flux.just(both)))
                .expectNext(new ChatEvent.Thinking("t"))
                .expectNext(new ChatEvent.Token("a"))
                .verifyComplete();
    }

    @Test
    void thinkingAfterTheAnswerStaysThinking() {
        StepVerifier.create(classifier.classify(Flux.just(thought("t1"), answer("a1"), thought("t2"))))
                .expectNext(new ChatEvent.Thinking("t1"))
                .expectNext(new ChatEvent.Token("a1"))
                .expectNext(new ChatEvent.Thinking("t2"))
                .verifyComplete();
    }

    @Test
    void emptyAndNullTextPartsAreSkipped() {
        ChatResponse nullText = new ChatResponse(List.of(
                new Generation(AssistantMessage.builder().content(null).build())));

        StepVerifier.create(classifier.classify(Flux.just(answer(""), nullText, thought(""))))
                .verifyComplete();
    }

    @Test
    void responseWithNoResultsGivesNothing() {
        StepVerifier.create(classifier.classify(Flux.just(new ChatResponse(List.of()))))
                .verifyComplete();
    }

    @Test
    void disabledThinkingAsksForNoThoughts() {
        ChatOptions.Builder<?> options = classifier.requestOptions(false);

        assertThat(options).isNotNull();
        ChatOptions built = options.build();
        assertThat(built).isInstanceOf(GoogleGenAiChatOptions.class);
        assertThat(((GoogleGenAiChatOptions) built).getIncludeThoughts()).isEqualTo(Boolean.FALSE);
    }

    @Test
    void enabledThinkingAddsNoRequestOptions() {
        assertThat(classifier.requestOptions(true)).isNull();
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
