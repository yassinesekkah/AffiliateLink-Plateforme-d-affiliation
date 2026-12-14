package com.affiliatelink.affiliate.dto;

import com.affiliatelink.affiliate.entity.ConversionType;

import java.time.Instant;
import java.util.UUID;

public record ConversionResponse(UUID id, UUID clickId, String orderId, ConversionType type, Instant createdAt) {
}
