package com.affiliatelink.affiliate.service;

import com.affiliatelink.affiliate.entity.Participation;
import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.common.exception.BusinessConflictException;
import com.affiliatelink.offer.OfferApi;
import com.affiliatelink.profile.ProfileApi;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ParticipationService {

    private static final String DUPLICATE_PARTICIPATION = "Ce publisher participe déjà à cette campagne.";

    private final ParticipationRepository participationRepository;
    private final ProfileApi profileApi;
    private final OfferApi offerApi;

    public ParticipationService(ParticipationRepository participationRepository, ProfileApi profileApi, OfferApi offerApi) {
        this.participationRepository = participationRepository;
        this.profileApi = profileApi;
        this.offerApi = offerApi;
    }

    @Transactional
    public Participation joinCampaign(Long publisherId, Long campaignId) {
        if (!profileApi.isPublisherActive(publisherId)) {
            throw new BusinessConflictException("Seul un publisher actif peut participer.");
        }
        if (!offerApi.isCampaignActive(campaignId)) {
            throw new BusinessConflictException("La campagne n'est pas active.");
        }
        if (participationRepository.existsByPublisherIdAndCampaignId(publisherId, campaignId)) {
            throw new BusinessConflictException(DUPLICATE_PARTICIPATION);
        }

        var participation = new Participation(publisherId, campaignId, UUID.randomUUID().toString());
        try {
            return participationRepository.saveAndFlush(participation);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation
                    && "uq_participation_publisher_campaign".equals(violation.getConstraintName())) {
                throw new BusinessConflictException(DUPLICATE_PARTICIPATION);
            }
            throw exception;
        }
    }
}
