
CREATE TABLE organizations (
    id UUID PRIMARY KEY,

    name VARCHAR(120) NOT NULL,

    monthly_budget_usd NUMERIC(19, 6) NOT NULL DEFAULT 0,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_organization_name
        CHECK (char_length(btrim(name)) > 0),

    CONSTRAINT chk_monthly_budget
        CHECK (
            monthly_budget_usd >= 0
            AND monthly_budget_usd <> 'NaN'::numeric
        )
);


CREATE TABLE api_keys (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,

    key_hash VARCHAR(64) NOT NULL,

    label VARCHAR(100) NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    revoked_at TIMESTAMPTZ,

    CONSTRAINT fk_api_key_organization
        FOREIGN KEY (organization_id)
        REFERENCES organizations(id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_api_key_hash
        UNIQUE (key_hash),

    CONSTRAINT chk_api_key_hash
        CHECK (key_hash ~ '^[0-9a-f]{64}$'),

    CONSTRAINT chk_api_key_label
        CHECK (char_length(btrim(label)) > 0)
);


CREATE INDEX idx_api_keys_organization_id
    ON api_keys (organization_id);
