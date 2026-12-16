UPDATE affiliate_participations p
SET active = FALSE
FROM offer_campaigns c
WHERE p.campaign_id = c.id
  AND p.active = TRUE
  AND c.status IN ('PAUSED', 'ENDED');
