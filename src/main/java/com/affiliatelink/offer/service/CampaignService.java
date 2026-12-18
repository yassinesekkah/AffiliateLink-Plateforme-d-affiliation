package com.affiliatelink.offer.service;

import com.affiliatelink.common.CommittedCounters;
import com.affiliatelink.common.exception.BusinessConflictException;
import com.affiliatelink.common.exception.ResourceNotFoundException;
import com.affiliatelink.offer.CampaignStopped;
import com.affiliatelink.offer.OfferApi;
import com.affiliatelink.offer.dto.CampaignRequest;
import com.affiliatelink.offer.dto.CampaignResponse;
import com.affiliatelink.offer.dto.OfferWithCampaingCount;
import com.affiliatelink.offer.entity.Campaign;
import com.affiliatelink.offer.entity.CampaignStatus;
import com.affiliatelink.offer.entity.Offer;
import com.affiliatelink.offer.entity.PayoutModel;
import com.affiliatelink.offer.mapper.CampaignMapper;
import com.affiliatelink.offer.repository.CampaignRepository;
import com.affiliatelink.offer.repository.OfferRepository;
import com.affiliatelink.profile.AdvertiserVerification;
import com.affiliatelink.profile.ProfileApi;
import org.aspectj.weaver.tools.cache.CacheStatistics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
public class CampaignService implements OfferApi {

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<PostbackCampaign> findCampaignForPostback(Long campaignId) {
        return campaignRepository.findByIdForUpdate(campaignId).map(campaign -> {
            PayoutModel payout = campaign.getPayoutModel();
            return new PostbackCampaign(campaign.getOffer().getAdvertiserId(),
                    payout == PayoutModel.CPL, payout == PayoutModel.CPA_FIXED || payout == PayoutModel.CPA_PERCENT);
        });
    }

    private final OfferRepository offerRepository;
    private final CampaignRepository campaignRepository;
    private final ProfileApi profileApi;
    private final CampaignMapper campaignMapper;
    private final ApplicationEventPublisher events;
    private final CommittedCounters counters;
    private final Logger log = LoggerFactory.getLogger(CampaignService.class);

