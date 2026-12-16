package com.affiliatelink.common.exception;

public class PostbackRateLimitExceededException extends RuntimeException {

    private final long retryAfterSeconds;

    public PostbackRateLimitExceededException(long retryAfterSeconds) {
        super("Quota de déclarations postback dépassé.");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}