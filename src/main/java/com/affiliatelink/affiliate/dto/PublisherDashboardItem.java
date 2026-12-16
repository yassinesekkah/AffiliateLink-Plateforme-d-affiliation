package com.affiliatelink.affiliate.dto;

import java.math.BigDecimal;
import java.util.List;

public record PublisherDashboardItem(
        Long participationId,
        Long campaignId,
        long billableClicks,
        long nonBillableClicks,
        long conversionCount,
        BigDecimal pendingCommissions,
        BigDecimal approvedCommissions,
        BigDecimal refusedCommissions,
        List<RefusedCommissionItem> refusedCommissionDetails
) {
    public record RefusedCommissionItem(Long commissionId, BigDecimal amount, String reason) {}
}
