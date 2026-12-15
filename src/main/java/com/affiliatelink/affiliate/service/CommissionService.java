package com.affiliatelink.affiliate.service;

import com.affiliatelink.affiliate.entity.Commission;
import com.affiliatelink.affiliate.repository.CommissionRepository;
import com.affiliatelink.common.BudgetEpuise;
import com.affiliatelink.common.exception.BusinessConflictException;
import com.affiliatelink.common.exception.ResourceNotFoundException;
import com.affiliatelink.offer.OfferApi;
import com.affiliatelink.offer.OfferApi.CommissionTerms;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

@Service
public class CommissionService {

    private final CommissionRepository commissions;
    private final OfferApi offers;
    private final ApplicationEventPublisher events;

    public CommissionService(CommissionRepository commissions, OfferApi offers, ApplicationEventPublisher events) {
        this.commissions = commissions;
        this.offers = offers;
        this.events = events;
    }

    @Transactional
    public void recordBillableClick(Long campaignId, UUID clickId) {
        CommissionTerms terms = lockCampaign(campaignId);

        if (!terms.payPerClick() || commissions.existsByClickId(clickId)) {
            return;
        }

        BigDecimal amount = terms.payoutValue();
        BigDecimal remaining = remainingBudget(campaignId, terms.budget());
        if (remaining.compareTo(amount) >= 0) {
            commissions.save(Commission.forClick(campaignId, clickId, amount));
            publishIfExhausted(campaignId, terms, remaining.subtract(amount));
        }
    }

    @Transactional
    public void recordConversion(Long campaignId, UUID conversionId, BigDecimal saleAmount) {
        CommissionTerms terms = lockCampaign(campaignId);

        if (commissions.existsByConversionId(conversionId)) {
            return;
        }
        if (terms.payPerClick()) {
            throw new BusinessConflictException("Une campagne CPC rémunère les clics facturables.");
        }

        BigDecimal amount = terms.payoutValue();
        if (terms.percentage()) {
            if (saleAmount == null || saleAmount.signum() <= 0) {
                throw new BusinessConflictException("Le montant de vente est requis pour une campagne CPA_PERCENT.");
            }
            amount = saleAmount.multiply(terms.payoutValue())
                    .movePointLeft(2)
                    .setScale(2, RoundingMode.HALF_UP);
        }

        if (amount.signum() < 0 || (amount.signum() == 0 && !terms.percentage())) {
            throw new BusinessConflictException("Montant de commission invalide.");
        }
        BigDecimal remaining = remainingBudget(campaignId, terms.budget());
        if (remaining.compareTo(amount) < 0) {
            throw new BusinessConflictException("Budget de campagne insuffisant.");
        }

        commissions.save(Commission.forConversion(campaignId, conversionId, amount));
        if (amount.signum() > 0) {
            publishIfExhausted(campaignId, terms, remaining.subtract(amount));
        }
    }

    private CommissionTerms lockCampaign(Long campaignId) {
        return offers.lockCampaignForCommission(campaignId)
                .orElseThrow(() -> new ResourceNotFoundException("Campagne introuvable."));
    }

    private BigDecimal remainingBudget(Long campaignId, BigDecimal budget) {
        return budget.subtract(commissions.sumReservedByCampaignId(campaignId));
    }

    private void publishIfExhausted(Long campaignId, CommissionTerms terms, BigDecimal remainingAfter) {
        boolean exhausted = terms.percentage()
                ? remainingAfter.signum() == 0
                : remainingAfter.compareTo(terms.payoutValue()) < 0;
        if (exhausted) {
            events.publishEvent(new BudgetEpuise(campaignId));
        }
    }
}
