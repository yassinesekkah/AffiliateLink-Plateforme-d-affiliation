package com.affiliatelink.affiliate.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AffiliatePropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesConfiguration.class)
            .withPropertyValues(
                    "affiliate.attribution-window=30d",
                    "affiliate.click-billing-window=10m",
                    "affiliate.postback.requests-per-minute=5");

    @Test
    void bindsOverridesForAllThreeBusinessRules() {
        contextRunner.withPropertyValues(
                        "affiliate.attribution-window=7d",
                        "affiliate.click-billing-window=5s",
                        "affiliate.postback.requests-per-minute=2")
                .run(context -> {
                    var properties = context.getBean(AffiliateProperties.class);
                    assertThat(properties.getAttributionWindow()).isEqualTo(Duration.ofDays(7));
                    assertThat(properties.getClickBillingWindow()).isEqualTo(Duration.ofSeconds(5));
                    assertThat(properties.getPostback().getRequestsPerMinute()).isEqualTo(2);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "affiliate.attribution-window=-1d",
            "affiliate.click-billing-window=0s",
            "affiliate.postback.requests-per-minute=0"
    })
    void rejectsInvalidBusinessRulesAtStartup(String invalidProperty) {
        contextRunner.withPropertyValues(invalidProperty)
                .run(context -> assertThat(context.getStartupFailure())
                        .hasStackTraceContaining(invalidProperty.substring(0, invalidProperty.indexOf('='))));
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AffiliateProperties.class)
    static class PropertiesConfiguration {
    }
}
