package com.affiliatelink.affiliate.interceptor;

import com.affiliatelink.affiliate.logging.PostbackLog;
import com.affiliatelink.affiliate.metrics.PostbackMetrics;
import com.affiliatelink.affiliate.service.PostbackRateLimiter;
import com.affiliatelink.common.exception.PostbackRateLimitExceededException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

public class PostbackRateLimitInterceptor implements HandlerInterceptor {

    private final PostbackRateLimiter rateLimiter;

    private final PostbackMetrics metrics;

    public PostbackRateLimitInterceptor(PostbackRateLimiter rateLimiter, PostbackMetrics metrics) {
        this.metrics = metrics;
        this.rateLimiter = rateLimiter;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler
    ) {
        if (!"POST".equals(request.getMethod())) {
            return true;
        }

        var authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Long advertiserId)) {
            throw new AuthenticationCredentialsNotFoundException("Advertiser non authentifié.");
        }

        var decision = rateLimiter.tryAcquire(advertiserId);

        if (!decision.allowed()) {
            metrics.limited();
            PostbackLog.limited(decision.retryAfterSeconds());
            throw new PostbackRateLimitExceededException(decision.retryAfterSeconds());
        }

        return true;
    }
}
