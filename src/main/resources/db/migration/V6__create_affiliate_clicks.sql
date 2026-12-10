CREATE TABLE affiliate_clicks
(
    id               UUID PRIMARY KEY,
    participation_id BIGINT      NOT NULL REFERENCES affiliate_participations (id),
    ip_hash          VARCHAR(64) NOT NULL,
    billable         BOOLEAN     NOT NULL,
    clicked_at       TIMESTAMPTZ NOT NULL
);