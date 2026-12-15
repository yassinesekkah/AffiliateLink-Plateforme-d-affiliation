package com.affiliatelink.offer;

import java.math.BigDecimal;
import java.util.Optional;

public interface OfferApi {

    boolean isCampaignActive(Long campaignId);

    Optional<String> findActiveCampaignLandingUrl(Long campaignId);

    Optional<PostbackCampaign> findCampaignForPostback(Long campaignId);

    record PostbackCampaign(Long advertiserId, boolean acceptsSignup, boolean acceptsSale) {
    }

    Optional<CommissionTerms> lockCampaignForCommission(Long campaignId);

    record CommissionTerms(
            BigDecimal budget,
            BigDecimal payoutValue,
            boolean payPerClick,
            boolean percentage
    ) {}
}
