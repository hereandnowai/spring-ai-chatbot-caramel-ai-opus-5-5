package ai.caramel.support.auth;

/**
 * Body of {@code POST /api/auth/login}. The password is not length-checked, so a short or wrong
 * value gets the generic {@code 401}, not a {@code 400} (contracts/auth-api.openapi.yaml).
 * {@link #toString()} masks the password (FR-024).
 */
public record LoginRequest(String email, String password) {

    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=***]";
    }
}
