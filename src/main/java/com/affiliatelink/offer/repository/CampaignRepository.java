package com.affiliatelink.offer.repository;

import com.affiliatelink.offer.entity.Campaign;
import com.affiliatelink.offer.entity.CampaignStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CampaignRepository  extends JpaRepository<Campaign, Long> {

    List<Campaign> findByStatus(CampaignStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Campaign> findByOfferIdAndStatus(
            Long offerId,
            CampaignStatus status
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Campaign> findByOfferAdvertiserIdAndStatus(
            Long advertiserId,
            CampaignStatus status
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Campaign c where c.id = :campaignId")
    Optional<Campaign> findByIdForUpdate(@Param("campaignId") Long campaignId);


    Page<Campaign> findByOffer_AdvertiserId(Long advertiserId, Pageable pageable);

}
