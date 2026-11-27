package ai.caramel.support.config;

import ai.caramel.support.chat.NativeThoughtClassifier;
import ai.caramel.support.chat.ReplyPartClassifier;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

/**
 * The single support {@link ChatClient}, with persona and guardrails from the system prompt file,
 * and the {@link ReplyPartClassifier} chosen by {@code support.reply.thinking.mode}. Persona changes
 * belong in {@code prompts/support-system.st}, never in the UI (Constitution III).
 *
 * <p>There is no memory advisor. {@code ChatService} reads the conversation history and writes
 * memory itself after a completed reply, so thinking never reaches memory (research R-3).
 */
@Configuration(proxyBeanMethods = false)
class ChatClientConfig {

    @Bean
    ChatClient supportChatClient(
            ChatClient.Builder builder,
            SupportProperties properties,
            @Value("classpath:prompts/support-system.st") Resource systemPrompt) {
        // In native mode the system prompt is used unchanged.
        return builder
                .defaultSystem(systemPrompt)
                .build();
    }

    @Bean
    ReplyPartClassifier replyPartClassifier(SupportProperties properties) {
        return switch (properties.reply().thinking().mode()) {
            case NATIVE -> new NativeThoughtClassifier();
            case TAGS -> throw new IllegalStateException(
                    "support.reply.thinking.mode=tags is not built (tasks T017-T021 were skipped)");
        };
    }
}
