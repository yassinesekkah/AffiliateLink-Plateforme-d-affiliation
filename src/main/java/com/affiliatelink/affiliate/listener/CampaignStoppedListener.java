package com.affiliatelink.affiliate.listener;

import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.offer.CampaignStopped;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
public class CampaignStoppedListener {

    private final ParticipationRepository participations;

    public CampaignStoppedListener(ParticipationRepository participations) {
        this.participations = participations;
    }

    @ApplicationModuleListener
    public void onCampaignStopped(CampaignStopped event) {
        participations.deactivateByCampaignId(event.campaignId(), event.stoppedAt());
    }
}
