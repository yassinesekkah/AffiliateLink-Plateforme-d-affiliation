package com.affiliatelink.security.authentication;

import io.jsonwebtoken.Jwts;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Service
public class JwtTokenService {

    private final SecretKey signingKey;

    public JwtTokenService(SecretKey signingKey) {
        this.signingKey = signingKey;
    }

    public String issueAccessToken(Long profileId, List<String> roles) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer("affiliatelink")
                .subject(profileId.toString())
                .issuedAt(Date.from(now))
                .id(UUID.randomUUID().toString())
                .expiration(Date.from(now.plusSeconds(600)))
                .claim("roles", roles)
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }
}