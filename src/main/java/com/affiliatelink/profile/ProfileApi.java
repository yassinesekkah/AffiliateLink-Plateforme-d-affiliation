package com.affiliatelink.profile;

import com.affiliatelink.profile.dto.AdvertierResponse;
import com.affiliatelink.profile.dto.AdvertiserRequest;
import com.affiliatelink.profile.dto.CreatePublisherRequest;
import com.affiliatelink.profile.dto.CreatePublisherResponse;

public interface ProfileApi {

    AdvertiserVerification verifyAdvertiser (Long advertiserId);

    AdvertierResponse registerAdvertiser(AdvertiserRequest advertiserRequest);

    CreatePublisherResponse registerPublisher(CreatePublisherRequest request);
}
