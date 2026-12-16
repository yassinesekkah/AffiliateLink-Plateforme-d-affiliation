package com.affiliatelink.affiliate.repository;

import com.affiliatelink.affiliate.entity.Conversion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversionRepository extends JpaRepository<Conversion, UUID> {

    Optional<Conversion> findByAdvertiserIdAndOrderId(Long advertiserId, String orderId);

    @Modifying
    @Query(value = """
        INSERT INTO affiliate_conversions
            (id, advertiser_id, click_id, order_id, type, sale_amount, created_at)
        VALUES
            (:id, :advertiserId, :clickId, :orderId, :type, :saleAmount, :createdAt)
        ON CONFLICT (advertiser_id, order_id) DO NOTHING
        """, nativeQuery = true)
    int insertIfAbsent(UUID id, Long advertiserId, UUID clickId, String orderId,
                       String type, BigDecimal saleAmount, Instant createdAt);


    interface ParticipationConversionStats {
        Long getParticipationId();
        Long getConversionCount();
    }

    @Query(value = """
        SELECT click.participation_id AS "participationId",
               COUNT(*) AS "conversionCount"
        FROM affiliate_conversions conversion
        JOIN affiliate_clicks click ON click.id = conversion.click_id
        WHERE click.participation_id IN (:participationIds)
        GROUP BY click.participation_id
        """, nativeQuery = true)
    List<ParticipationConversionStats> countByParticipationIds(
            @Param("participationIds") List<Long> participationIds
    );

    interface CampaignConversionStats {
        Long getCampaignId();
        Long getConversionCount();
    }

    @Query(value = """
        SELECT p.campaign_id AS "campaignId", COUNT(*) AS "conversionCount"
        FROM affiliate_conversions conversion
        JOIN affiliate_clicks click ON click.id = conversion.click_id
        JOIN affiliate_participations p ON p.id = click.participation_id
        WHERE p.campaign_id IN (:campaignIds)
        GROUP BY p.campaign_id
        """, nativeQuery = true)
    List<CampaignConversionStats> countByCampaignIds(@Param("campaignIds") List<Long> campaignIds);
}
