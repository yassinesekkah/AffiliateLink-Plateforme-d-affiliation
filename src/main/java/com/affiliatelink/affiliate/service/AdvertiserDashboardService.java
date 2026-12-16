package com.affiliatelink.affiliate.service;

import com.affiliatelink.affiliate.dto.AdvertiserDashboardItem;
import com.affiliatelink.affiliate.repository.AffiliateClickRepository;
import com.affiliatelink.affiliate.repository.CampaignClickStats;
import com.affiliatelink.affiliate.repository.CommissionRepository;
import com.affiliatelink.affiliate.repository.CommissionRepository.CommissionTotals;
import com.affiliatelink.affiliate.repository.ConversionRepository;
import com.affiliatelink.offer.OfferApi;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

@Service
public class AdvertiserDashboardService {

    private final OfferApi offerApi;
    private final AffiliateClickRepository clicks;
    private final ConversionRepository conversions;
    private final CommissionRepository commissions;

    public AdvertiserDashboardService(
            OfferApi offerApi,
            AffiliateClickRepository clicks,
            ConversionRepository conversions,
            CommissionRepository commissions
    ) {
        this.offerApi = offerApi;
        this.clicks = clicks;
        this.conversions = conversions;
        this.commissions = commissions;
    }

    @Transactional(readOnly = true)
    public Page<AdvertiserDashboardItem> getDashboard(
            Long advertiserId, Pageable pageable
    ) {
        var page = offerApi.findDashboardCampaigns(advertiserId, pageable);
        Map<Long, CampaignClickStats> clicksByCampaign = new HashMap<>();
        Map<Long, Long> conversionsByCampaign = new HashMap<>();
        Map<Long, CommissionTotals> commissionsByCampaign = new HashMap<>();

        if (page.hasContent()) {
            var campaignIds = page.getContent().stream()
                    .map(OfferApi.DashboardCampaign::id)
                    .toList();

            for (var stats : clicks.countClicksByCampaignIds(campaignIds)) {
                clicksByCampaign.put(stats.getCampaignId(), stats);
            }
            for (var stats : conversions.countByCampaignIds(campaignIds)) {
                conversionsByCampaign.put(stats.getCampaignId(), stats.getConversionCount());
            }
            for (var totals : commissions.summarizeByCampaignIds(campaignIds)) {
                commissionsByCampaign.put(totals.getGroupId(), totals);
            }
        }

        return page.map(campaign -> {
            var stats = clicksByCampaign.get(campaign.id());
            var totals = commissionsByCampaign.get(campaign.id());
            BigDecimal pending = totals == null ? BigDecimal.ZERO : totals.getPending();
            BigDecimal approved = totals == null ? BigDecimal.ZERO : totals.getApproved();
            BigDecimal refused = totals == null ? BigDecimal.ZERO : totals.getRefused();

            return new AdvertiserDashboardItem(
                    campaign.id(),
                    campaign.name(),
                    stats == null ? 0L : stats.getBillableClicks(),
                    stats == null ? 0L : stats.getNonBillableClicks(),
                    conversionsByCampaign.getOrDefault(campaign.id(), 0L),
                    pending,
                    approved,
                    refused,
                    campaign.budget(),
                    pending.add(approved)
            );
        });
    }
}
