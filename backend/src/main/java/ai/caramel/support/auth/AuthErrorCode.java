package ai.caramel.support.auth;

/**
 * Error codes for the auth endpoints and the security filter chain (research A-13). Each one has
 * a fixed HTTP status and a fixed, user-safe message. No message says whether an email address is
 * registered (FR-006, FR-008).
 */
public enum AuthErrorCode {

    UNAUTHENTICATED(401, "Your session has expired. Please sign in again."),
    INVALID_CREDENTIALS(401, "Email or password is incorrect"),
    EMAIL_UNAVAILABLE(409,
            "We couldn't create an account with this email. Try signing in instead, or contact"
                    + " support if you've forgotten your password."),
    WEAK_PASSWORD(400, "Choose a different password."),
    INVALID_REQUEST(400, "Check the highlighted fields and try again."),
    RATE_LIMITED(429, "Too many attempts. Please wait and try again."),
    CSRF_INVALID(403, "Something went wrong with your request. Please try again."),
    SERVICE_UNAVAILABLE(503, "The service is temporarily unavailable. Please try again shortly."),
    INTERNAL_ERROR(500, "Something went wrong. Please try again.");

    private final int status;
    private final String userMessage;

    AuthErrorCode(int status, String userMessage) {
        this.status = status;
        this.userMessage = userMessage;
    }

    public int status() {
        return status;
    }

    public String userMessage() {
        return userMessage;
    }
}
