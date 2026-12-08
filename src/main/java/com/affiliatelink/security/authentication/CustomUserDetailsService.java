package com.affiliatelink.security.authentication;

import com.affiliatelink.profile.AccountForLogin;
import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.security.credentials.CredentialsRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class CustomUserDetailsService implements UserDetailsService {
    private static final String BCRYPT_PREFIX = "{bcrypt}";
    private final ProfileApi profiles;
    private final CredentialsRepository credentials;

    public CustomUserDetailsService(ProfileApi profiles, CredentialsRepository credentials) {
        this.profiles = profiles;
        this.credentials = credentials;
    }

    @Override
    public ProfileUser loadUserByUsername(String email) {
        return loadUser(profiles.findAccountByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("Compte introuvable")));
    }

    public ProfileUser loadUserByProfileId(Long profileId) {
        return loadUser(profiles.findAccountById(profileId)
                .orElseThrow(() -> new UsernameNotFoundException("Compte introuvable")));
    }

    private ProfileUser loadUser(AccountForLogin account) {
        var credential = credentials.findByProfileId(account.profileId())
                .orElseThrow(() -> new UsernameNotFoundException("Compte introuvable"));
        String hash = credential.getPasswordHash();
        if (hash.startsWith(BCRYPT_PREFIX)) {
            hash = hash.substring(BCRYPT_PREFIX.length());
        }
        return new ProfileUser(account.profileId(), account.email(), hash,
                account.active(), credential.getRole().name());
    }

    public static final class ProfileUser extends User {
        private final Long profileId;

        public ProfileUser(Long profileId, String email, String passwordHash, boolean enabled, String role) {
            super(email, passwordHash, enabled, true, true, true,
                    List.of(new SimpleGrantedAuthority("ROLE_" + role)));
            this.profileId = profileId;
        }

        public Long getProfileId() {
            return profileId;
        }
    }
}
