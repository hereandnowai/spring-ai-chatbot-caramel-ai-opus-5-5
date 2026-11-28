package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.caramel.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Data model, Conversation ownership binding (research A-10): the first accepted turn binds an
 * identifier to its user, and every other user is told the conversation was not found.
 */
class ConversationRegistryOwnerTest {

    private MutableClock clock;
    private ConversationRegistry registry;
    private final String x = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-11-28T10:00:00Z"));
        registry = new ConversationRegistry(clock);
    }

    @Test
    void firstTurnBindsTheConversationToItsUser() {
        assertThat(registry.tryBeginTurn("A", x)).isTrue();
        registry.endTurn(x);
        clock.advance(Duration.ofMinutes(1));

        assertThat(registry.idleBefore(clock.instant()))
                .containsExactly(new ConversationRegistry.IdleConversation("A", x));
    }

    @Test
    void anotherUserIsToldNotFoundAndTheEntryIsUnchanged() {
        registry.tryBeginTurn("A", x);
        registry.endTurn(x);
        Instant lastActivity = clock.instant();
        clock.advance(Duration.ofMinutes(1));

        assertThatThrownBy(() -> registry.tryBeginTurn("B", x))
                .isInstanceOf(ConversationNotFoundException.class);

        assertThat(registry.isTracked(x)).isTrue();
        // B's attempt did not touch the last-activity time or the owner.
        assertThat(registry.idleBefore(lastActivity.plusMillis(1)))
                .containsExactly(new ConversationRegistry.IdleConversation("A", x));
        // And it did not leave a turn in flight: A can still start one.
        assertThat(registry.tryBeginTurn("A", x)).isTrue();
    }

    @Test
    void ownershipIsCheckedBeforeBusy() {
        assertThat(registry.tryBeginTurn("A", x)).isTrue();

        assertThat(registry.tryBeginTurn("A", x)).isFalse();
        assertThatThrownBy(() -> registry.tryBeginTurn("B", x))
                .isInstanceOf(ConversationNotFoundException.class);
    }

    @Test
    void anotherUserCannotRemoveTheConversation() {
        registry.tryBeginTurn("A", x);
        registry.endTurn(x);

        assertThat(registry.remove("B", x)).isFalse();
        assertThat(registry.isTracked(x)).isTrue();
    }

    @Test
    void ownerRemovalFreesTheIdentifier() {
        registry.tryBeginTurn("A", x);
        registry.endTurn(x);

        assertThat(registry.remove("A", x)).isTrue();
        assertThat(registry.isTracked(x)).isFalse();

        assertThat(registry.tryBeginTurn("B", x)).isTrue();
        registry.endTurn(x);
        clock.advance(Duration.ofMinutes(1));
        assertThat(registry.idleBefore(clock.instant()))
                .containsExactly(new ConversationRegistry.IdleConversation("B", x));
    }

    @Test
    void removingAnUnknownConversationReturnsFalse() {
        assertThat(registry.remove("A", UUID.randomUUID().toString())).isFalse();
    }

    @Test
    void racingUsersProduceExactlyOneOwner() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 200; round++) {
                String id = UUID.randomUUID().toString();
                CountDownLatch start = new CountDownLatch(1);
                Future<Boolean> first = pool.submit(() -> attempt(start, "A", id));
                Future<Boolean> second = pool.submit(() -> attempt(start, "B", id));
                start.countDown();
                boolean aWon = first.get(5, TimeUnit.SECONDS);
                boolean bWon = second.get(5, TimeUnit.SECONDS);

                assertThat(aWon ^ bWon).as("exactly one owner in round %d", round).isTrue();
                registry.endTurn(id);
                clock.advance(Duration.ofSeconds(1));
                assertThat(registry.idleBefore(clock.instant()))
                        .contains(new ConversationRegistry.IdleConversation(aWon ? "A" : "B", id));
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** Returns {@code true} if this user's turn was accepted, {@code false} if it was refused. */
    private boolean attempt(CountDownLatch start, String userId, String id) throws InterruptedException {
        start.await();
        try {
            return registry.tryBeginTurn(userId, id);
        } catch (ConversationNotFoundException notFound) {
            return false;
        }
    }
}
