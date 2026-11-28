package ai.caramel.support.web;

import ai.caramel.support.auth.AuthErrorCode;
import ai.caramel.support.chat.ChatErrorCode;
import ai.caramel.support.chat.ChatFailure;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * JSON error body for failures that happen before a stream starts (contracts/chat-api.openapi.yaml
 * and specs/002-user-auth/contracts). {@code code} is the name of a {@link ChatErrorCode} or an
 * {@link AuthErrorCode}. {@code retryAfterSeconds} is set only for {@code RATE_LIMITED}.
 * {@code fieldErrors} is used only by the auth endpoints and is omitted when empty, so chat error
 * bodies keep their 001 shape (research A-13, SC-012).
 */
public record ApiError(
        String code,
        String message,
        Integer retryAfterSeconds,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldError> fieldErrors) {

    /** One invalid request field and a fixed, user-safe message for it. */
    public record FieldError(String field, String message) {
    }

    public static ApiError of(ChatErrorCode code) {
        return new ApiError(code.name(), code.userMessage(), null, List.of());
    }

    public static ApiError from(ChatFailure failure) {
        return new ApiError(failure.code().name(), failure.message(), failure.retryAfterSeconds(),
                List.of());
    }

    public static ApiError of(AuthErrorCode code) {
        return of(code, List.of());
    }

    public static ApiError of(AuthErrorCode code, List<FieldError> fieldErrors) {
        return new ApiError(code.name(), code.userMessage(), null, List.copyOf(fieldErrors));
    }

    public static ApiError rateLimited(AuthErrorCode code, int retryAfterSeconds) {
        return new ApiError(code.name(), code.userMessage(), retryAfterSeconds, List.of());
    }
}
