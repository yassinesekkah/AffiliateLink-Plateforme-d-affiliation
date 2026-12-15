package com.affiliatelink.affiliate.dto;

import com.affiliatelink.affiliate.entity.ConversionType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.UUID;

public record PostbackRequest(
        @NotNull UUID clickId,
        @NotBlank @Size(max = 255) String orderId,
        @NotNull ConversionType type,
        @Positive @Digits(integer = 10, fraction = 2) BigDecimal saleAmount
) {
}
