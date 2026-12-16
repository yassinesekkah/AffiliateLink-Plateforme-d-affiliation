package com.affiliatelink.affiliate.repository;

public interface CampaignClickStats {
    Long getCampaignId();
    Long getBillableClicks();
    Long getNonBillableClicks();
}
