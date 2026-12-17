ALTER TABLE billing_ledger ADD COLUMN billing_month DATE;

UPDATE billing_ledger
SET billing_month = date_trunc('month', created_at AT TIME ZONE 'UTC')::date;

ALTER TABLE billing_ledger
    ALTER COLUMN billing_month SET NOT NULL,
    ADD CONSTRAINT chk_billing_month
        CHECK (isfinite(billing_month) AND EXTRACT(DAY FROM billing_month) = 1);

CREATE INDEX idx_billing_organization_month
    ON billing_ledger (organization_id, billing_month);

CREATE TABLE budget_reservations (
    request_id UUID PRIMARY KEY,
    organization_id UUID NOT NULL,
    api_key_id UUID NOT NULL,
    billing_month DATE NOT NULL,
    reserved_usd NUMERIC(25, 12) NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'RESERVED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    completed_at TIMESTAMPTZ,

    CONSTRAINT fk_reservation_key_owner
        FOREIGN KEY (organization_id, api_key_id)
        REFERENCES api_keys (organization_id, id) ON DELETE RESTRICT,
    CONSTRAINT chk_reservation_month
        CHECK (isfinite(billing_month) AND EXTRACT(DAY FROM billing_month) = 1),
    CONSTRAINT chk_reservation_amount
        CHECK (reserved_usd >= 0 AND reserved_usd <> 'NaN'::numeric),
    CONSTRAINT chk_reservation_state CHECK (
        (status = 'RESERVED' AND completed_at IS NULL)
        OR (status IN ('SETTLED', 'RELEASED') AND completed_at IS NOT NULL)
    )
);

CREATE INDEX idx_pending_reservations_organization_month
    ON budget_reservations (organization_id, billing_month)
    WHERE status = 'RESERVED';
