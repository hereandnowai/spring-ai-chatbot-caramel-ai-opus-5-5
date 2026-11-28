package ai.caramel.support.auth;

import ai.caramel.support.web.ApiError;
import java.util.List;

/**
 * An expected auth failure with a fixed code (research A-13). {@code AuthExceptionHandler} turns
 * it into the code's status and an {@link ApiError}. The exception message is the code name only,
 * never user input, so logging it cannot leak an email address or a password.
 */
public class AuthException extends RuntimeException {

    private final AuthErrorCode code;
    private final List<ApiError.FieldError> fieldErrors;
    private final Integer retryAfterSeconds;

    private AuthException(AuthErrorCode code, List<ApiError.FieldError> fieldErrors,
                          Integer retryAfterSeconds) {
        super(code.name(), null, false, false);
        this.code = code;
        this.fieldErrors = List.copyOf(fieldErrors);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public static AuthException of(AuthErrorCode code) {
        return new AuthException(code, List.of(), null);
    }

    public static AuthException field(AuthErrorCode code, String field, String message) {
        return new AuthException(code, List.of(new ApiError.FieldError(field, message)), null);
    }

    public static AuthException rateLimited(int seconds) {
        return new AuthException(AuthErrorCode.RATE_LIMITED, List.of(), seconds);
    }

    public AuthErrorCode code() {
        return code;
    }

    public List<ApiError.FieldError> fieldErrors() {
        return fieldErrors;
    }

    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
