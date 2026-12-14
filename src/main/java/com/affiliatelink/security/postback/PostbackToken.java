package com.affiliatelink.security.postback;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "security_postback_tokens")
public class PostbackToken {

    @Id
    private UUID jti;

    @Column(name = "advertiser_id", nullable = false)
    private Long advertiserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected PostbackToken() {
    }

    public PostbackToken(UUID jti, Long advertiserId,
                         Instant createdAt, Instant expiresAt) {
        this.jti = jti;
        this.advertiserId = advertiserId;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public boolean isUsableAt(Instant now) {
        return revokedAt == null && expiresAt.isAfter(now);
    }

    public boolean belongsTo(Long advertiserId) {
        return this.advertiserId.equals(advertiserId);
    }
}
