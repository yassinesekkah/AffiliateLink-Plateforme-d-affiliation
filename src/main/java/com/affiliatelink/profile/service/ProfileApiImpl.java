package com.affiliatelink.profile.service;

import com.affiliatelink.profile.AdvertiserVerification;
import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.profile.dto.AdvertierResponse;
import com.affiliatelink.profile.dto.AdvertiserRequest;
import com.affiliatelink.profile.dto.CreatePublisherRequest;
import com.affiliatelink.profile.dto.CreatePublisherResponse;
import com.affiliatelink.profile.entity.AccountStatus;
import com.affiliatelink.profile.entity.Advertiser;
import com.affiliatelink.profile.repository.AdvertiserRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class ProfileApiImpl implements ProfileApi {

    private final AdvertiserRepository advertiserRepository;
    private final AdvertiserService advertiserService;
    private final PublisherService publisherService;

    public ProfileApiImpl(AdvertiserRepository advertiserRepository, AdvertiserService advertiserService, PublisherService publisherService) {
        this.advertiserRepository = advertiserRepository;
        this.advertiserService = advertiserService;
        this.publisherService = publisherService;
    }

    @Override
    public AdvertiserVerification verifyAdvertiser(Long advertiserId) {

        Optional<Advertiser> advertiserOpt = advertiserRepository.findById(advertiserId);

        if(advertiserOpt.isEmpty()){
            return AdvertiserVerification.NOT_FOUND;
        }
        if(advertiserOpt.get().getStatus() != AccountStatus.ACTIVE){
            return AdvertiserVerification.INACTIVE;
        }

        return AdvertiserVerification.ACTIVE;
    }

    @Override
    public AdvertierResponse registerAdvertiser(AdvertiserRequest request){
        return advertiserService.createAdvertiser(request);
    }

    @Override
    public CreatePublisherResponse registerPublisher(CreatePublisherRequest request) {
        return publisherService.createPublisher(request);
    }
}
