CREATE TABLE security_postback_tokens
(
    jti           UUID PRIMARY KEY,
    advertiser_id BIGINT      NOT NULL REFERENCES profile_advertisers (id),
    created_at    TIMESTAMPTZ NOT NULL,
    expires_at    TIMESTAMPTZ NOT NULL,
    revoked_at    TIMESTAMPTZ,

    CONSTRAINT ck_postback_token_expiry
        CHECK (expires_at > created_at)
);