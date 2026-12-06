package com.affiliatelink.security.refresh;

import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.security.authentication.JwtTokenService;
import com.affiliatelink.security.authentication.LoginResponse;
import com.affiliatelink.security.credentials.CredentialsRepository;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

@Service
public class RefreshTokenService {
    private static final Duration TOKEN_LIFETIME = Duration.ofDays(7);
    private final SecureRandom random = new SecureRandom();
    private final RefreshSessionRepository repository;

    private final ProfileApi profiles;
    private final CredentialsRepository credentials;
    private final JwtTokenService jwtTokens;

    public RefreshTokenService(RefreshSessionRepository repository, ProfileApi profiles,
                               CredentialsRepository credentials, JwtTokenService jwtTokens) {
        this.repository = repository;
        this.profiles = profiles;
        this.credentials = credentials;
        this.jwtTokens = jwtTokens;
    }

    public String issueFor(Long profileId) {
        String token = generateToken();
        Instant expiresAt = Instant.now().plus(TOKEN_LIFETIME);
        repository.save(new RefreshSession(profileId, hash(token), expiresAt));
        return token;
    }

    @Transactional
    public LoginResponse refresh(String refreshToken) {
        var session = repository.findByTokenHash(hash(refreshToken))
                .orElseThrow(RefreshTokenService::refreshDenied);
        Instant now = Instant.now();
        Long profileId = session.profileId();
        if (session.isExpired(now) || !profiles.isAccountActive(profileId)) {
            throw refreshDenied();
        }
        var account = credentials.findByProfileId(profileId)
                .orElseThrow(RefreshTokenService::refreshDenied);
        String accessToken = jwtTokens.issueAccessToken(profileId, List.of("ROLE_" + account.getRole().name()));
        String replacement = generateToken();
        session.rotate(hash(replacement), now.plus(TOKEN_LIFETIME));
        return new LoginResponse(accessToken, replacement);
    }

    @Transactional
    public void revoke(String refreshToken) {
        repository.findByTokenHash(hash(refreshToken)).ifPresent(repository::delete);
    }

    private static BadCredentialsException refreshDenied() {
        return new BadCredentialsException("Renouvellement refusé");
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String token) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha256.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }
}
