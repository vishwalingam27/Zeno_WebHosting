package com.zeno.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitServiceTest {

    @Test
    void allowsRequestsUpToLimitThenRejectsWithRetryAfter() {
        long[] now = {1_000_000L};
        RateLimitService service = new RateLimitService(() -> now[0]);

        assertThat(service.tryAcquire("auth:1.2.3.4", 3).allowed()).isTrue();
        assertThat(service.tryAcquire("auth:1.2.3.4", 3).allowed()).isTrue();
        assertThat(service.tryAcquire("auth:1.2.3.4", 3).allowed()).isTrue();

        RateLimitService.Decision rejected = service.tryAcquire("auth:1.2.3.4", 3);
        assertThat(rejected.allowed()).isFalse();
        assertThat(rejected.retryAfterSeconds()).isEqualTo(60);

        now[0] += 30_000L;
        RateLimitService.Decision stillRejected = service.tryAcquire("auth:1.2.3.4", 3);
        assertThat(stillRejected.allowed()).isFalse();
        assertThat(stillRejected.retryAfterSeconds()).isEqualTo(30);
    }

    @Test
    void slidesWindowAsOldRequestsExpire() {
        long[] now = {1_000_000L};
        RateLimitService service = new RateLimitService(() -> now[0]);

        assertThat(service.tryAcquire("k", 2).allowed()).isTrue();
        now[0] += 40_000L;
        assertThat(service.tryAcquire("k", 2).allowed()).isTrue();
        assertThat(service.tryAcquire("k", 2).allowed()).isFalse();

        // First request falls out of the 60 second window.
        now[0] += 20_000L;
        assertThat(service.tryAcquire("k", 2).allowed()).isTrue();
        assertThat(service.tryAcquire("k", 2).allowed()).isFalse();
    }

    @Test
    void keepsBucketsIndependent() {
        RateLimitService service = new RateLimitService(() -> 5_000L);

        assertThat(service.tryAcquire("auth:1.1.1.1", 1).allowed()).isTrue();
        assertThat(service.tryAcquire("auth:1.1.1.1", 1).allowed()).isFalse();
        assertThat(service.tryAcquire("auth:2.2.2.2", 1).allowed()).isTrue();
        assertThat(service.tryAcquire("upload:1.1.1.1", 1).allowed()).isTrue();
    }

    @Test
    void neverReportsLessThanOneSecondRetryAfter() {
        long[] now = {1_000_000L};
        RateLimitService service = new RateLimitService(() -> now[0]);

        assertThat(service.tryAcquire("k", 1).allowed()).isTrue();
        now[0] += 59_500L;

        RateLimitService.Decision decision = service.tryAcquire("k", 1);
        assertThat(decision.allowed()).isFalse();
        assertThat(decision.retryAfterSeconds()).isEqualTo(1);
    }
}
