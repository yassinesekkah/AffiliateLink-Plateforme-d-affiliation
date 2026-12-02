package com.affiliatelink.security.registration.service;

import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.profile.dto.AdvertierResponse;
import com.affiliatelink.profile.dto.AdvertiserRequest;
import com.affiliatelink.profile.dto.CreatePublisherRequest;
import com.affiliatelink.profile.dto.CreatePublisherResponse;
import com.affiliatelink.security.credentials.Credentials;
import com.affiliatelink.security.credentials.CredentialsRepository;
import com.affiliatelink.security.credentials.Role;
import com.affiliatelink.security.registration.dto.AdvertiserRegistrationRequest;
import com.affiliatelink.security.registration.dto.PublisherRegistrationRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistrationService {

    private final PasswordEncoder passwordEncoder;
    private final ProfileApi profileApi;
    private final CredentialsRepository credentialsRepository;

    public RegistrationService(PasswordEncoder passwordEncoder, ProfileApi profileApi, CredentialsRepository credentialsRepository){
        this.passwordEncoder = passwordEncoder;
        this.profileApi = profileApi;
        this.credentialsRepository = credentialsRepository;
    }

    @Transactional
    public AdvertierResponse registerAdvertiser(AdvertiserRegistrationRequest request){

        AdvertiserRequest profileRequest = new AdvertiserRequest(
                request.email(),
                request.companyName(),
                request.sector(),
                request.website()
        );

        AdvertierResponse profile = profileApi.registerAdvertiser(profileRequest);

        String passwordHashed = passwordEncoder.encode(request.password());

        Credentials credentials = new Credentials(
                profile.id(),
                passwordHashed,
                Role.ADVERTISER
        );

        credentialsRepository.save(credentials);

        return profile;
    }

    @Transactional
    public CreatePublisherResponse registerPublisher(PublisherRegistrationRequest request) {
        var profileRequest = new CreatePublisherRequest(
                request.email(),
                request.firstName(),
                request.lastName(),
                request.niche(),
                request.bio(),
                request.country()
        );

        CreatePublisherResponse profile = profileApi.registerPublisher(profileRequest);
        String passwordHash = passwordEncoder.encode(request.password());

        credentialsRepository.save(
                new Credentials(profile.id(), passwordHash, Role.PUBLISHER)
        );

        return profile;
    }
}
