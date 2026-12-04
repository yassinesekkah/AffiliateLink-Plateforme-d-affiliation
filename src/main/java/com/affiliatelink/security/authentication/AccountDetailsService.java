package com.affiliatelink.security.authentication;

import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.security.credentials.CredentialsRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AccountDetailsService implements UserDetailsService {

    private final ProfileApi profileApi;
    private final CredentialsRepository credentialsRepository;

    public AccountDetailsService(ProfileApi profileApi,
                                 CredentialsRepository credentialsRepository) {
        this.profileApi = profileApi;
        this.credentialsRepository = credentialsRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        var account = profileApi.findAccountByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("Compte introuvable"));

        var credentials = credentialsRepository.findByProfileId(account.profileId())
                .orElseThrow(() -> new UsernameNotFoundException("Compte introuvable"));

        return User.withUsername(account.email())
                .password(credentials.getPasswordHash())
                .roles(credentials.getRole().name())
                .disabled(!account.active())
                .build();
    }
}