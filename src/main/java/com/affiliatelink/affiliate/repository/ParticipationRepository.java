package com.affiliatelink.affiliate.repository;

import com.affiliatelink.affiliate.entity.Participation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    boolean existsByPublisherIdAndCampaignId(Long publisherId, Long campaignId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Participation> findByLinkCodeAndActiveTrue(String linkCode);
}
