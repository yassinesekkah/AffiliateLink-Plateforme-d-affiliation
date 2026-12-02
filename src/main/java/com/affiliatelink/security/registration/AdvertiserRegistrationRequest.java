package com.affiliatelink.security.registration;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdvertiserRegistrationRequest(

        @NotBlank @Email String email,
        @NotBlank @Size(min = 8) String password,
        @NotBlank @Size(max=55) String companyName,
        @Size(max = 55) String sector,
        @Size(max = 255) String website
) {


}
