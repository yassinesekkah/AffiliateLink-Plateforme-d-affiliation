package com.affiliatelink.security.registration;

import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.profile.dto.AdvertierResponse;
import com.affiliatelink.profile.dto.AdvertiserRequest;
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
}
