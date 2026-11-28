package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Constitution VI test (US1 scenario 5): a password is stored only as a salted Argon2id hash. No
 * column holds the password, and no response returns it or the hash column.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PasswordStorageTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void passwordsAreStoredOnlyAsDistinctArgon2idHashes() throws Exception {
        String first = AuthTestSupport.uniqueEmail();
        String second = AuthTestSupport.uniqueEmail();

        String firstBody = register(first);
        String secondBody = register(second);

        Map<String, Object> firstRow = row(first);
        Map<String, Object> secondRow = row(second);

        String firstHash = (String) firstRow.get("password_hash");
        String secondHash = (String) secondRow.get("password_hash");
        assertThat(firstHash).startsWith("{argon2@SpringSecurity_v5_8}$argon2id$");
        assertThat(secondHash).startsWith("{argon2@SpringSecurity_v5_8}$argon2id$");
        assertThat(firstHash).isNotEqualTo(secondHash);

        for (Map<String, Object> row : new Map[] {firstRow, secondRow}) {
            row.values().forEach(value ->
                    assertThat(String.valueOf(value)).doesNotContain(PASSWORD));
        }
        for (String body : new String[] {firstBody, secondBody}) {
            assertThat(body).doesNotContain(PASSWORD).doesNotContain("password_hash");
        }
    }

    private String register(String email) throws Exception {
        return mvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(AuthTestSupport.randomClientAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    private Map<String, Object> row(String email) {
        return jdbc.sql("select * from users where lower(email) = lower(:e)")
                .param("e", email)
                .query().singleRow();
    }
}
