package com.affiliatelink.security.refresh;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "security_refresh_sessions")
public class RefreshSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected RefreshSession() {
    }

    Long profileId() {
        return profileId;
    }

    boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    void rotate(String newTokenHash, Instant newExpiry) {
        tokenHash = newTokenHash;
        expiresAt = newExpiry;
    }

    public RefreshSession(Long profileId, String tokenHash, Instant expiresAt) {
        this.profileId = profileId;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
    }
}
