package com.affiliatelink.offer;

import java.time.Instant;

public record CampaignStopped(Long campaignId, Instant stoppedAt) {}
