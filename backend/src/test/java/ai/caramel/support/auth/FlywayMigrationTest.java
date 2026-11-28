package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.caramel.support.TestcontainersConfiguration;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Data model, User: {@code V1__create_users.sql} creates the {@code users} table and the unique
 * index on {@code lower(email)}, so two addresses that differ only in letter case are one account.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@Import(TestcontainersConfiguration.class)
class FlywayMigrationTest {

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void usersTableHasTheDataModelColumns() {
        Map<String, Map<String, Object>> columns = jdbc.sql("""
                        select column_name, data_type, character_maximum_length, is_nullable,
                               column_default
                        from information_schema.columns
                        where table_schema = current_schema() and table_name = 'users'
                        """)
                .query()
                .listOfRows()
                .stream()
                .collect(Collectors.toMap(row -> (String) row.get("column_name"), Function.identity()));

        assertThat(columns).containsOnlyKeys("id", "email", "password_hash", "created_at");

        assertThat(columns.get("id").get("data_type")).isEqualTo("uuid");

        Map<String, Object> email = columns.get("email");
        assertThat(email.get("data_type")).isEqualTo("character varying");
        assertThat(((Number) email.get("character_maximum_length")).intValue()).isEqualTo(254);
        assertThat(email.get("is_nullable")).isEqualTo("NO");

        Map<String, Object> hash = columns.get("password_hash");
        assertThat(hash.get("data_type")).isEqualTo("text");
        assertThat(hash.get("is_nullable")).isEqualTo("NO");

        Map<String, Object> createdAt = columns.get("created_at");
        assertThat(createdAt.get("data_type")).isEqualTo("timestamp with time zone");
        assertThat(createdAt.get("is_nullable")).isEqualTo("NO");
        assertThat((String) createdAt.get("column_default")).contains("now()");
    }

    @Test
    void emailHasAUniqueIndexOnLowerEmail() {
        String indexdef = jdbc.sql("""
                        select indexdef from pg_indexes
                        where schemaname = current_schema() and tablename = 'users'
                          and indexname = 'users_email_lower_key'
                        """)
                .query(String.class)
                .optional()
                .orElseThrow(() -> new AssertionError("index users_email_lower_key is missing"));

        assertThat(indexdef).startsWith("CREATE UNIQUE INDEX").contains("lower((email)");
    }

    @Test
    void emailsThatDifferOnlyInCaseAreTheSameAccount() {
        String uuid = UUID.randomUUID().toString();
        String mixedCase = "Case-" + uuid + "@Example.com";

        insert(UUID.randomUUID(), mixedCase);

        assertThatThrownBy(() -> insert(UUID.randomUUID(), mixedCase.toLowerCase()))
                .isInstanceOf(DuplicateKeyException.class);
    }

    private void insert(UUID id, String email) {
        jdbc.sql("insert into users (id, email, password_hash) values (:id, :email, :hash)")
                .param("id", id)
                .param("email", email)
                .param("hash", "not-a-real-hash")
                .update();
    }
}
