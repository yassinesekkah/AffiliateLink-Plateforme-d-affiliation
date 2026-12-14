package com.affiliatelink.affiliate.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "affiliate_clicks")
public class AffiliateClick {

    @Id
    private UUID id;

    @Column(name = "participation_id", nullable = false)
    private Long participationId;

    @Column(name = "ip_hash", nullable = false, length = 64)
    private String ipHash;

    @Column(nullable = false)
    private boolean billable;

    @Column(name = "clicked_at", nullable = false)
    private Instant clickedAt;

    protected AffiliateClick() {
    }

    public AffiliateClick(UUID id, Long participationId, String ipHash,
                          boolean billable, Instant clickedAt) {
        this.id = id;
        this.participationId = participationId;
        this.ipHash = ipHash;
        this.billable = billable;
        this.clickedAt = clickedAt;
    }

    public Long getParticipationId() {
        return participationId;
    }

    public Instant getClickedAt() {
        return clickedAt;
    }
}
