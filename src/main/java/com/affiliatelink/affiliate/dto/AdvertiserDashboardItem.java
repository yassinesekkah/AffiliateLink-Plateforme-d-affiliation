package com.affiliatelink.affiliate.dto;

import java.math.BigDecimal;

public record AdvertiserDashboardItem(
        Long campaignId,
        String campaignName,
        long billableClicks,
        long nonBillableClicks,
        long conversionCount,
        BigDecimal pendingCommissions,
        BigDecimal approvedCommissions,
        BigDecimal refusedCommissions,
        BigDecimal totalBudget,
        BigDecimal committedBudget
) {}
