package com.affiliatelink.affiliate.controller;

import com.affiliatelink.affiliate.dto.AdvertiserDashboardItem;
import com.affiliatelink.affiliate.service.AdvertiserDashboardService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdvertiserDashboardController {

    private final AdvertiserDashboardService dashboard;

    public AdvertiserDashboardController(AdvertiserDashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/api/advertisers/me/dashboard")
    public Page<AdvertiserDashboardItem> getDashboard(
            @AuthenticationPrincipal(expression = "profileId") Long advertiserId,
            @PageableDefault(size = 10, sort = "id", direction = Sort.Direction.DESC)
            Pageable pageable
    ) {
        return dashboard.getDashboard(advertiserId, pageable);
    }
}
