package com.affiliatelink.affiliate.repository;

import com.affiliatelink.affiliate.entity.AffiliateClick;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.UUID;

public interface AffiliateClickRepository extends JpaRepository<AffiliateClick, UUID> {

    boolean existsByParticipationIdAndIpHashAndBillableTrueAndClickedAtAfter(
            Long participationId, String ipHash, Instant cutoff);
}
