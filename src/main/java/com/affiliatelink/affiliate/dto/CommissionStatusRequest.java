package com.affiliatelink.affiliate.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CommissionStatusRequest(
        @NotNull Decision status,
        @Size(max = 255) String reason
) {
    public enum Decision {
        VALIDEE,
        REFUSEE
    }

    @AssertTrue(message = "Un motif est obligatoire pour un refus et réservé au refus.")
    public boolean isReasonValid() {
        if (status == null) {
            return true;
        }
        if (status == Decision.REFUSEE) {
            return reason != null && !reason.isBlank();
        }
        return reason == null;
    }
}