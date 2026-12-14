package com.affiliatelink.affiliate.dto;

import com.affiliatelink.affiliate.entity.ConversionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record PostbackRequest(
        @NotNull UUID clickId,
        @NotBlank @Size(max = 255) String orderId,
        @NotNull ConversionType type
) {
}
