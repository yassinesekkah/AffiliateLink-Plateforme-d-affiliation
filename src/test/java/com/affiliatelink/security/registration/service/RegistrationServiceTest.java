package com.affiliatelink.security.registration.service;

import com.affiliatelink.common.exception.EmailAlreadyExistsException;
import com.affiliatelink.profile.Niche;
import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.profile.dto.AdvertierResponse;
import com.affiliatelink.profile.dto.AdvertiserRequest;
import com.affiliatelink.profile.dto.CreatePublisherRequest;
import com.affiliatelink.profile.dto.CreatePublisherResponse;
import com.affiliatelink.profile.entity.AccountStatus;
import com.affiliatelink.security.credentials.Credentials;
import com.affiliatelink.security.credentials.CredentialsRepository;
import com.affiliatelink.security.credentials.Role;
import com.affiliatelink.security.registration.dto.AdvertiserRegistrationRequest;
import com.affiliatelink.security.registration.dto.PublisherRegistrationRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegistrationServiceTest {

    private static final String EMAIL = "registration@example.com";
    private static final String PASSWORD = "registration-test-password";
    private static final String HASH = "encoded-password";

    @Mock PasswordEncoder passwordEncoder;
    @Mock ProfileApi profileApi;
    @Mock CredentialsRepository credentialsRepository;
    @InjectMocks RegistrationService registrationService;

    @Test
    void registersAdvertiserWithEncodedPasswordAndProfileId() {
        var response = new AdvertierResponse(21L, EMAIL, "Company", null, null, AccountStatus.PENDING, null);
        when(profileApi.registerAdvertiser(new AdvertiserRequest(EMAIL, "Company", null, null)))
                .thenReturn(response);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);

        assertThat(registrationService.registerAdvertiser(
                new AdvertiserRegistrationRequest(EMAIL, PASSWORD, "Company", null, null))).isEqualTo(response);
        assertSavedCredentials(21L, Role.ADVERTISER);
    }

    @Test
    void registersPublisherWithEncodedPasswordAndProfileId() {
        var response = new CreatePublisherResponse(
                42L, EMAIL, "First", "Last", Niche.GAMING, null, null, AccountStatus.PENDING, null);
        when(profileApi.registerPublisher(new CreatePublisherRequest(EMAIL, "First", "Last", Niche.GAMING, null, null)))
                .thenReturn(response);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);

        assertThat(registrationService.registerPublisher(new PublisherRegistrationRequest(
                EMAIL, PASSWORD, "First", "Last", Niche.GAMING, null, null))).isEqualTo(response);
        assertSavedCredentials(42L, Role.PUBLISHER);
    }

    @Test
    void duplicateEmailDoesNotCreateCredentials() {
        when(profileApi.registerAdvertiser(new AdvertiserRequest(EMAIL, "Company", null, null)))
                .thenThrow(new EmailAlreadyExistsException("Email deja utilise"));

        assertThrows(EmailAlreadyExistsException.class, () -> registrationService.registerAdvertiser(
                new AdvertiserRegistrationRequest(EMAIL, PASSWORD, "Company", null, null)));
        verifyNoInteractions(passwordEncoder, credentialsRepository);
    }

    private void assertSavedCredentials(long profileId, Role role) {
        var captor = ArgumentCaptor.forClass(Credentials.class);
        verify(credentialsRepository).save(captor.capture());
        assertThat(captor.getValue()).extracting("profileId", "passwordHash", "role")
                .containsExactly(profileId, HASH, role);
    }
}
