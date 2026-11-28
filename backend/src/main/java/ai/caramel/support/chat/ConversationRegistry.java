package ai.caramel.support.chat;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;

/**
 * Per-conversation bookkeeping held in process memory (data-model.md, Conversation): the owner,
 * last activity, whether a turn is in flight, and how to cancel that turn.
 *
 * <p>This does not store messages. Messages live in Spring AI chat memory. The registry only
 * decides whether a new turn may start and when a conversation is idle.
 */
@Component
public class ConversationRegistry {

    private final Clock clock;
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    public ConversationRegistry(Clock clock) {
        this.clock = clock;
    }

    /**
     * Marks a turn as in flight for this user. The first accepted turn binds an unknown
     * conversation to the user atomically (research A-10). Returns {@code false} if a turn is
     * already in flight for this conversation, in which case the caller must reject the request
     * with CONVERSATION_BUSY.
     *
     * @throws ConversationNotFoundException if the conversation belongs to another user. This is
     *     checked before the busy check, and leaves the entry unchanged.
     */
    public boolean tryBeginTurn(String userId, String conversationId) {
        Entry entry = entries.computeIfAbsent(conversationId, id -> new Entry(userId, clock.instant()));
        if (!entry.ownerUserId.equals(userId)) {
            throw new ConversationNotFoundException();
        }
        if (!entry.inFlight.compareAndSet(false, true)) {
            return false;
        }
        entry.lastActivityAt = clock.instant();
        return true;
    }

    /** Clears the in-flight flag when a turn completes, fails, or is cancelled. */
    public void endTurn(String conversationId) {
        Entry entry = entries.get(conversationId);
        if (entry != null) {
            entry.turn = null;
            entry.lastActivityAt = clock.instant();
            entry.inFlight.set(false);
        }
    }

    /** Records the cancel handle for the in-flight turn, so New chat can stop it. */
    public void attachTurn(String conversationId, Disposable turn) {
        Entry entry = entries.get(conversationId);
        if (entry != null) {
            entry.turn = turn;
        }
    }

    /**
     * Runs a turn's memory write only while that turn is still in flight for a registered
     * conversation, under the same lock that {@link #remove} takes (research R-6, spec FR-026).
     * If New chat removed the conversation first, the write is skipped. If the write runs first,
     * {@code remove} waits for it, and the caller's memory clear then wipes it.
     *
     * @return {@code true} if the write ran
     */
    public boolean commitTurn(String conversationId, Runnable write) {
        Entry entry = entries.get(conversationId);
        if (entry == null) {
            return false;
        }
        synchronized (entry) {
            if (entries.get(conversationId) != entry || !entry.inFlight.get()) {
                return false;
            }
            write.run();
            return true;
        }
    }

    /**
     * Cancels any in-flight turn and forgets the conversation, if it belongs to this user. Waits
     * for a running {@link #commitTurn} write on the same conversation to finish first.
     *
     * @return {@code true} if the conversation was removed; {@code false} if it is unknown or
     *     belongs to another user, in which case nothing changes
     */
    public boolean remove(String userId, String conversationId) {
        Entry entry = entries.get(conversationId);
        if (entry == null || !entry.ownerUserId.equals(userId)) {
            return false;
        }
        boolean removed;
        synchronized (entry) {
            removed = entries.remove(conversationId, entry);
        }
        if (entry.turn != null) {
            entry.turn.dispose();
        }
        return removed;
    }

    /** Conversations with no turn in flight whose last activity is before the cutoff. */
    public List<IdleConversation> idleBefore(Instant cutoff) {
        List<IdleConversation> idle = new ArrayList<>();
        entries.forEach((id, entry) -> {
            if (!entry.inFlight.get() && entry.lastActivityAt.isBefore(cutoff)) {
                idle.add(new IdleConversation(entry.ownerUserId, id));
            }
        });
        return idle;
    }

    /** An idle conversation and its owner, so the expiry task can clear the right memory key. */
    public record IdleConversation(String ownerUserId, String conversationId) {
    }

    /** Whether any conversation is tracked under this id. Used by tests and cleanup. */
    public boolean isTracked(String conversationId) {
        return entries.containsKey(conversationId);
    }

    private static final class Entry {
        final String ownerUserId;
        final AtomicBoolean inFlight = new AtomicBoolean(false);
        volatile Instant lastActivityAt;
        volatile Disposable turn;

        Entry(String ownerUserId, Instant createdAt) {
            this.ownerUserId = ownerUserId;
            this.lastActivityAt = createdAt;
        }
    }
}
