package com.affiliatelink.affiliate.service;

import com.affiliatelink.affiliate.config.AffiliateProperties;
import com.affiliatelink.affiliate.dto.ConversionResponse;
import com.affiliatelink.affiliate.dto.PostbackRequest;
import com.affiliatelink.affiliate.entity.Conversion;
import com.affiliatelink.affiliate.metrics.PostbackMetrics.Attempt;
import com.affiliatelink.affiliate.logging.PostbackLog.RefusalReason;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Service
public class ConversionService {

    private final AffiliateProperties properties;

    private final ConversionRepository conversions;
    private final AffiliateClickRepository clicks;
    private final ParticipationRepository participations;
    private final OfferApi offers;
    private final CommissionService commissions;

    public ConversionService(ConversionRepository conversions, AffiliateClickRepository clicks,
                             ParticipationRepository participations, OfferApi offers, CommissionService commissions,
                             AffiliateProperties properties) {
        this.properties = properties;
        this.conversions = conversions;
        this.clicks = clicks;
        this.participations = participations;
        this.offers = offers;
        this.commissions = commissions;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result register(Long advertiserId, PostbackRequest request, Attempt attempt) {
        var existing = conversions.findByAdvertiserIdAndOrderId(advertiserId, request.orderId());
        if (existing.isPresent()) {
            return replay(existing.get(), request, attempt);
        }

        var click = clicks.findById(request.clickId())
                .orElseThrow(() -> {
                    attempt.refused(RefusalReason.CLIC_INCONNU);
                    return new ResourceNotFoundException("Clic introuvable.");
                });
        var participation = participations.findById(click.getParticipationId())
                .orElseThrow(() -> {
                    attempt.refused(RefusalReason.PARTICIPATION_INTROUVABLE);
                    return new ResourceNotFoundException("Participation introuvable.");
                });
        var campaign = offers.findCampaignForPostback(participation.getCampaignId())
                .orElseThrow(() -> {
                    attempt.refused(RefusalReason.CAMPAGNE_INTROUVABLE);
                    return new ResourceNotFoundException("Campagne introuvable.");
                });
        if (!advertiserId.equals(campaign.advertiserId())) {
            attempt.refused(RefusalReason.AUTRE_MARQUE);
            throw new AccessDeniedException("Cette campagne appartient à un autre advertiser.");
        }

        Instant now = Instant.now();
        if (click.getClickedAt().isBefore(now.minus(properties.getAttributionWindow()))) {
            attempt.refused(RefusalReason.FENETRE_DEPASSEE);
            throw new BusinessConflictException("La fenêtre d'attribution est dépassée.");
        }
        boolean acceptedType = switch (request.type()) {
            case SIGNUP -> campaign.acceptsSignup();
            case SALE -> campaign.acceptsSale();
        };
        if (!acceptedType) {
            attempt.refused(RefusalReason.TYPE_INCOMPATIBLE);
            throw new BusinessConflictException("Type de conversion incompatible avec la campagne.");
        }

        int inserted = conversions.insertIfAbsent(
                UUID.randomUUID(),
                advertiserId,
                request.clickId(),
                request.orderId(),
                request.type().name(),
                request.saleAmount(),
                now
        );

        var stored = conversions.findByAdvertiserIdAndOrderId(
                advertiserId, request.orderId()).orElseThrow();

        if (inserted == 0) {
            return replay(stored, request, attempt);
        }

        commissions.recordConversion(
                participation.getCampaignId(),
                stored.getId(),
                stored.getSaleAmount(),
                stored.getType(),
                attempt
        );

        return new Result(toResponse(stored), true);
    }

    private Result replay(Conversion stored, PostbackRequest request, Attempt attempt) {
        if (!stored.getClickId().equals(request.clickId())
                || stored.getType() != request.type()
                || !sameAmount(stored.getSaleAmount(), request.saleAmount())) {
            attempt.refused(RefusalReason.COMMANDE_INCOMPATIBLE);
            throw new BusinessConflictException(
                    "Cet orderId est déjà associé à une autre déclaration.");
        }
        return new Result(toResponse(stored), false);
    }

    private ConversionResponse toResponse(Conversion stored) {
        return new ConversionResponse(stored.getId(), stored.getClickId(), stored.getOrderId(),
                stored.getType(), stored.getCreatedAt());
    }

    private boolean sameAmount(BigDecimal stored, BigDecimal requested) {
        if (stored == null) {
            return requested == null;
        }
        return requested != null && stored.compareTo(requested) == 0;
    }

    public record Result(ConversionResponse conversion, boolean created) {
    }
}
