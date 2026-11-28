package ai.caramel.support.live;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.TestcontainersConfiguration;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.Resource;

/**
 * Research spike R-1 for feature 003 (specs/003-thinking-answer-bubbles/research.md): does the
 * configured model return native thought parts through the Google GenAI starter when
 * {@code includeThoughts=true}, and does the output-token limit truncate answers when it does?
 *
 * <p>It records, per probe: thought vs answer part counts, characters of each, the final finish
 * reason, and any provider error class. Only counts, finish reasons and error class names are
 * written to {@code target/eval-report/thinking-spike.txt}; no model text and no error messages
 * (Constitution II). The test fails only if no probe produced a response at all.
 *
 * <p>Skipped unless {@code GOOGLE_API_KEY} is set. Never runs in CI.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "GOOGLE_API_KEY", matches = ".+")
@Import(TestcontainersConfiguration.class)
class ThinkingSmokeIT {

    private static final String IS_THOUGHT = "isThought";
    private static final String QUESTION =
            "My requests to the inference API sometimes return HTTP 429 and sometimes time out. "
                    + "Explain the likely causes and give a short retry strategy with a code example.";
    private static final List<String> REPORT = new ArrayList<>();

    @Autowired
    ChatModel chatModel;

    @Value("classpath:prompts/support-system.st")
    Resource systemPrompt;

    @Test
    void reportsThoughtPartsAndTruncation() {
        List<Probe> probes = List.of(
                new Probe("thoughts-on max-output-tokens=1024",
                        GoogleGenAiChatOptions.builder().includeThoughts(true).maxOutputTokens(1024)),
                new Probe("thoughts-on max-output-tokens=2048",
                        GoogleGenAiChatOptions.builder().includeThoughts(true).maxOutputTokens(2048)),
                new Probe("thoughts-on thinking-budget=512 max-output-tokens=2048",
                        GoogleGenAiChatOptions.builder().includeThoughts(true).thinkingBudget(512)
                                .maxOutputTokens(2048)),
                new Probe("thoughts-off max-output-tokens=2048",
                        GoogleGenAiChatOptions.builder().includeThoughts(false).maxOutputTokens(2048)),
                new Probe("thoughts-off (repeat) max-output-tokens=2048",
                        GoogleGenAiChatOptions.builder().includeThoughts(false).maxOutputTokens(2048)),
                new Probe("thoughts-unset max-output-tokens=2048",
                        GoogleGenAiChatOptions.builder().maxOutputTokens(2048)));

        int succeeded = 0;
        for (Probe probe : probes) {
            Result result = run(probe);
            REPORT.add(result.line());
            System.out.println("[R-1] " + result.line());
            if (result.error() == null) {
                succeeded++;
            }
        }
        assertThat(succeeded).as("at least one probe returned a response").isPositive();
    }

    private Result run(Probe probe) {
        ChatClient client = ChatClient.builder(chatModel).defaultSystem(systemPrompt).build();
        Counts counts = new Counts();
        long start = System.nanoTime();
        try {
            List<ChatResponse> responses = client.prompt()
                    .user(QUESTION)
                    .options(probe.options())
                    .stream()
                    .chatResponse()
                    .doOnNext(response -> {
                        if (counts.firstPartMillis < 0) {
                            counts.firstPartMillis = (System.nanoTime() - start) / 1_000_000;
                        }
                    })
                    .collectList()
                    .block(Duration.ofSeconds(90));
            for (ChatResponse response : Objects.requireNonNull(responses)) {
                counts.responses++;
                if (response.getResults() == null) {
                    continue;
                }
                if (response.getResults().size() > 1) {
                    counts.multiGenerationResponses++;
                }
                for (Generation generation : response.getResults()) {
                    String text = generation.getOutput().getText();
                    int length = text == null ? 0 : text.length();
                    if (Boolean.TRUE.equals(generation.getOutput().getMetadata().get(IS_THOUGHT))) {
                        counts.thoughtParts++;
                        counts.thoughtChars += length;
                    } else {
                        counts.answerParts++;
                        counts.answerChars += length;
                    }
                    String reason = generation.getMetadata().getFinishReason();
                    if (reason != null && !reason.isBlank()) {
                        counts.finishReason = reason;
                    }
                }
            }
            return new Result(probe.name(), counts, null);
        } catch (RuntimeException e) {
            // Class names only: provider messages could echo request details.
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            String status = root instanceof com.google.genai.errors.ApiException api
                    ? " http=" + api.code() + " " + api.status()
                    : "";
            return new Result(probe.name(), counts, root.getClass().getSimpleName() + status);
        }
    }

    @AfterAll
    static void writeReport() throws IOException {
        Path dir = Path.of("target", "eval-report");
        Files.createDirectories(dir);
        Files.write(dir.resolve("thinking-spike.txt"), REPORT);
    }

    private record Probe(String name, GoogleGenAiChatOptions.Builder options) {}

    private static final class Counts {
        int responses;
        int multiGenerationResponses;
        int thoughtParts;
        int answerParts;
        int thoughtChars;
        int answerChars;
        long firstPartMillis = -1;
        String finishReason = "n/a";
    }

    private record Result(String name, Counts c, String error) {
        String line() {
            return "%s | responses=%d multiGen=%d thoughtParts=%d thoughtChars=%d answerParts=%d answerChars=%d firstPartMs=%d finish=%s error=%s"
                    .formatted(name, c.responses, c.multiGenerationResponses, c.thoughtParts, c.thoughtChars,
                            c.answerParts, c.answerChars, c.firstPartMillis, c.finishReason,
                            error == null ? "none" : error);
        }
    }
}
