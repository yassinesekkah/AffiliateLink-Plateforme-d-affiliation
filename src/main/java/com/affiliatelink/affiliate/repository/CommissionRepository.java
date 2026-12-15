package com.affiliatelink.affiliate.repository;

import com.affiliatelink.affiliate.entity.Commission;
import com.affiliatelink.affiliate.entity.CommissionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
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
}