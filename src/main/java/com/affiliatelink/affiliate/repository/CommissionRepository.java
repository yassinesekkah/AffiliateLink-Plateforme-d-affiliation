package com.affiliatelink.affiliate.repository;

import com.affiliatelink.affiliate.entity.Commission;
import com.affiliatelink.affiliate.entity.CommissionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CommissionRepository extends JpaRepository<Commission, Long> {

    boolean existsByClickId(UUID clickId);

    boolean existsByConversionId(UUID conversionId);

    @Query("""
        select coalesce(sum(c.amount), 0)
        from Commission c
        where c.campaignId = :campaignId
          and c.status in :statuses
        """)
    BigDecimal sumReservedByCampaignId(@Param("campaignId") Long campaignId,
                                       @Param("statuses") Collection<CommissionStatus> statuses);

    @Query("select c.campaignId from Commission c where c.id = :commissionId")
    Optional<Long> findCampaignIdByCommissionId(@Param("commissionId") Long commissionId);

    interface CommissionTotals {
        Long getGroupId();
        BigDecimal getPending();
        BigDecimal getApproved();
        BigDecimal getRefused();
    }

    @Query(value = """
        SELECT campaign_id AS "groupId",
               COALESCE(SUM(amount) FILTER (WHERE status = 'EN_ATTENTE'), 0) AS pending,
               COALESCE(SUM(amount) FILTER (WHERE status = 'VALIDEE'), 0) AS approved,
               COALESCE(SUM(amount) FILTER (WHERE status = 'REFUSEE'), 0) AS refused
        FROM affiliate_commissions
        WHERE campaign_id IN (:campaignIds)
        GROUP BY campaign_id
        """, nativeQuery = true)
    List<CommissionTotals> summarizeByCampaignIds(@Param("campaignIds") List<Long> campaignIds);

    @Query(value = """
        SELECT click.participation_id AS "groupId",
               COALESCE(SUM(c.amount) FILTER (WHERE c.status = 'EN_ATTENTE'), 0) AS pending,
               COALESCE(SUM(c.amount) FILTER (WHERE c.status = 'VALIDEE'), 0) AS approved,
               COALESCE(SUM(c.amount) FILTER (WHERE c.status = 'REFUSEE'), 0) AS refused
        FROM affiliate_commissions c
        LEFT JOIN affiliate_conversions conversion ON conversion.id = c.conversion_id
        JOIN affiliate_clicks click ON click.id = COALESCE(c.click_id, conversion.click_id)
        WHERE click.participation_id IN (:participationIds)
        GROUP BY click.participation_id
        """, nativeQuery = true)
    List<CommissionTotals> summarizeByParticipationIds(@Param("participationIds") List<Long> participationIds);

    interface RefusedCommission {
        Long getParticipationId();
        Long getCommissionId();
        BigDecimal getAmount();
        String getReason();
    }

    @Query(value = """
        SELECT click.participation_id AS "participationId", c.id AS "commissionId",
               c.amount, c.refusal_reason AS reason
        FROM affiliate_commissions c
        LEFT JOIN affiliate_conversions conversion ON conversion.id = c.conversion_id
        JOIN affiliate_clicks click ON click.id = COALESCE(c.click_id, conversion.click_id)
        WHERE click.participation_id IN (:participationIds) AND c.status = 'REFUSEE'
        ORDER BY c.id DESC
        """, nativeQuery = true)
    List<RefusedCommission> findRefusedByParticipationIds(@Param("participationIds") List<Long> participationIds);
}
