ALTER TABLE affiliate_commissions
    DROP CONSTRAINT ck_commission_positive_amount,
    ADD CONSTRAINT ck_commission_valid_amount
        CHECK (amount > 0 OR (amount = 0 AND conversion_id IS NOT NULL));
