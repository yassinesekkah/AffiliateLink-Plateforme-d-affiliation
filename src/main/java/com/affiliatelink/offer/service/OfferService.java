package com.affiliatelink.offer.service;

import org.springframework.security.access.AccessDeniedException;

import com.affiliatelink.common.exception.BusinessConflictException;
import com.affiliatelink.common.exception.ResourceNotFoundException;
import com.affiliatelink.offer.dto.OfferRequest;
import com.affiliatelink.offer.dto.OfferResponse;
import com.affiliatelink.offer.dto.OfferWithCampaingCount;
import com.affiliatelink.offer.entity.Offer;
import com.affiliatelink.offer.entity.Tag;
import com.affiliatelink.offer.mapper.OfferMapper;
import com.affiliatelink.offer.repository.OfferRepository;
import com.affiliatelink.offer.repository.TagRepository;
import com.affiliatelink.profile.AdvertiserVerification;
import com.affiliatelink.profile.Niche;
import com.affiliatelink.profile.ProfileApi;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class OfferService {

    private final OfferRepository offerRepository;
    private final ProfileApi profileApi;
    private final OfferMapper offerMapper;
    private final TagRepository tagRepository;
    private static final Logger log = LoggerFactory.getLogger(OfferService.class);


    public OfferService(OfferRepository offerRepository, ProfileApi profileApi, OfferMapper offerMapper, TagRepository tagRepository) {
        this.offerRepository = offerRepository;
        this.profileApi = profileApi;
        this.offerMapper = offerMapper;
        this.tagRepository = tagRepository;
    }

    @Transactional
    public OfferResponse create(OfferRequest request, Long advertiserId) {

        log.debug("Starting offer creation for advertiserId={}",
                advertiserId);

        ///verifier l'advertiser on le module profile vers public api
        AdvertiserVerification result = profileApi.verifyAdvertiser(advertiserId);

        if (result == AdvertiserVerification.NOT_FOUND) {
            throw new ResourceNotFoundException("Advertiser not found");
        }

        if (result == AdvertiserVerification.INACTIVE) {
            throw new BusinessConflictException("Advertiser is not active");
        }

        ///Mapping request to entity
        Offer offer = offerMapper.toEntity(request, advertiserId);

        ///tags find or add
        if(request.tags() != null){

            for(String name : request.tags()){

                String cleanName = name.trim().toLowerCase(Locale.ROOT);

                Tag tag = tagRepository.findByName(cleanName)
                        .orElseGet(() -> tagRepository.save(new Tag(cleanName)));

                ///add new tag to offer tags set
                offer.getTags().add(tag);

            }
        }

        ///save on database
        Offer savedOffer = offerRepository.save(offer);

        log.info("Offer created: offerId={}, advertiserId={}",
                savedOffer.getId(), savedOffer.getAdvertiserId());

        return offerMapper.toResponse(savedOffer);

    }

    public Page<OfferResponse> getAll(
            Pageable pageable,
            Niche niche,
            Long advertiserId,
            String tag,
            String keyword ){

        Specification<Offer> spec = (root, query, cb) ->{

            List<Predicate> conditions = new ArrayList<>();

            if(niche != null){
                conditions.add(cb.equal(root.get("niche"), niche));
            }

            if(advertiserId != null){
                conditions.add(cb.equal(root.get("advertiserId"), advertiserId));
            }

            if(keyword != null && !keyword.isBlank()){
                conditions.add(
                        cb.like(
                                cb.lower(root.get("title")),
                                "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%")
                );
            }

            if(tag != null && !tag.isBlank()){
                Join<Offer, Tag> joinTags = root.join("tags");

                conditions.add(
                        cb.equal(joinTags.get("name"), tag.trim().toLowerCase(Locale.ROOT) )
                );
            }

            return cb.and(conditions.toArray(new Predicate[0]));

        };

       Page<Offer> offers = offerRepository.findAll(spec, pageable);

        return offers.map(offer -> offerMapper.toResponse(offer));
    }


    public OfferResponse getById(Long id){
        Offer offer = offerRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Offer not found " + id)
                );

        return offerMapper.toResponse(offer);
    }

    @Transactional
    public OfferResponse updateOffer(Long id, OfferRequest request, Long advertiserId) {

        Offer offer = offerRepository.findById(id)
                .orElseThrow(
                        () -> new ResourceNotFoundException("Offer not found " + id)
                );

        if (!advertiserId.equals(offer.getAdvertiserId())) {
            throw new AccessDeniedException("Accès refusé");
        }

        offer.setTitle(request.title());
        offer.setDescription(request.description());
        offer.setLandingUrl(request.landingUrl());
        offer.setNiche(request.niche());

        //remplacement des tags
        offer.getTags().clear();

        if (request.tags() != null) {
            for (String name : request.tags()) {
                String cleanName = name.trim().toLowerCase(Locale.ROOT);

                Tag tag = tagRepository.findByName(cleanName)
                        .orElseGet(() -> tagRepository.save(new Tag(cleanName)));

                offer.getTags().add(tag);
            }
        }
        return offerMapper.toResponse(offer);
    }
}
