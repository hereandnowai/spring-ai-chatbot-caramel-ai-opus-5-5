package ai.caramel.support.auth;

import java.util.UUID;

/**
 * One row of the {@code users} table (data-model.md, User). {@link #toString()} leaves out the
 * password hash, so a stray log statement can never print it (FR-005).
 */
public record UserRecord(UUID id, String email, String passwordHash) {

    @Override
    public String toString() {
        return "UserRecord[id=" + id + ", email=" + email + "]";
    }
}