    public CampaignService(OfferRepository offerRepository, CampaignRepository campaignRepository,
                           ProfileApi profileApi, CampaignMapper campaignMapper, ApplicationEventPublisher events,
                           CommittedCounters counters) {
        this.counters = counters;
        this.offerRepository = offerRepository;
        this.campaignRepository = campaignRepository;
        this.profileApi = profileApi;
        this.campaignMapper = campaignMapper;
        this.events = events;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean isCampaignActive(Long campaignId) {
        var campaign = campaignRepository.findByIdForUpdate(campaignId)
                .orElseThrow(() -> new ResourceNotFoundException("Campagne introuvable."));
        return isServing(campaign);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> findActiveCampaignLandingUrl(Long campaignId) {
        return campaignRepository.findByIdForUpdate(campaignId)
                .filter(this::isServing)
                .map(c -> c.getOffer().getLandingUrl());
    }

    private boolean isServing(Campaign campaign) {
        return campaign.getStatus() == CampaignStatus.ACTIVE
                && profileApi.verifyAdvertiser(campaign.getOffer().getAdvertiserId()) == AdvertiserVerification.ACTIVE;
    }

    @Transactional
    public CampaignResponse create(Long offerId, CampaignRequest request, Long advertiserId) {

        //fetch offer with offerId
        Offer offer = offerRepository.findById(offerId)
                .orElseThrow(()->
                        new ResourceNotFoundException("Offer not found: " + offerId)
                );

        if (!advertiserId.equals(offer.getAdvertiserId())) {
            throw new AccessDeniedException("Accès refusé");
        }

        //verifie l'advertiser
        AdvertiserVerification result = profileApi.verifyAdvertiser(offer.getAdvertiserId());

        if (result == AdvertiserVerification.NOT_FOUND) {
            throw new ResourceNotFoundException("Advertiser not found");
        }

        if (result == AdvertiserVerification.INACTIVE) {
            throw new BusinessConflictException("Advertiser is not active");
        }

        //verifie les dates
        if (!request.endDate().isAfter(request.startDate())) {
            throw new IllegalArgumentException(
                    "End date must be after start date"
            );
        }

        // 4. Validate payout
        BigDecimal payoutValue = request.payoutValue();

        if (request.payoutModel() == PayoutModel.CPA_PERCENT) {

            if (payoutValue.compareTo(BigDecimal.ZERO) < 0
                    || payoutValue.compareTo(new BigDecimal("100")) > 0) {

                throw new IllegalArgumentException(
                        "CPA_PERCENT payout must be between 0 and 100"
                );
            }

        } else {

            if (payoutValue.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException(
                        "Payout value must be greater than 0"
                );
            }
        }

        // 5. Convert DTO to Entity
        Campaign campaign = new Campaign(
                request.name(),
                request.startDate(),
                request.endDate(),
                request.budget(),
                request.payoutModel(),
                request.payoutValue(),
                offer
        );

        Campaign savedCampaign = campaignRepository.save(campaign);

        log.info("Campaign saved: campaignId={}, offerId={}",
                savedCampaign.getId(), offer.getId());

        return campaignMapper.toResponse(savedCampaign);

    }

    @Transactional(readOnly = true)
    public List<CampaignResponse> getAll(CampaignStatus status){

        List<Campaign> campaigns;

        if(status == null){
            campaigns = campaignRepository.findAll();
        }
        else{
            campaigns = campaignRepository.findByStatus(status);
        }

        return campaigns.stream().map(cam -> campaignMapper.toResponse(cam))
                .toList();
    }

    @Transactional
    public void updateStatus(Long id, CampaignStatus newStatus, Long advertiserId) {

        Campaign campaign = campaignRepository.findByIdForUpdate(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Campaign not found: " + id)
                );

        if (!advertiserId.equals(campaign.getOffer().getAdvertiserId())) {
            throw new AccessDeniedException("Accès refusé");
        }

        CampaignStatus currentStatus = campaign.getStatus();

//        boolean validTransition = switch (currentStatus) {
//            case DRAFT -> newStatus == CampaignStatus.ACTIVE;
//
//            case ACTIVE -> newStatus == CampaignStatus.PAUSED
//                    || newStatus == CampaignStatus.ENDED;
//
//            case PAUSED -> newStatus == CampaignStatus.ACTIVE
//                    || newStatus == CampaignStatus.ENDED;
//
//            case ENDED -> false;
//        };

        boolean validTransition = false;

        if(currentStatus == CampaignStatus.DRAFT && newStatus == CampaignStatus.ACTIVE){
            validTransition = true;
        }
        else if(currentStatus == CampaignStatus.ACTIVE &&
                (newStatus == CampaignStatus.PAUSED || newStatus == CampaignStatus.ENDED)){
            validTransition = true;
        }
        else if (currentStatus == CampaignStatus.PAUSED &&
                (newStatus == CampaignStatus.ACTIVE || newStatus == CampaignStatus.ENDED)) {
            validTransition = true;
        }

        if (!validTransition) {
            throw new BusinessConflictException(
                    "Invalid campaign status transition: "
                            + currentStatus + " -> " + newStatus
            );
        }

        // Une seule campagne ACTIVE par Offer
        if (newStatus == CampaignStatus.ACTIVE) {

            if (campaign.getEndDate().isBefore(LocalDate.now())) {
                throw new BusinessConflictException(
                        "Cannot activate campaign: end date has passed"
                );
            }

            AdvertiserVerification verification =
                    profileApi.verifyAdvertiser(
                            campaign.getOffer().getAdvertiserId()
                    );

            if (verification != AdvertiserVerification.ACTIVE) {
                throw new BusinessConflictException(
                        "Cannot activate campaign: advertiser is not active"
                );
            }

            List<Campaign> activeCampaigns =
                    campaignRepository.findByOfferIdAndStatus(
                            campaign.getOffer().getId(),
                            CampaignStatus.ACTIVE
                    );

            ///khass nfahmoha 3lach fo9ach ye9dar ykon 3andna had l cas
            for (Campaign activeCampaign : activeCampaigns) {
                if (!activeCampaign.getId().equals(id)) {
                    changeStatus(activeCampaign, CampaignStatus.PAUSED);
                }
            }
        }

        changeStatus(campaign, newStatus);

        log.info("Campaign status changed: campaignId={}, from={}, to={}",
                id, currentStatus, newStatus);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void pauseAfterBudgetExhaustion(Long campaignId) {
        campaignRepository.findByIdForUpdate(campaignId)
                .filter(campaign -> campaign.getStatus() == CampaignStatus.ACTIVE)
                .ifPresent(campaign -> pauseAutomatically(campaign, "budget_epuise"));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void pauseAfterAdvertiserSuspension(Long advertiserId) {
        for (var campaign : campaignRepository.findByOfferAdvertiserIdAndStatus(advertiserId, CampaignStatus.ACTIVE)) {
            pauseAutomatically(campaign, "advertiser_suspendu");
        }
    }

    private void pauseAutomatically(Campaign campaign, String cause) {
        changeStatus(campaign, CampaignStatus.PAUSED);
        counters.increment("affiliate.campagnes.pauses", "cause", cause);
    }

    private void changeStatus(Campaign campaign, CampaignStatus newStatus) {
        campaign.changeStatus(newStatus);
        if (newStatus == CampaignStatus.PAUSED || newStatus == CampaignStatus.ENDED) {
            events.publishEvent(new CampaignStopped(campaign.getId(), Instant.now()));
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<CommissionTerms> lockCampaignForCommission(Long campaignId) {
        return campaignRepository.findByIdForUpdate(campaignId)
                .map(campaign -> new CommissionTerms(
                        campaign.getBudget(),
                        campaign.getPayoutValue(),
                        campaign.getPayoutModel() == PayoutModel.CPC,
                        campaign.getPayoutModel() == PayoutModel.CPA_PERCENT,
                        isServing(campaign)
                ));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<DashboardCampaign> findDashboardCampaigns(
            Long advertiserId, Pageable pageable
    ) {
        return campaignRepository.findByOffer_AdvertiserId(advertiserId, pageable)
                .map(campaign -> new DashboardCampaign(
                        campaign.getId(),
                        campaign.getName(),
                        campaign.getBudget()
                ));
    }
}

