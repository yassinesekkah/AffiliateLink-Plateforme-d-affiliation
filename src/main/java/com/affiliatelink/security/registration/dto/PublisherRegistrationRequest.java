package com.affiliatelink.security.registration.dto;

import com.affiliatelink.profile.Niche;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.nio.charset.StandardCharsets;

public record PublisherRegistrationRequest (

        @Email @NotBlank String email,
        @NotBlank @Size(min = 8) String password,
        @NotBlank @Size(max = 55) String firstName,
        @NotBlank @Size(max = 55) String lastName,
        @NotNull Niche niche,
        @Size(max = 255) String bio,
        @Size(max = 55) String country
) {

    @AssertTrue(message = "Le mot de passe doit faire au maximum 72 octets en UTF-8")
    public boolean isPasswordWithinBcryptLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
