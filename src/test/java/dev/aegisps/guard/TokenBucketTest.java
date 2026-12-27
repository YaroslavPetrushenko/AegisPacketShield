package dev.aegisps.guard;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenBucketTest {
    private static final long MS = TimeUnit.MILLISECONDS.toNanos(1);

    @Test
    void allowsBurstThenRefillsAtConfiguredRate() {
        long[] clock = {0L};
        TokenBucket bucket = new TokenBucket(2.0, 3.0, () -> clock[0]);

        assertTrue(bucket.tryAcquire());
        assertTrue(bucket.tryAcquire());
        assertTrue(bucket.tryAcquire());
        assertFalse(bucket.tryAcquire(), "burst of three must not allow a fourth immediate permit");

        clock[0] = 500 * MS;
        assertTrue(bucket.tryAcquire(), "one token refills after 0.5 s at 2 permits/s");
        assertFalse(bucket.tryAcquire(), "no second token is available yet");

        clock[0] = 750 * MS;
        assertFalse(bucket.tryAcquire());
        clock[0] = 1_000 * MS;
        assertTrue(bucket.tryAcquire());
    }

    @Test
    void supportsMultiPermitRequestsForByteBudgets() {
        long[] clock = {0L};
        TokenBucket bucket = new TokenBucket(100.0, 500.0, () -> clock[0]);

        assertTrue(bucket.tryAcquire(200));
        assertTrue(bucket.tryAcquire(200));
        assertFalse(bucket.tryAcquire(200), "600 bytes exceed the 500 byte burst");
        clock[0] = 1_000 * MS;
        assertTrue(bucket.tryAcquire(200));
        assertFalse(bucket.tryAcquire(2_000), "a single request above capacity is always denied");
    }

    @Test
    void fractionalRatesAndSingleTokenBurstAreSupported() {
        long[] clock = {0L};
        TokenBucket bucket = new TokenBucket(0.5, 1.0, () -> clock[0]);
        assertTrue(bucket.tryAcquire());
        assertFalse(bucket.tryAcquire());
        clock[0] = 1_000 * MS;
        assertFalse(bucket.tryAcquire());
        clock[0] = 2_000 * MS;
        assertTrue(bucket.tryAcquire());
    }

    @Test
    void clockFarInThePastOrFutureDoesNotBreakTheBucket() {
        long[] clock = {-5_000_000_000L};
        TokenBucket bucket = new TokenBucket(10.0, 2.0, () -> clock[0]);
        assertTrue(bucket.tryAcquire());
        assertTrue(bucket.tryAcquire());
        assertFalse(bucket.tryAcquire());
        clock[0] = 5_000_000_000L;
        assertTrue(bucket.tryAcquire());
    }

    @Test
    void rejectsInvalidConfigurationAndPermitCounts() {
        assertThrows(IllegalArgumentException.class, () -> new TokenBucket(0, 1, System::nanoTime));
        assertThrows(IllegalArgumentException.class, () -> new TokenBucket(Double.NaN, 1, System::nanoTime));
        assertThrows(IllegalArgumentException.class, () -> new TokenBucket(1, 0.5, System::nanoTime));
        TokenBucket bucket = new TokenBucket(1, 1, System::nanoTime);
        assertThrows(IllegalArgumentException.class, () -> bucket.tryAcquire(0));
        assertThrows(IllegalArgumentException.class, () -> bucket.tryAcquire(-1));
    }

    @Test
    void concurrentCallersNeverExceedBurst() throws InterruptedException {
        long[] clock = {0L};
        TokenBucket bucket = new TokenBucket(1.0, 100.0, () -> clock[0]);
        int threads = 8;
        int perThread = 50;
        java.util.concurrent.atomic.AtomicInteger granted = new java.util.concurrent.atomic.AtomicInteger();
        Thread[] workers = new Thread[threads];
        for (int i = 0; i < threads; i++) {
            workers[i] = new Thread(() -> {
                for (int j = 0; j < perThread; j++) {
                    if (bucket.tryAcquire()) {
                        granted.incrementAndGet();
                    }
                }
            });
            workers[i].start();
        }
        for (Thread worker : workers) {
            worker.join();
        }
        assertEquals(100, granted.get());
    }
}
