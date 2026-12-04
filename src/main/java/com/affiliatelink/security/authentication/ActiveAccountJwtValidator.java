package com.affiliatelink.security.authentication;

import com.affiliatelink.profile.ProfileApi;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class ActiveAccountJwtValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error INVALID_TOKEN =
            new OAuth2Error("invalid_token", "Invalid access token", null);

    private final ProfileApi profileApi;

    public ActiveAccountJwtValidator(ProfileApi profileApi) {
        this.profileApi = profileApi;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        long profileId;
        try {
            profileId = Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException exception) {
            return OAuth2TokenValidatorResult.failure(INVALID_TOKEN);
        }

        if (profileId > 0 && profileApi.isAccountActive(profileId)) {
            return OAuth2TokenValidatorResult.success();
        }

        return OAuth2TokenValidatorResult.failure(INVALID_TOKEN);
    }
}