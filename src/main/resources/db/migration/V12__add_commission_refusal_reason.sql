ALTER TABLE affiliate_commissions
    ADD COLUMN refusal_reason VARCHAR(255),
    ADD CONSTRAINT ck_commission_status
        CHECK (status IN ('EN_ATTENTE', 'VALIDEE', 'REFUSEE')),
    ADD CONSTRAINT ck_commission_refusal_reason CHECK (
        (status = 'REFUSEE' AND refusal_reason IS NOT NULL
            AND btrim(refusal_reason) <> '')
            OR (status IN ('EN_ATTENTE', 'VALIDEE') AND refusal_reason IS NULL)
        );