package com.affiliatelink.affiliate.service;

import com.affiliatelink.affiliate.dto.ConversionResponse;
import com.affiliatelink.affiliate.dto.PostbackRequest;
import com.affiliatelink.affiliate.entity.Conversion;
import com.affiliatelink.affiliate.repository.AffiliateClickRepository;
import com.affiliatelink.affiliate.repository.ConversionRepository;
import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.common.exception.BusinessConflictException;
import com.affiliatelink.common.exception.ResourceNotFoundException;
import com.affiliatelink.offer.OfferApi;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
public class ConversionService {

    private static final Duration ATTRIBUTION_WINDOW = Duration.ofDays(30);

    private final ConversionRepository conversions;
    private final AffiliateClickRepository clicks;
    private final ParticipationRepository participations;
    private final OfferApi offers;

    public ConversionService(ConversionRepository conversions, AffiliateClickRepository clicks,
                             ParticipationRepository participations, OfferApi offers) {
        this.conversions = conversions;
        this.clicks = clicks;
        this.participations = participations;
        this.offers = offers;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result register(Long advertiserId, PostbackRequest request) {
        var existing = conversions.findByAdvertiserIdAndOrderId(advertiserId, request.orderId());
        if (existing.isPresent()) {
            return replay(existing.get(), request);
        }

        var click = clicks.findById(request.clickId())
                .orElseThrow(() -> new ResourceNotFoundException("Clic introuvable."));
        var participation = participations.findById(click.getParticipationId())
                .orElseThrow(() -> new ResourceNotFoundException("Participation introuvable."));
        var campaign = offers.findCampaignForPostback(participation.getCampaignId())
                .orElseThrow(() -> new ResourceNotFoundException("Campagne introuvable."));
        if (!advertiserId.equals(campaign.advertiserId())) {
            throw new AccessDeniedException("Cette campagne appartient à un autre advertiser.");
        }

        Instant now = Instant.now();
        if (click.getClickedAt().isBefore(now.minus(ATTRIBUTION_WINDOW))) {
            throw new BusinessConflictException("La fenêtre d'attribution est dépassée.");
        }
        boolean acceptedType = switch (request.type()) {
            case SIGNUP -> campaign.acceptsSignup();
            case SALE -> campaign.acceptsSale();
        };
        if (!acceptedType) {
            throw new BusinessConflictException("Type de conversion incompatible avec la campagne.");
        }

        int inserted = conversions.insertIfAbsent(UUID.randomUUID(), advertiserId, request.clickId(),
                request.orderId(), request.type().name(), now);
        var stored = conversions.findByAdvertiserIdAndOrderId(advertiserId, request.orderId()).orElseThrow();
        return inserted == 1 ? new Result(toResponse(stored), true) : replay(stored, request);
    }

    private Result replay(Conversion stored, PostbackRequest request) {
        if (!stored.getClickId().equals(request.clickId()) || stored.getType() != request.type()) {
            throw new BusinessConflictException("Cet orderId est déjà associé à une autre déclaration.");
        }
        return new Result(toResponse(stored), false);
    }

    private ConversionResponse toResponse(Conversion stored) {
        return new ConversionResponse(stored.getId(), stored.getClickId(), stored.getOrderId(),
                stored.getType(), stored.getCreatedAt());
    }

    public record Result(ConversionResponse conversion, boolean created) {
    }
}
