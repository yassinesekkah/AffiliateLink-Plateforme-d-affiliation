package com.affiliatelink.profile.service;

import com.affiliatelink.common.exception.ResourceNotFoundException;
import com.affiliatelink.profile.AccountForLogin;
import com.affiliatelink.profile.AdvertiserVerification;
import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.profile.dto.AdvertierResponse;
import com.affiliatelink.profile.dto.AdvertiserRequest;
import com.affiliatelink.profile.dto.CreatePublisherRequest;
import com.affiliatelink.profile.dto.CreatePublisherResponse;
import com.affiliatelink.profile.entity.AccountStatus;
import com.affiliatelink.profile.entity.Advertiser;
import com.affiliatelink.profile.entity.Profile;
import com.affiliatelink.profile.repository.AdvertiserRepository;
import com.affiliatelink.profile.repository.ProfileRepository;
import com.affiliatelink.profile.repository.PublisherRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class ProfileApiImpl implements ProfileApi {

    private final AdvertiserRepository advertiserRepository;
    private final AdvertiserService advertiserService;
    private final PublisherService publisherService;
    private final ProfileRepository profileRepository;
    private final PublisherRepository publisherRepository;

    public ProfileApiImpl(AdvertiserRepository advertiserRepository, AdvertiserService advertiserService,
                          PublisherService publisherService, ProfileRepository profileRepository,
                          PublisherRepository publisherRepository) {
        this.advertiserRepository = advertiserRepository;
        this.advertiserService = advertiserService;
        this.publisherService = publisherService;
        this.profileRepository = profileRepository;
        this.publisherRepository = publisherRepository;
    }

    @Override
    public boolean isPublisherActive(Long publisherId) {
        return publisherRepository.existsByIdAndStatus(publisherId, AccountStatus.ACTIVE);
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

    @Override
    public Optional<AccountForLogin> findAccountByEmail(String email) {
        return profileRepository.findByEmail(email)
                .map(this::toAccountForLogin);
    }

    @Override
    public Optional<AccountForLogin> findAccountById(Long profileId) {
        return profileRepository.findById(profileId).map(this::toAccountForLogin);
    }

    private AccountForLogin toAccountForLogin(Profile profile) {
        return new AccountForLogin(profile.getId(), profile.getEmail(), profile.getStatus() == AccountStatus.ACTIVE);
    }

    @Override
    public boolean isAccountActive(Long profileId) {
        return profileRepository.findById(profileId)
                .map(profile -> profile.getStatus() == AccountStatus.ACTIVE)
                .orElse(false);
    }
}
