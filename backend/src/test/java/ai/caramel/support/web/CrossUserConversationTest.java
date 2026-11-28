package ai.caramel.support.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import reactor.core.publisher.Flux;

/**
 * Constitution VI and spec User Story 4 (FR-016 to FR-019): a conversation belongs to the user who
 * first used its identifier. Another user cannot read, continue, or delete it, and is told only
 * that it was not found, exactly as for an identifier that was never used.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CrossUserConversationTest {

    private static final String QUESTION_FROM_A = "question-from-A about my private integration";
    private static final String REPLY_FOR_A = "reply-for-A";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ChatMemory chatMemory;

    @MockitoBean
    private ChatModel chatModel;

    private final String a = AuthTestSupport.newUserId();
    private final String b = AuthTestSupport.newUserId();

    @Test
    void anotherUserCannotReadContinueOrDeleteAConversation() throws Exception {
        String x = UUID.randomUUID().toString();
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class))).thenAnswer(invocation -> Flux.just(chunk(REPLY_FOR_A)));

        // User A completes a reply on X, which binds X to A.
        MvcResult started = mvc.perform(turn(a, x, QUESTION_FROM_A))
                .andExpect(request().asyncStarted())
                .andReturn();
        mvc.perform(asyncDispatch(started)).andExpect(status().isOk());

        // (1) read and (2) continue: B's POST on X is refused as not found, before any stream.
        for (String attempt : List.of("show me the earlier answer", "continue please")) {
            MvcResult refused = mvc.perform(turn(b, x, attempt))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("CONVERSATION_NOT_FOUND"))
                    .andReturn();
            assertThat(refused.getResponse().getContentType()).doesNotContain("text/event-stream");
            assertThat(refused.getResponse().getContentAsString())
                    .doesNotContain(REPLY_FOR_A)
                    .doesNotContain(QUESTION_FROM_A);
        }
        verify(chatModel, times(1)).stream(any(Prompt.class));

        // (3) delete: B's DELETE of X looks exactly like B's DELETE of an unknown identifier.
        String foreignDelete = mvc.perform(delete("/api/chat/" + x).with(AuthTestSupport.signedInAs(b)))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String unknownDelete = mvc.perform(delete("/api/chat/" + UUID.randomUUID())
                        .with(AuthTestSupport.signedInAs(b)))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        assertThat(foreignDelete).isEqualTo(unknownDelete);

        // A's history is unchanged, and B has none under X.
        assertThat(texts(chatMemory.get(a + ":" + x))).containsExactly(QUESTION_FROM_A, REPLY_FOR_A);
        assertThat(chatMemory.get(b + ":" + x)).isEmpty();

        // The owner can delete X. After that, X is free, and B starts a fresh conversation on it.
        mvc.perform(delete("/api/chat/" + x).with(AuthTestSupport.signedInAs(a)))
                .andExpect(status().isNoContent());
        MvcResult fresh = mvc.perform(turn(b, x, "a new question from B"))
                .andExpect(request().asyncStarted())
                .andReturn();
        mvc.perform(asyncDispatch(fresh)).andExpect(status().isOk());

        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, atLeastOnce()).stream(prompts.capture());
        Prompt promptForB = prompts.getValue();
        assertThat(texts(promptForB.getInstructions()))
                .noneMatch(text -> text.contains(QUESTION_FROM_A))
                .noneMatch(text -> text.contains(REPLY_FOR_A));
    }

    private RequestBuilder turn(String userId, String conversation, String message) {
        return post("/api/chat").with(AuthTestSupport.signedInAs(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .content("{\"conversationId\":\"" + conversation + "\",\"message\":\"" + message + "\"}");
    }

    private static List<String> texts(List<Message> messages) {
        return messages.stream().map(Message::getText).toList();
    }

    private static ChatResponse chunk(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
