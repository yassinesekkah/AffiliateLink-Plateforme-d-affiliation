package com.affiliatelink.offer;

import java.util.Optional;

public interface OfferApi {

    boolean isCampaignActive(Long campaignId);

    Optional<String> findActiveCampaignLandingUrl(Long campaignId);

    Optional<PostbackCampaign> findCampaignForPostback(Long campaignId);

    record PostbackCampaign(Long advertiserId, boolean acceptsSignup, boolean acceptsSale) {
    }
}
