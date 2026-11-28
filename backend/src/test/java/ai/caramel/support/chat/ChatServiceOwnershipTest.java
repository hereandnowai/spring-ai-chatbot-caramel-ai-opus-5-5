package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.caramel.support.TestSettings;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

/**
 * Research A-10: {@link ChatService} keeps memory per user and conversation, and refuses another
 * user's conversation before it touches memory or the model.
 */
class ChatServiceOwnershipTest {

    private ChatModel chatModel;
    private ChatMemory memory;
    private ChatService service;
    private final String x = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class))).thenAnswer(invocation -> Flux.just(
                new ChatResponse(List.of(new Generation(new AssistantMessage("answer"))))));
        memory = spy(MessageWindowChatMemory.builder().maxMessages(40).build());
        ChatClient client = ChatClient.builder(chatModel).build();
        service = new ChatService(client, memory, new ChatErrorMapper(),
                new ConversationRegistry(Clock.systemUTC()), new NativeThoughtClassifier(),
                TestSettings.defaults());
    }

    @Test
    void memoryIsWrittenUnderTheUserAndConversationKey() {
        completeTurn("A", x, "q");

        assertThat(texts(memory.get("A:" + x))).containsExactly("q", "answer");
        assertThat(memory.get(x)).isEmpty();
    }

    @Test
    void anotherUserIsRefusedBeforeMemoryOrTheModelIsUsed() {
        completeTurn("A", x, "q");
        clearInvocations(memory, chatModel);

        assertThatThrownBy(() -> service.stream("B", x, "q2"))
                .isInstanceOf(ConversationNotFoundException.class);

        verifyNoInteractions(memory, chatModel);
    }

    @Test
    void anotherUserCannotClearTheConversation() {
        completeTurn("A", x, "q");

        assertThatThrownBy(() -> service.clear("B", x)).isInstanceOf(ConversationNotFoundException.class);

        assertThat(texts(memory.get("A:" + x))).containsExactly("q", "answer");
    }

    @Test
    void clearingAnUnknownConversationIsNotFound() {
        assertThatThrownBy(() -> service.clear("A", UUID.randomUUID().toString()))
                .isInstanceOf(ConversationNotFoundException.class);
    }

    @Test
    void theOwnerCanClearTheConversation() {
        completeTurn("A", x, "q");

        service.clear("A", x);

        assertThat(memory.get("A:" + x)).isEmpty();
    }

    private void completeTurn(String userId, String conversationId, String message) {
        StepVerifier.create(service.stream(userId, conversationId, message))
                .expectNext(new ChatEvent.Token("answer"))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();
    }

    private static List<String> texts(List<Message> messages) {
        return messages.stream().map(Message::getText).toList();
    }
}
