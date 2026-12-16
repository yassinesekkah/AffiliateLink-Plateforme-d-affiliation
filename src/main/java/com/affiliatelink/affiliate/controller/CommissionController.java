package com.affiliatelink.affiliate.controller;

import com.affiliatelink.affiliate.dto.CommissionStatusRequest;
import com.affiliatelink.affiliate.service.CommissionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CommissionController {

    private final CommissionService commissions;

    public CommissionController(CommissionService commissions) {
        this.commissions = commissions;
    }

    @PatchMapping("/api/commissions/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateStatus(
            @PathVariable("id") Long commissionId,
            @AuthenticationPrincipal(expression = "profileId") Long advertiserId,
            @Valid @RequestBody CommissionStatusRequest request
    ) {
        switch (request.status()) {
            case VALIDEE -> commissions.validate(advertiserId, commissionId);
            case REFUSEE -> commissions.refuse(advertiserId, commissionId, request.reason());
        }
    }
}
