package com.affiliatelink.affiliate.service;

import com.affiliatelink.affiliate.dto.PublisherDashboardItem;
import com.affiliatelink.affiliate.dto.PublisherDashboardItem.RefusedCommissionItem;
import com.affiliatelink.affiliate.entity.Participation;
import com.affiliatelink.affiliate.repository.AffiliateClickRepository;
import com.affiliatelink.affiliate.repository.CommissionRepository;
import com.affiliatelink.affiliate.repository.CommissionRepository.CommissionTotals;
import com.affiliatelink.affiliate.repository.ConversionRepository;
import com.affiliatelink.affiliate.repository.ParticipationClickStats;
import com.affiliatelink.affiliate.repository.ParticipationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class PublisherDashboardService {

    private final ParticipationRepository participations;
    private final AffiliateClickRepository clicks;
    private final ConversionRepository conversions;
    private final CommissionRepository commissions;

    public PublisherDashboardService(
            ParticipationRepository participations,
            AffiliateClickRepository clicks,
            ConversionRepository conversions,
            CommissionRepository commissions
    ) {
        this.participations = participations;
        this.clicks = clicks;
        this.conversions = conversions;
        this.commissions = commissions;
    }

    @Transactional(readOnly = true)
    public Page<PublisherDashboardItem> getDashboard(Long publisherId, Pageable pageable) {
        var page = participations.findAllByPublisherId(publisherId, pageable);
        Map<Long, ParticipationClickStats> statsByParticipation = new HashMap<>();
        Map<Long, Long> conversionCountsByParticipation = new HashMap<>();
        Map<Long, CommissionTotals> commissionsByParticipation = new HashMap<>();
        Map<Long, List<RefusedCommissionItem>> refusalsByParticipation = new HashMap<>();

        if (page.hasContent()) {
            var participationIds = page.getContent().stream()
                    .map(Participation::getId)
                    .toList();

            for (var stats : clicks.analyzeByParticipationIds(participationIds)) {
                statsByParticipation.put(stats.getParticipationId(), stats);
            }

            for (var stats : conversions.countByParticipationIds(participationIds)) {
                conversionCountsByParticipation.put(
                        stats.getParticipationId(),
                        stats.getConversionCount()
                );
            }
            for (var totals : commissions.summarizeByParticipationIds(participationIds)) {
                commissionsByParticipation.put(totals.getGroupId(), totals);
            }
            for (var refusal : commissions.findRefusedByParticipationIds(participationIds)) {
                refusalsByParticipation.computeIfAbsent(refusal.getParticipationId(), id -> new ArrayList<>())
                        .add(new RefusedCommissionItem(refusal.getCommissionId(), refusal.getAmount(), refusal.getReason()));
            }
        }

        return page.map(participation -> {
            var stats = statsByParticipation.get(participation.getId());
            var totals = commissionsByParticipation.get(participation.getId());

            return new PublisherDashboardItem(
                    participation.getId(),
                    participation.getCampaignId(),
                    stats == null ? 0L : stats.getBillableClicks(),
                    stats == null ? 0L : stats.getNonBillableClicks(),
                    conversionCountsByParticipation.getOrDefault(participation.getId(), 0L),
                    totals == null ? BigDecimal.ZERO : totals.getPending(),
                    totals == null ? BigDecimal.ZERO : totals.getApproved(),
                    totals == null ? BigDecimal.ZERO : totals.getRefused(),
                    refusalsByParticipation.getOrDefault(participation.getId(), List.of())
            );
        });
    }
}
