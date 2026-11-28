package ai.caramel.support.auth;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The account store (data-model.md, User queries), on PostgreSQL through {@link JdbcClient}.
 * Rows are never logged, because they hold the password hash (FR-005).
 */
@Repository
public class UserRepository {

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Inserts one account. Throws {@code DuplicateKeyException} if the email is taken. */
    public void insert(UUID id, String email, String passwordHash) {
        jdbc.sql("insert into users (id, email, password_hash) values (:id, :email, :hash)")
                .param("id", id)
                .param("email", email)
                .param("hash", passwordHash)
                .update();
    }

    /** Finds an account by email, ignoring letter case. */
    public Optional<UserRecord> findByEmail(String email) {
        return jdbc.sql("select id, email, password_hash from users where lower(email) = lower(:email)")
                .param("email", email)
                .query(UserRepository::toRecord)
                .optional();
    }

    public Optional<UserRecord> findById(UUID id) {
        return jdbc.sql("select id, email, password_hash from users where id = :id")
                .param("id", id)
                .query(UserRepository::toRecord)
                .optional();
    }

    private static UserRecord toRecord(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new UserRecord(
                rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("password_hash"));
    }
}
