package com.affiliatelink.security.authentication;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

public class JjwtAccessTokenDecoder implements JwtDecoder {
    private final JwtParser parser;
    private final OAuth2TokenValidator<Jwt> validator;

    public JjwtAccessTokenDecoder(SecretKey signingKey, OAuth2TokenValidator<Jwt> validator) {
        this.parser = Jwts.parser()
                .verifyWith(signingKey)
                .sig().clear().add(Jwts.SIG.HS256).and()
                .clockSkewSeconds(60)
                .build();
        this.validator = validator;
    }

    @Override
    public Jwt decode(String token) {
        Jwt jwt;
        try {
            var signed = parser.parseSignedClaims(token);
            Claims payload = signed.getPayload();
            Map<String, Object> claims = new LinkedHashMap<>(payload);
            Instant issuedAt = instant(payload.getIssuedAt());
            Instant expiresAt = instant(payload.getExpiration());
            if (expiresAt == null) {
                throw new BadJwtException("Access token is missing its expiration");
            }
            putDate(claims, Claims.ISSUED_AT, issuedAt);
            putDate(claims, Claims.EXPIRATION, expiresAt);
            putDate(claims, Claims.NOT_BEFORE, instant(payload.getNotBefore()));
            jwt = new Jwt(token, issuedAt, expiresAt, signed.getHeader(), claims);
        } catch (JwtException | IllegalArgumentException exception) {
            throw new BadJwtException("Invalid access token", exception);
        }

        var result = validator.validate(jwt);
        if (result.hasErrors()) {
            throw new JwtValidationException("Invalid access token", result.getErrors());
        }
        return jwt;
    }

    private static Instant instant(Date date) {
        return date == null ? null : date.toInstant();
    }

    private static void putDate(Map<String, Object> claims, String name, Instant value) {
        if (value != null) {
            claims.put(name, value);
        }
    }
}