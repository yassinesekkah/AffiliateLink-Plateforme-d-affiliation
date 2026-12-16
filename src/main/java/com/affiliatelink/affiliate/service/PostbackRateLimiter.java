package com.affiliatelink.affiliate.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

@Service
public class PostbackRateLimiter {

    private static final long WINDOW_NANOS = TimeUnit.MINUTES.toNanos(1);
    private static final long SECOND_NANOS = TimeUnit.SECONDS.toNanos(1);

    private final int requestsPerMinute;
    private final LongSupplier nanoTime;
    private final ConcurrentHashMap<Long, Deque<Long>> requestsByAdvertiser =
            new ConcurrentHashMap<>();

    @Autowired
    public PostbackRateLimiter(
            @Value("${affiliate.postback.requests-per-minute}") int requestsPerMinute
    ) {
        this(requestsPerMinute, System::nanoTime);
    }

    PostbackRateLimiter(int requestsPerMinute, LongSupplier nanoTime) {
        if (requestsPerMinute < 1) {
            throw new IllegalArgumentException("Le quota postback doit être supérieur à zéro.");
        }
        this.requestsPerMinute = requestsPerMinute;
        this.nanoTime = nanoTime;
    }

    public Decision tryAcquire(Long advertiserId) {
        Deque<Long> timestamps = requestsByAdvertiser.computeIfAbsent(
                advertiserId, id -> new ArrayDeque<>()
        );

        synchronized (timestamps) {
            long now = nanoTime.getAsLong();

            while (!timestamps.isEmpty() && now - timestamps.peekFirst() >= WINDOW_NANOS) {
                timestamps.removeFirst();
            }

            if (timestamps.size() >= requestsPerMinute) {
                long waitNanos = WINDOW_NANOS - (now - timestamps.peekFirst());
                long retryAfterSeconds = (waitNanos + SECOND_NANOS - 1) / SECOND_NANOS;
                return new Decision(false, retryAfterSeconds);
            }

            timestamps.addLast(now);
            return new Decision(true, 0);
        }
    }

    public record Decision(boolean allowed, long retryAfterSeconds) {}
}
