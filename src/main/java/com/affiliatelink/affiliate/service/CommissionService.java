package com.affiliatelink.affiliate.service;

import com.affiliatelink.affiliate.entity.Commission;
import com.affiliatelink.affiliate.entity.CommissionStatus;
import com.affiliatelink.affiliate.entity.ConversionType;
import com.affiliatelink.affiliate.metrics.PostbackMetrics.Attempt;
import com.affiliatelink.affiliate.logging.PostbackLog.RefusalReason;
import com.affiliatelink.affiliate.repository.CommissionRepository;
import com.affiliatelink.common.BudgetEpuise;
import com.affiliatelink.common.CommittedCounters;
import com.affiliatelink.common.exception.BusinessConflictException;
import com.affiliatelink.common.exception.ResourceNotFoundException;
import com.affiliatelink.offer.OfferApi;
import com.affiliatelink.offer.OfferApi.CommissionTerms;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;


@Service
public class CommissionService {

    private final CommissionRepository commissions;
    private final OfferApi offers;
    private final ApplicationEventPublisher events;

    private final CommittedCounters counters;

    public CommissionService(CommissionRepository commissions, OfferApi offers, ApplicationEventPublisher events,
                             CommittedCounters counters) {
        this.counters = counters;
        this.commissions = commissions;
        this.offers = offers;
        this.events = events;
    }

    @Transactional
    public void recordBillableClick(Long campaignId, UUID clickId) {
        CommissionTerms terms = lockActiveCampaign(campaignId);

        if (!terms.payPerClick() || commissions.existsByClickId(clickId)) {
            return;
        }

        BigDecimal amount = terms.payoutValue();
        BigDecimal remaining = remainingBudget(campaignId, terms.budget());
        if (remaining.compareTo(amount) >= 0) {
            commissions.save(Commission.forClick(campaignId, clickId, amount));
            counters.increment("affiliate.commissions", "modele", "CPC");
            publishIfExhausted(campaignId, terms, remaining.subtract(amount));
        }
    }

    @Transactional
    public void recordConversion(Long campaignId, UUID conversionId, BigDecimal saleAmount,
                                 ConversionType type, Attempt attempt) {
        CommissionTerms terms;
        try {
            terms = lockActiveCampaign(campaignId);
        } catch (ResourceNotFoundException exception) {
            attempt.refused(RefusalReason.CAMPAGNE_INTROUVABLE);
            throw exception;
        } catch (BusinessConflictException exception) {
            attempt.refused(RefusalReason.CAMPAGNE_INACTIVE);
            throw exception;
        }

        if (commissions.existsByConversionId(conversionId)) {
            return;
        }
        if (terms.payPerClick()) {
            attempt.refused(RefusalReason.TYPE_INCOMPATIBLE);
            throw new BusinessConflictException("Une campagne CPC rémunère les clics facturables.");
        }

        BigDecimal amount = terms.payoutValue();
        if (terms.percentage()) {
            if (saleAmount == null || saleAmount.signum() <= 0) {
                attempt.refused(RefusalReason.MONTANT_VENTE_REQUIS);
                throw new BusinessConflictException("Le montant de vente est requis pour une campagne CPA_PERCENT.");
            }
            amount = saleAmount.multiply(terms.payoutValue())
                    .movePointLeft(2)
                    .setScale(2, RoundingMode.HALF_UP);
        }

        if (amount.signum() < 0 || (amount.signum() == 0 && !terms.percentage())) {
            attempt.refused(RefusalReason.MONTANT_COMMISSION_INVALIDE);
            throw new BusinessConflictException("Montant de commission invalide.");
        }
        BigDecimal remaining = remainingBudget(campaignId, terms.budget());
        if (remaining.compareTo(amount) < 0) {
            attempt.refused(RefusalReason.BUDGET_EPUISE);
            throw new BusinessConflictException("Budget de campagne insuffisant.");
        }

        commissions.save(Commission.forConversion(campaignId, conversionId, amount));
        counters.increment("affiliate.commissions", "modele", type == ConversionType.SIGNUP ? "CPL" : "CPA");
        if (amount.signum() > 0) {
            publishIfExhausted(campaignId, terms, remaining.subtract(amount));
        }
    }

    private CommissionTerms lockCampaign(Long campaignId) {
        return offers.lockCampaignForCommission(campaignId)
                .orElseThrow(() -> new ResourceNotFoundException("Campagne introuvable."));
    }

    private CommissionTerms lockActiveCampaign(Long campaignId) {
        var terms = lockCampaign(campaignId);
        if (!terms.active()) {
            throw new BusinessConflictException("La campagne n'est pas active.");
        }
        return terms;
    }

    private BigDecimal remainingBudget(Long campaignId, BigDecimal budget) {
        BigDecimal reserved = commissions.sumReservedByCampaignId(
                campaignId, List.of(CommissionStatus.EN_ATTENTE, CommissionStatus.VALIDEE));
        return budget.subtract(reserved);
    }

    private void publishIfExhausted(Long campaignId, CommissionTerms terms, BigDecimal remainingAfter) {
        boolean exhausted = terms.percentage()
                ? remainingAfter.signum() == 0
                : remainingAfter.compareTo(terms.payoutValue()) < 0;
        if (exhausted) {
            events.publishEvent(new BudgetEpuise(campaignId));
        }
    }


    @Transactional
    public void validate(Long advertiserId, Long commissionId) {
        loadOwnedCommissionForDecision(advertiserId, commissionId).validate();
        counters.increment("affiliate.commissions.decisions", "decision", "validee");
    }

    @Transactional
    public void refuse(Long advertiserId, Long commissionId, String reason) {
        loadOwnedCommissionForDecision(advertiserId, commissionId).refuse(reason);
        counters.increment("affiliate.commissions.decisions", "decision", "refusee");
    }

    private Commission loadOwnedCommissionForDecision(Long advertiserId, Long commissionId) {
        Long campaignId = commissions.findCampaignIdByCommissionId(commissionId)
                .orElseThrow(() -> new ResourceNotFoundException("Commission introuvable."));

        lockCampaign(campaignId);

        var campaign = offers.findCampaignForPostback(campaignId)
                .orElseThrow(() -> new ResourceNotFoundException("Campagne introuvable."));

        if (!advertiserId.equals(campaign.advertiserId())) {
            throw new AccessDeniedException("Cette campagne appartient à un autre advertiser.");
        }

        return commissions.findById(commissionId)
                .orElseThrow(() -> new ResourceNotFoundException("Commission introuvable."));
    }
}
