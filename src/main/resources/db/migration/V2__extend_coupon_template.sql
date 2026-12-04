-- One UTC instant for all legacy rows. These are migration times, not historical creation times.
SET @coupon_template_migrated_at = UTC_TIMESTAMP(6);

ALTER TABLE coupon_template
    ADD COLUMN status VARCHAR(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL DEFAULT 'DRAFT',
    ADD COLUMN discount_amount BIGINT NULL,
    ADD COLUMN threshold_amount BIGINT NULL,
    ADD COLUMN valid_from DATETIME(6) NULL,
    ADD COLUMN valid_to DATETIME(6) NULL,
    ADD COLUMN created_at DATETIME(6) NULL,
    ADD COLUMN updated_at DATETIME(6) NULL,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

UPDATE coupon_template
SET created_at = @coupon_template_migrated_at,
    updated_at = @coupon_template_migrated_at;

ALTER TABLE coupon_template
    MODIFY COLUMN created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    MODIFY COLUMN updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    ADD CONSTRAINT chk_coupon_status CHECK (status IN ('DRAFT', 'ONLINE', 'OFFLINE')),
    ADD CONSTRAINT chk_coupon_discount CHECK (discount_amount IS NULL OR discount_amount > 0),
    ADD CONSTRAINT chk_coupon_threshold CHECK (threshold_amount IS NULL OR threshold_amount > 0),
    ADD CONSTRAINT chk_coupon_amount_order CHECK (
        discount_amount IS NULL OR threshold_amount IS NULL OR threshold_amount >= discount_amount),
    ADD CONSTRAINT chk_coupon_validity CHECK (
        valid_from IS NULL OR valid_to IS NULL OR valid_from < valid_to),
    ADD CONSTRAINT chk_coupon_published_complete CHECK (
        status = 'DRAFT' OR (
            discount_amount IS NOT NULL AND threshold_amount IS NOT NULL
            AND valid_from IS NOT NULL AND valid_to IS NOT NULL)),
    ADD CONSTRAINT chk_coupon_version CHECK (version >= 0);
