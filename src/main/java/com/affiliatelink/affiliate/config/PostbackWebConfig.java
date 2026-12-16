package com.affiliatelink.affiliate.config;

import com.affiliatelink.affiliate.interceptor.PostbackRateLimitInterceptor;
import com.affiliatelink.affiliate.service.PostbackRateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.handler.MappedInterceptor;

@Configuration
public class PostbackWebConfig {
    @Bean
    MappedInterceptor postbackRateLimitMapping(PostbackRateLimiter rateLimiter) {
        return new MappedInterceptor(
                new String[]{"/api/v1/postbacks"},
                null,
                new PostbackRateLimitInterceptor(rateLimiter)
        );
    }
}
