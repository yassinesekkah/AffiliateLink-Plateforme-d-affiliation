package com.affiliatelink.affiliate.repository;

import com.affiliatelink.affiliate.entity.Participation;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    boolean existsByPublisherIdAndCampaignId(Long publisherId, Long campaignId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Participation> findByLinkCodeAndActiveTrue(String linkCode);

    Page<Participation> findAllByPublisherId(Long publisherId, Pageable pageable);

    @Modifying
    @Query("""
            update Participation p set p.active = false
            where p.campaignId = :campaignId and p.active = true and p.createdAt <= :stoppedAt
            """)
    int deactivateByCampaignId(@Param("campaignId") Long campaignId, @Param("stoppedAt") Instant stoppedAt);
}
