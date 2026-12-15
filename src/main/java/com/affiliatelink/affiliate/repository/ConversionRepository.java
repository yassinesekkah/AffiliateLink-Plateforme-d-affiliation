package com.affiliatelink.affiliate.repository;

import com.affiliatelink.affiliate.entity.Conversion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.time.Instant;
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
}
