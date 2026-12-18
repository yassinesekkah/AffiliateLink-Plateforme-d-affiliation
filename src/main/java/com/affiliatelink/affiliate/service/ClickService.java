package com.affiliatelink.affiliate.service;

import com.affiliatelink.affiliate.config.AffiliateProperties;
import com.affiliatelink.affiliate.entity.AffiliateClick;
import com.affiliatelink.affiliate.repository.AffiliateClickRepository;
import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.common.CommittedCounters;
import com.affiliatelink.common.exception.ResourceNotFoundException;
import com.affiliatelink.offer.OfferApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

@Service
public class ClickService {

    private final AffiliateProperties properties;

    private final ParticipationRepository participations;
    private final AffiliateClickRepository clicks;
    private final OfferApi offers;
    private final ClickIpHasher ipHasher;
    private final CommissionService commissions;
    private final CommittedCounters counters;

    public ClickService(AffiliateProperties properties, ParticipationRepository participations,
                        AffiliateClickRepository clicks,
                        OfferApi offers,
                        ClickIpHasher ipHasher, CommissionService commissions, CommittedCounters counters) {
        this.counters = counters;
        this.properties = properties;
        this.participations = participations;
        this.clicks = clicks;
        this.offers = offers;
        this.ipHasher = ipHasher;
        this.commissions = commissions;
    }

    @Transactional
    public URI registerClick(String linkCode, String ipAddress) {
        var participation = participations.findByLinkCodeAndActiveTrue(linkCode)
                .orElseThrow(() -> new ResourceNotFoundException("Lien introuvable."));

        String landingUrl = offers.findActiveCampaignLandingUrl(participation.getCampaignId())
                .orElseThrow(() -> new ResourceNotFoundException("Lien indisponible."));

        Instant now = Instant.now();
        Instant cutoff = now.minus(properties.getClickBillingWindow());
        String ipHash = ipHasher.hash(linkCode, ipAddress);

        boolean hasRecentBillableClick =
                clicks.existsByParticipationIdAndIpHashAndBillableTrueAndClickedAtAfter(
                        participation.getId(), ipHash, cutoff);

        boolean billable = !hasRecentBillableClick;
        UUID clickId = UUID.randomUUID();
        URI redirect = buildRedirect(landingUrl, clickId);

        clicks.save(new AffiliateClick(clickId, participation.getId(), ipHash, billable, now));

        if (billable) {
            clicks.flush();
            commissions.recordBillableClick(participation.getCampaignId(), clickId);
        }

        counters.increment("affiliate.clics", "facturable", Boolean.toString(billable));
        return redirect;
    }

    private URI buildRedirect(String landingUrl, UUID clickId) {
        URI destination = URI.create(landingUrl);
        String scheme = destination.getScheme();

        if (destination.getHost() == null
                || !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) {
            throw new ResourceNotFoundException("Lien indisponible.");
        }

        return UriComponentsBuilder.fromUri(destination)
                .replaceQueryParam("aff_click_id", clickId.toString())
                .build(true)
                .toUri();
    }
}
