package ai.caramel.support.auth;

import ai.caramel.support.web.ApiError;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Error bodies for {@link AuthController} only (research A-13). Every body is an {@link ApiError}
 * with a fixed message. No handler logs a request body, a password, or an exception message.
 */
@RestControllerAdvice(assignableTypes = AuthController.class)
public class AuthExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(AuthExceptionHandler.class);

    @ExceptionHandler(AuthException.class)
    ResponseEntity<ApiError> handleAuth(AuthException e) {
        AuthErrorCode code = e.code();
        ResponseEntity.BodyBuilder response = ResponseEntity.status(code.status());
        if (e.retryAfterSeconds() != null) {
            response.header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfterSeconds()));
            return response.body(ApiError.rateLimited(code, e.retryAfterSeconds()));
        }
        return response.body(ApiError.of(code, e.fieldErrors()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class})
    ResponseEntity<ApiError> handleUnreadable(Exception e) {
        return body(AuthErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(DataAccessResourceFailureException.class)
    ResponseEntity<ApiError> handleDatabaseDown(DataAccessResourceFailureException e) {
        return body(AuthErrorCode.SERVICE_UNAVAILABLE);
    }

    /** Security decisions belong to the filter chain, so they are passed on, never turned into 500. */
    @ExceptionHandler({AuthenticationException.class, AccessDeniedException.class})
    void rethrowSecurity(RuntimeException e) {
        throw e;
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> handleUnexpected(Exception e) {
        log.error("auth request failed: {}", e.getClass().getName());
        return body(AuthErrorCode.INTERNAL_ERROR);
    }

    private static ResponseEntity<ApiError> body(AuthErrorCode code) {
        return ResponseEntity.status(code.status()).body(ApiError.of(code, List.of()));
    }
}
