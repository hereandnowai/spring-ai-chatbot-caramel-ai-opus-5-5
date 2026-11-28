package ai.caramel.support.auth;

import java.io.Serializable;
import java.security.Principal;
import java.util.UUID;

/**
 * The principal kept in the session (data-model.md, Authenticated user). It holds no password
 * hash. {@link #getName()} is the user ID, so the web layer can read it through the plain servlet
 * {@link Principal} and pass it to the chat service as a string (research A-14).
 */
public record AuthenticatedUser(UUID id, String email) implements Principal, Serializable {

    @Override
    public String getName() {
        return id.toString();
    }
}
