package com.affiliatelink.security.registration.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.nio.charset.StandardCharsets;

public record AdvertiserRegistrationRequest(

        @NotBlank @Email String email,
        @NotBlank @Size(min = 8) String password,
        @NotBlank @Size(max=55) String companyName,
        @Size(max = 55) String sector,
        @Size(max = 255) String website
) {

    @AssertTrue(message = "Le mot de passe doit faire au maximum 72 octets en UTF-8")
    public boolean isPasswordWithinBcryptLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
