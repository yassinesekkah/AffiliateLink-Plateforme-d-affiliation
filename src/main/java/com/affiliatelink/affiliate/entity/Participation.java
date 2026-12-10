package com.affiliatelink.affiliate.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "affiliate_participations")
public class Participation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "publisher_id", nullable = false)
    private Long publisherId;

    @Column(name = "campaign_id", nullable = false)
    private Long campaignId;

    @Column(name = "link_code", nullable = false)
    private String linkCode;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Participation() {
    }

    public Participation(Long publisherId, Long campaignId, String linkCode) {
        this.publisherId = publisherId;
        this.campaignId = campaignId;
        this.linkCode = linkCode;
        this.active = true;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getLinkCode() {
        return linkCode;
    }

    public Long getCampaignId(){
        return campaignId;
    }
}
