package com.affiliatelink.security.authentication;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {
    public static final String POSTBACK_SCOPE = "postback:write";
    private static final String ISSUER = "affiliatelink";
    private static final String POSTBACK_ISSUER = "affiliatelink-postback";
    private static final Duration ACCESS_TOKEN_LIFETIME = Duration.ofMinutes(15);

    private final String encodedSecret;
    private final SecretKey signingKey;
    private final JwtParser parser;
    private final JwtParser postbackParser;

    public JwtService(@Value("${JWT_SECRET:${AFFILIATELINK_JWT_SECRET}}") String encodedSecret) {
        this.encodedSecret = encodedSecret;
        this.signingKey = getSigningKey();
        this.parser = Jwts.parser()
                .verifyWith(signingKey)
                .sig().clear().add(Jwts.SIG.HS256).and()
                .requireIssuer(ISSUER)
                .build();
        this.postbackParser = Jwts.parser()
                .verifyWith(signingKey)
                .sig().clear().add(Jwts.SIG.HS256).and()
                .requireIssuer(POSTBACK_ISSUER)
                .require("scope", POSTBACK_SCOPE)
                .build();
    }

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(Decoders.BASE64.decode(encodedSecret));
    }

    public String generateToken(Authentication authentication) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(authentication.getName())
                .id(UUID.randomUUID().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ACCESS_TOKEN_LIFETIME)))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public String generatePostbackToken(Long advertiserId, UUID jti, Instant issuedAt, Instant expiresAt) {
        return Jwts.builder()
                .issuer(POSTBACK_ISSUER)
                .subject(advertiserId.toString())
                .id(jti.toString())
                .claim("scope", POSTBACK_SCOPE)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public Claims parsePostbackToken(String token) {
        Claims claims = postbackParser.parseSignedClaims(token).getPayload();
        if (claims.getExpiration() == null || !claims.getExpiration().after(new Date())
                || claims.getId() == null || claims.getSubject() == null) {
            throw new JwtException("Invalid postback token claims");
        }
        return claims;
    }

    private Claims extractAllClaims(String token) {
        Claims claims = parser.parseSignedClaims(token).getPayload();
        if (claims.getExpiration() == null || !claims.getExpiration().after(new Date())) {
            throw new JwtException("Missing or expired access token expiration");
        }
        if (claims.getSubject() == null || claims.getSubject().isBlank()) {
            throw new JwtException("Missing access token subject");
        }
        return claims;
    }

    public String extractUsername(String token) {
        return extractAllClaims(token).getSubject();
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        try {
            return userDetails.getUsername().equals(extractUsername(token));
        } catch (JwtException | IllegalArgumentException exception) {
            return false;
        }
    }
}
