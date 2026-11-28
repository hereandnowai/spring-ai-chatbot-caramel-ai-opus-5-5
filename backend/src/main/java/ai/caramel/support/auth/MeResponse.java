package ai.caramel.support.auth;

/** The signed-in user as the API returns it: the ID and the email, never a hash or a session value. */
public record MeResponse(String id, String email) {

    public static MeResponse of(AuthenticatedUser user) {
        return new MeResponse(user.id().toString(), user.email());
    }
}
