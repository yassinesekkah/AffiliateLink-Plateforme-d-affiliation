package com.affiliatelink.affiliate.controller;

import com.affiliatelink.affiliate.dto.ConversionResponse;
import com.affiliatelink.affiliate.dto.PostbackRequest;
import com.affiliatelink.affiliate.logging.PostbackLog;
import com.affiliatelink.affiliate.service.ConversionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PostbackController {

    private final ConversionService conversions;

    public PostbackController(ConversionService conversions) {
        this.conversions = conversions;
    }

    @PostMapping("/api/v1/postbacks")
    public ResponseEntity<ConversionResponse> declareConversion(
            @AuthenticationPrincipal Long advertiserId,
            @Valid @RequestBody PostbackRequest request) {
        if (advertiserId == null) {
            throw new AuthenticationCredentialsNotFoundException("Advertiser non authentifié.");
        }

        var result = conversions.register(advertiserId, request);
        PostbackLog.processed(result.created());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(result.conversion());
    }
}
