package com.affiliatelink.profile;

import com.affiliatelink.profile.dto.AdvertierResponse;
import com.affiliatelink.profile.dto.AdvertiserRequest;
import com.affiliatelink.profile.dto.CreatePublisherRequest;
import com.affiliatelink.profile.dto.CreatePublisherResponse;

import java.util.Optional;

public interface ProfileApi {

    AdvertiserVerification verifyAdvertiser (Long advertiserId);

    AdvertierResponse registerAdvertiser(AdvertiserRequest advertiserRequest);

    CreatePublisherResponse registerPublisher(CreatePublisherRequest request);

    Optional<AccountForLogin> findAccountByEmail(String email);

    boolean isAccountActive(Long profileId);
}
