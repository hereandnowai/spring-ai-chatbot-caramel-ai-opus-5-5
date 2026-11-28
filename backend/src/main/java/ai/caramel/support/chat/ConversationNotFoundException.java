package ai.caramel.support.chat;

/**
 * Thrown synchronously when a user asks for a conversation that is unknown or belongs to someone
 * else (research A-10). Both cases look the same to the caller. The message never contains the
 * conversation identifier or a user ID.
 */
public class ConversationNotFoundException extends RuntimeException {

    public ConversationNotFoundException() {
        super("conversation not found", null, false, false);
    }
}
