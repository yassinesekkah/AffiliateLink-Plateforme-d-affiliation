package com.affiliatelink.affiliate.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class PostbackRateLimiterTest {

    @Test
    void quotaReopensOnlyWhenTheOldestRequestLeavesTheWindow() {
        var time = new AtomicLong();
        var limiter = new PostbackRateLimiter(2, time::get);
        assertThat(limiter.tryAcquire(1L).allowed()).isTrue();
        time.set(Duration.ofMillis(10_400).toNanos());
        assertThat(limiter.tryAcquire(1L).allowed()).isTrue();

        assertThat(limiter.tryAcquire(1L)).isEqualTo(new PostbackRateLimiter.Decision(false, 50));
        time.set(Duration.ofMinutes(1).toNanos());
        assertThat(limiter.tryAcquire(1L).allowed()).isTrue();
        assertThat(limiter.tryAcquire(1L)).isEqualTo(new PostbackRateLimiter.Decision(false, 11));
    }

    @Test
    void concurrentRequestsCannotBothTakeTheLastAvailablePlace() throws Exception {
        var limiter = new PostbackRateLimiter(1, () -> 0L);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> {
                start.await();
                return limiter.tryAcquire(1L).allowed();
            });
            var second = executor.submit(() -> {
                start.await();
                return limiter.tryAcquire(1L).allowed();
            });
            start.countDown();
            assertThat(List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        } finally {
            executor.shutdownNow();
        }
    }
}
