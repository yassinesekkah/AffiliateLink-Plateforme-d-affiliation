package com.affiliatelink.security.postback;

import com.affiliatelink.profile.AdvertiserVerification;
import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.security.authentication.JwtService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
public class PostbackTokenService {

    public static final String WRITE_AUTHORITY = "SCOPE_" + JwtService.POSTBACK_SCOPE;
    private static final Duration TOKEN_LIFETIME = Duration.ofDays(30);

    private final PostbackTokenRepository repository;
    private final ProfileApi profiles;
    private final JwtService jwtService;

    public PostbackTokenService(PostbackTokenRepository repository, ProfileApi profiles, JwtService jwtService) {
        this.repository = repository;
        this.profiles = profiles;
        this.jwtService = jwtService;
    }

    @Transactional
    public IssuedToken issueFor(Long advertiserId) {
        if (profiles.verifyAdvertiser(advertiserId) != AdvertiserVerification.ACTIVE) {
            throw new AccessDeniedException("Seul un advertiser actif peut créer un token postback.");
        }

        UUID jti = UUID.randomUUID();
        Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt = issuedAt.plus(TOKEN_LIFETIME);
        String token = jwtService.generatePostbackToken(advertiserId, jti, issuedAt, expiresAt);

        repository.save(new PostbackToken(jti, advertiserId, issuedAt, expiresAt));
        return new IssuedToken(jti, token, expiresAt);
    }

    @Transactional(readOnly = true)
    public Long authenticate(String token) {
        var claims = jwtService.parsePostbackToken(token);
        UUID jti = UUID.fromString(claims.getId());
        Long advertiserId = Long.valueOf(claims.getSubject());
        Instant now = Instant.now();

        repository.findById(jti)
                .filter(stored -> stored.belongsTo(advertiserId) && stored.isUsableAt(now))
                .orElseThrow(() -> new BadCredentialsException("Token postback refusé."));

        if (profiles.verifyAdvertiser(advertiserId) != AdvertiserVerification.ACTIVE) {
            throw new BadCredentialsException("Token postback refusé.");
        }
        return advertiserId;
    }

    public record IssuedToken(UUID jti, String token, Instant expiresAt) {
    }
}
