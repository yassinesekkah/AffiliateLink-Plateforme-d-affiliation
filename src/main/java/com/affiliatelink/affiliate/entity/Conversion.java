package com.affiliatelink.affiliate.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "affiliate_conversions")
public class Conversion {

    @Id
    private UUID id;

    @Column(name = "advertiser_id", nullable = false)
    private Long advertiserId;

    @Column(name = "click_id", nullable = false)
    private UUID clickId;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ConversionType type;

    @Column(name = "sale_amount", precision = 12, scale = 2)
    private BigDecimal saleAmount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Conversion() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getClickId() {
        return clickId;
    }

    public String getOrderId() {
        return orderId;
    }

    public ConversionType getType() {
        return type;
    }

    public BigDecimal getSaleAmount() {
        return saleAmount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
