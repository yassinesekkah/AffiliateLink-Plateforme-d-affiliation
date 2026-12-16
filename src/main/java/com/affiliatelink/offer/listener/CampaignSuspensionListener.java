package com.affiliatelink.offer.listener;

import com.affiliatelink.common.BudgetEpuise;
import com.affiliatelink.offer.service.CampaignService;
import com.affiliatelink.profile.ProfileSuspended;
import org.springframework.stereotype.Component;
import org.springframework.modulith.events.ApplicationModuleListener;

@Component
public class CampaignSuspensionListener {

    private final CampaignService campaigns;

    public CampaignSuspensionListener(CampaignService campaigns) {
        this.campaigns = campaigns;
    }

    @ApplicationModuleListener
    public void onProfileSuspended(ProfileSuspended event) {
        campaigns.pauseAfterAdvertiserSuspension(event.profileId());
    }

    @ApplicationModuleListener
    public void onBudgetExhausted(BudgetEpuise event) {
        campaigns.pauseAfterBudgetExhaustion(event.campaignId());
    }
}
