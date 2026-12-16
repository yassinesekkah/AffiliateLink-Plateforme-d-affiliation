package com.affiliatelink.affiliate.repository;

public interface ParticipationClickStats {

    Long getParticipationId();
    Long getBillableClicks();
    Long getNonBillableClicks();
}
