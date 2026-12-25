package com.affiliatelink.affiliate.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@ConfigurationProperties(prefix = "affiliate")
@Validated
public class AffiliateProperties {

    private Duration attributionWindow;
    private Duration clickBillingWindow;
    @Valid
    private final Postback postback = new Postback();

    public Duration getAttributionWindow() {
        return attributionWindow;
    }

    public void setAttributionWindow(Duration attributionWindow) {
        this.attributionWindow = attributionWindow;
    }

    public Duration getClickBillingWindow() {
        return clickBillingWindow;
    }

    public void setClickBillingWindow(Duration clickBillingWindow) {
        this.clickBillingWindow = clickBillingWindow;
    }

    public Postback getPostback() {
        return postback;
    }

    @AssertTrue(message = "affiliate.attribution-window doit être renseignée et strictement positive")
    public boolean isAttributionWindowPositive() {
        return attributionWindow != null && !attributionWindow.isZero() && !attributionWindow.isNegative();
    }

    @AssertTrue(message = "affiliate.click-billing-window doit être renseignée et strictement positive")
    public boolean isClickBillingWindowPositive() {
        return clickBillingWindow != null && !clickBillingWindow.isZero() && !clickBillingWindow.isNegative();
    }

    public static class Postback {

        @Min(value = 1, message = "affiliate.postback.requests-per-minute doit être supérieur à zéro")
        private int requestsPerMinute;

        public int getRequestsPerMinute() {
            return requestsPerMinute;
        }

        public void setRequestsPerMinute(int requestsPerMinute) {
            this.requestsPerMinute = requestsPerMinute;
        }
    }
}
