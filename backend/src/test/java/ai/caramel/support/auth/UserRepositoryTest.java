package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.caramel.support.TestcontainersConfiguration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Data model, User queries: insert, case-insensitive lookup by email, lookup by ID. */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@Import(TestcontainersConfiguration.class)
class UserRepositoryTest {

    private static final String HASH = "{argon2@SpringSecurity_v5_8}$argon2id$not-a-real-hash";

    @Autowired
    private UserRepository users;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void findByEmailIgnoresLetterCase() {
        UUID id = UUID.randomUUID();
        String email = "u-" + UUID.randomUUID() + "@example.com";

        users.insert(id, email, HASH);

        assertThat(users.findByEmail(email.toUpperCase()))
                .isEqualTo(Optional.of(new UserRecord(id, email, HASH)));
    }

    @Test
    void findByIdReturnsTheSameRecord() {
        UUID id = UUID.randomUUID();
        String email = "u-" + UUID.randomUUID() + "@example.com";

        users.insert(id, email, HASH);

        assertThat(users.findById(id)).isEqualTo(Optional.of(new UserRecord(id, email, HASH)));
    }

    @Test
    void findByEmailForAnUnknownAddressIsEmpty() {
        assertThat(users.findByEmail("nobody-" + UUID.randomUUID() + "@example.com")).isEmpty();
    }

    @Test
    void aSecondRowWithTheSameLowercaseEmailIsRefused() {
        String email = "u-" + UUID.randomUUID() + "@example.com";
        users.insert(UUID.randomUUID(), email, HASH);

        assertThatThrownBy(() -> users.insert(UUID.randomUUID(), email.toUpperCase(), HASH))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void toStringDoesNotContainTheHash() {
        UserRecord record = new UserRecord(UUID.randomUUID(), "u-x@example.com", HASH);

        assertThat(record.toString()).doesNotContain(HASH).doesNotContain("argon2");
    }
}
