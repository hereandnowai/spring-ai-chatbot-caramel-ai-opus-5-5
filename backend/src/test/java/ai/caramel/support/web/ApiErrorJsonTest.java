package ai.caramel.support.web;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.auth.AuthErrorCode;
import ai.caramel.support.chat.ChatErrorCode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Research A-13: one error body for chat and auth. Chat bodies stay byte-for-byte the same
 * (SC-012), and {@code fieldErrors} appears only when there are field errors.
 */
class ApiErrorJsonTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void chatErrorKeepsTheExistingShape() throws Exception {
        JsonNode json = objectMapper.readTree(
                objectMapper.writeValueAsString(ApiError.of(ChatErrorCode.CONVERSATION_BUSY)));

        List<String> names = new ArrayList<>(json.propertyNames());
        assertThat(names).isSubsetOf("code", "message", "retryAfterSeconds");
        assertThat(json.get("code").asString()).isEqualTo("CONVERSATION_BUSY");
        assertThat(json.get("message").asString())
                .isEqualTo(ChatErrorCode.CONVERSATION_BUSY.userMessage());
    }

    @Test
    void chatErrorHasNoFieldErrorsKey() throws Exception {
        JsonNode json = objectMapper.readTree(
                objectMapper.writeValueAsString(ApiError.of(ChatErrorCode.CONVERSATION_BUSY)));

        assertThat(json.has("fieldErrors")).isFalse();
    }

    @Test
    void authErrorCarriesFieldErrors() throws Exception {
        ApiError error = ApiError.of(AuthErrorCode.WEAK_PASSWORD,
                List.of(new ApiError.FieldError("password", "Use at least 12 characters.")));

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(error));

        assertThat(json.get("code").asString()).isEqualTo("WEAK_PASSWORD");
        assertThat(json.get("fieldErrors").toString())
                .isEqualTo("[{\"field\":\"password\",\"message\":\"Use at least 12 characters.\"}]");
    }
}
