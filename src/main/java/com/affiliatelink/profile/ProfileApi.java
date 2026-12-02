package com.affiliatelink.profile;

import com.affiliatelink.profile.dto.AdvertierResponse;
import com.affiliatelink.profile.dto.AdvertiserRequest;

public interface ProfileApi {

    AdvertiserVerification verifyAdvertiser (Long advertiserId);

    AdvertierResponse registerAdvertiser(AdvertiserRequest advertiserRequest);
}
