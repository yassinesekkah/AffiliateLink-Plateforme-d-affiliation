ALTER TABLE affiliate_conversions
    ADD COLUMN sale_amount NUMERIC(12, 2),
    ADD CONSTRAINT ck_conversion_sale_amount_positive CHECK (sale_amount > 0);