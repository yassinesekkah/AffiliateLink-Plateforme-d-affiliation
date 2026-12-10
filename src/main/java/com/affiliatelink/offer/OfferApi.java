package com.affiliatelink.offer;

import java.util.Optional;

public interface OfferApi {

    boolean isCampaignActive(Long campaignId);

    Optional<String> findActiveCampaignLandingUrl(Long campaignId);
}
