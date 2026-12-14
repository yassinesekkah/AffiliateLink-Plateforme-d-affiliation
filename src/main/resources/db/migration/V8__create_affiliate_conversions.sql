CREATE TABLE affiliate_conversions (
    id UUID PRIMARY KEY,
    advertiser_id BIGINT NOT NULL REFERENCES profile_advertisers(id),
    click_id UUID NOT NULL REFERENCES affiliate_clicks(id),
    order_id VARCHAR(255) NOT NULL,
    type VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_conversion_advertiser_order UNIQUE (advertiser_id, order_id)
);
