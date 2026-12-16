package com.zeno.security;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * In-memory sliding-window rate limiter.
 *
 * <p>For every key (for example {@code auth:127.0.0.1}) it remembers the
 * timestamps of accepted requests within the last minute. A request is allowed
 * while fewer than {@code limitPerMinute} timestamps fall inside the window.
 * Old timestamps are evicted lazily, so the memory footprint stays bounded.</p>
 */
public class RateLimitService {

    private static final long WINDOW_MILLIS = 60_000L;
    private static final int PURGE_THRESHOLD = 10_000;

    private final ConcurrentHashMap<String, Deque<Long>> requestLog = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    public RateLimitService() {
        this(System::currentTimeMillis);
    }

    /**
     * Package-private constructor used by tests to control time.
     */
    RateLimitService(LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * Records one request for {@code key} if it fits within the limit.
     *
     * @param key            bucket identifier (rule group + client IP)
     * @param limitPerMinute maximum accepted requests in any 60 second window
     * @return whether the request is allowed and, if not, when to retry
     */
    public Decision tryAcquire(String key, int limitPerMinute) {
        long now = clock.getAsLong();
        if (requestLog.size() > PURGE_THRESHOLD) {
            purgeEmptyBuckets(now);
        }
        Deque<Long> timestamps = requestLog.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            evictExpired(timestamps, now);
            if (timestamps.size() >= limitPerMinute) {
                long oldest = timestamps.peekFirst();
                long retryAfterMillis = Math.max(1_000L, oldest + WINDOW_MILLIS - now);
                return new Decision(false, (retryAfterMillis + 999L) / 1_000L);
            }
            timestamps.addLast(now);
            return new Decision(true, 0L);
        }
    }

    private void evictExpired(Deque<Long> timestamps, long now) {
        long cutoff = now - WINDOW_MILLIS;
        while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
            timestamps.pollFirst();
        }
    }

    private void purgeEmptyBuckets(long now) {
        requestLog.forEach((key, timestamps) -> {
            synchronized (timestamps) {
                evictExpired(timestamps, now);
                if (timestamps.isEmpty()) {
                    requestLog.remove(key, timestamps);
                }
            }
        });
    }

    /**
     * Result of a rate-limit check.
     *
     * @param allowed           {@code true} when the request may proceed
     * @param retryAfterSeconds seconds to wait before retrying (0 when allowed)
     */
    public record Decision(boolean allowed, long retryAfterSeconds) {
    }
}
