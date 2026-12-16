package com.affiliatelink.affiliate.repository;

import com.affiliatelink.affiliate.entity.AffiliateClick;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AffiliateClickRepository extends JpaRepository<AffiliateClick, UUID> {

    boolean existsByParticipationIdAndIpHashAndBillableTrueAndClickedAtAfter(
            Long participationId, String ipHash, Instant cutoff);

    @Query("""
        select c.participationId as participationId,
               sum(case when c.billable = true then 1 else 0 end) as billableClicks,
               sum(case when c.billable = false then 1 else 0 end) as nonBillableClicks
        from AffiliateClick c
        where c.participationId in :participationIds
        group by c.participationId
        """)
    List<ParticipationClickStats> analyzeByParticipationIds(
            @Param("participationIds") List<Long> participationIds
    );


    @Query(value = """
        SELECT p.campaign_id AS "campaignId",
               COUNT(*) FILTER (WHERE c.billable = true) AS "billableClicks",
               COUNT(*) FILTER (WHERE c.billable = false) AS "nonBillableClicks"
        FROM affiliate_clicks c
        JOIN affiliate_participations p ON p.id = c.participation_id
        WHERE p.campaign_id IN (:campaignIds)
        GROUP BY p.campaign_id
        """, nativeQuery = true)
    List<CampaignClickStats> countClicksByCampaignIds(
            @Param("campaignIds") List<Long> campaignIds
    );
}
