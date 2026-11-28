package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Research A-14 and Constitution V: the chat layer receives the user ID as a plain string and
 * never depends on Spring Security.
 */
class ChatLayerHasNoSecurityImportsTest {

    private static final Path CHAT_SOURCES = Path.of("src/main/java/ai/caramel/support/chat");

    @Test
    void noChatSourceImportsSpringSecurity() throws IOException {
        assertThat(CHAT_SOURCES).isDirectory();
        List<Path> offenders;
        try (Stream<Path> files = Files.walk(CHAT_SOURCES)) {
            offenders = files
                    .filter(file -> file.toString().endsWith(".java"))
                    .filter(ChatLayerHasNoSecurityImportsTest::importsSpringSecurity)
                    .toList();
        }
        assertThat(offenders).as("chat sources importing org.springframework.security").isEmpty();
    }

    private static boolean importsSpringSecurity(Path file) {
        try {
            return Files.readString(file).contains("import org.springframework.security");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
