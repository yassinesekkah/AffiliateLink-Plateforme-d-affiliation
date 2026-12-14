package com.affiliatelink.security.postback;

import com.affiliatelink.profile.AdvertiserVerification;
import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.security.authentication.JwtService;
import io.jsonwebtoken.IncorrectClaimException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PostbackTokenServiceTest {

    private final PostbackTokenRepository repository = mock(PostbackTokenRepository.class);
    private final ProfileApi profiles = mock(ProfileApi.class);
    private final SecretKey key = Jwts.SIG.HS256.key().build();
    private final JwtService jwtService = new JwtService(Base64.getEncoder().encodeToString(key.getEncoded()));
    private final PostbackTokenService service = new PostbackTokenService(repository, profiles, jwtService);

    @Test
    void storesTheSameJtiAndExpiryAsTheSignedPostbackToken() {
        when(profiles.verifyAdvertiser(7L)).thenReturn(AdvertiserVerification.ACTIVE);

        var issued = service.issueFor(7L);
        var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(issued.token()).getPayload();
        var stored = ArgumentCaptor.forClass(PostbackToken.class);
        verify(repository).save(stored.capture());

        assertThat(claims.getIssuer()).isEqualTo("affiliatelink-postback");
        assertThat(claims.get("scope", String.class)).isEqualTo("postback:write");
        assertThat(claims.getSubject()).isEqualTo("7");
        assertThat(claims.getId()).isEqualTo(issued.jti().toString());
        assertThat(claims.getExpiration().toInstant()).isEqualTo(issued.expiresAt());
        assertThat(Duration.between(claims.getIssuedAt().toInstant(), issued.expiresAt()))
                .isEqualTo(Duration.ofDays(30));
        assertThat(stored.getValue()).extracting("jti", "advertiserId", "createdAt", "expiresAt", "revokedAt")
                .containsExactly(issued.jti(), 7L, claims.getIssuedAt().toInstant(), issued.expiresAt(), null);
        assertThatThrownBy(() -> jwtService.extractUsername(issued.token()))
                .isInstanceOf(IncorrectClaimException.class);
    }

    @Test
    void rejectsAnInactiveAdvertiserWithoutSavingAToken() {
        when(profiles.verifyAdvertiser(7L)).thenReturn(AdvertiserVerification.INACTIVE);

        assertThatThrownBy(() -> service.issueFor(7L)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsInvalidJwtBeforeConsultingTheRepository() {
        Instant now = Instant.now();
        assertThatThrownBy(() -> service.authenticate(signedToken(
                key, "postback:read", now.plusSeconds(60)))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> service.authenticate(signedToken(
                key, "postback:write", now.minusSeconds(60)))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> service.authenticate(signedToken(
                Jwts.SIG.HS256.key().build(), "postback:write", now.plusSeconds(60))))
                .isInstanceOf(JwtException.class);
        verifyNoInteractions(repository, profiles);
    }

    private String signedToken(SecretKey signingKey, String scope, Instant expiry) {
        return Jwts.builder()
                .issuer("affiliatelink-postback")
                .subject("7")
                .id(UUID.randomUUID().toString())
                .claim("scope", scope)
                .expiration(Date.from(expiry))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }
}
