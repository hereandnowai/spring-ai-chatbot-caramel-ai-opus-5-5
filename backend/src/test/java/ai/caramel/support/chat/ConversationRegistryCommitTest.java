package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The memory commit guard (research R-6, spec FR-026): a turn's memory write runs only while the
 * turn is still in flight, and New chat ({@code remove}) cannot interleave with a running write.
 */
class ConversationRegistryCommitTest {

    private ConversationRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new ConversationRegistry(Clock.systemUTC());
    }

    @Test
    void runsTheWriteWhileTheTurnIsInFlight() {
        registry.tryBeginTurn("u", "c");
        AtomicBoolean ran = new AtomicBoolean(false);

        boolean committed = registry.commitTurn("c", () -> ran.set(true));

        assertThat(committed).isTrue();
        assertThat(ran).isTrue();
    }

    @Test
    void skipsTheWriteAfterRemove() {
        registry.tryBeginTurn("u", "c");
        registry.remove("u", "c");
        AtomicBoolean ran = new AtomicBoolean(false);

        boolean committed = registry.commitTurn("c", () -> ran.set(true));

        assertThat(committed).isFalse();
        assertThat(ran).isFalse();
    }

    @Test
    void skipsTheWriteForAnUnknownConversation() {
        AtomicBoolean ran = new AtomicBoolean(false);

        boolean committed = registry.commitTurn("unknown", () -> ran.set(true));

        assertThat(committed).isFalse();
        assertThat(ran).isFalse();
    }

    @Test
    void removeWaitsForARunningCommit() throws InterruptedException {
        registry.tryBeginTurn("u", "c");
        CountDownLatch writeStarted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread committer = new Thread(() -> registry.commitTurn("c", () -> {
            writeStarted.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        committer.start();
        assertThat(writeStarted.await(2, TimeUnit.SECONDS)).isTrue();

        Thread remover = new Thread(() -> registry.remove("u", "c"));
        remover.start();
        remover.join(200);
        assertThat(remover.isAlive()).as("remove must wait for the running commit").isTrue();

        release.countDown();
        remover.join(2000);
        committer.join(2000);
        assertThat(remover.isAlive()).isFalse();
        assertThat(registry.isTracked("c")).isFalse();
    }
}
