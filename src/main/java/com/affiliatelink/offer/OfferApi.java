package com.affiliatelink.offer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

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
            boolean percentage,
            boolean active
    ) {}

    Page<DashboardCampaign> findDashboardCampaigns(Long advertiserId, Pageable pageable);

    record DashboardCampaign(Long id, String name, BigDecimal budget) {
    }
}
