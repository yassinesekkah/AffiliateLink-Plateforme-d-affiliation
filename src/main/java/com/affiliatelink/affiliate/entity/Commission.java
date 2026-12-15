package com.affiliatelink.affiliate.entity;

import com.affiliatelink.common.exception.BusinessConflictException;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "affiliate_commissions")
public class Commission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false)
    private Long campaignId;

    @Column(name = "click_id")
    private UUID clickId;

    @Column(name = "conversion_id")
    private UUID conversionId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CommissionStatus status;

    @Column(name = "refusal_reason", length = 255)
    private String refusalReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Commission() {
    }

    private Commission(Long campaignId, UUID clickId, UUID conversionId, BigDecimal amount) {
        this.campaignId = campaignId;
        this.clickId = clickId;
        this.conversionId = conversionId;
        this.amount = amount;
        this.status = CommissionStatus.EN_ATTENTE;
        this.createdAt = Instant.now();
    }

    public static Commission forClick(Long campaignId, UUID clickId, BigDecimal amount) {
        return new Commission(campaignId, clickId, null, amount);
    }

    public static Commission forConversion(Long campaignId, UUID conversionId, BigDecimal amount) {
        return new Commission(campaignId, null, conversionId, amount);
    }

    public void validate() {
        requirePending();
        this.status = CommissionStatus.VALIDEE;
    }

    public void refuse(String reason) {
        requirePending();

        if (reason == null || reason.isBlank() || reason.strip().length() > 255) {
            throw new IllegalArgumentException("Le motif doit contenir entre 1 et 255 caractères.");
        }

        this.refusalReason = reason.strip();
        this.status = CommissionStatus.REFUSEE;
    }

    private void requirePending() {
        if (status != CommissionStatus.EN_ATTENTE) {
            throw new BusinessConflictException("Cette commission a déjà été traitée.");
        }
    }
}