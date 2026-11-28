package ai.caramel.support.auth;

/**
 * Body of {@code POST /api/auth/register}. Validation happens in {@link AuthService}, so the error
 * codes and field messages stay in one place. {@link #toString()} masks the password (FR-024).
 */
public record RegisterRequest(String email, String password) {

    @Override
    public String toString() {
        return "RegisterRequest[email=" + email + ", password=***]";
    }
}
