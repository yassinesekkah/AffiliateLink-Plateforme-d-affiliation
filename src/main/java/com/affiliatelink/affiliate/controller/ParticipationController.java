package com.affiliatelink.affiliate.controller;

import com.affiliatelink.affiliate.dto.ParticipationResponse;
import com.affiliatelink.affiliate.service.ParticipationService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
public class ParticipationController {

    private final ParticipationService participationService;

    public ParticipationController(ParticipationService participationService) {
        this.participationService = participationService;
    }

    @PostMapping("/api/campaigns/{id}/participations")
    @ResponseStatus(HttpStatus.CREATED)
    public ParticipationResponse joinCampaign(
            @PathVariable Long id,
            @AuthenticationPrincipal(expression = "profileId") Long publisherId
    ) {
        var participation = participationService.joinCampaign(publisherId, id);
        String affiliateLink = ServletUriComponentsBuilder.fromCurrentContextPath()
                .pathSegment("r", participation.getLinkCode())
                .toUriString();
        return new ParticipationResponse(participation.getId(), id, affiliateLink);
    }
}
