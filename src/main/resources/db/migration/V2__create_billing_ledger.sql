ALTER TABLE api_keys
    ADD CONSTRAINT uq_api_keys_organization_and_id
    UNIQUE (organization_id, id);

CREATE TABLE billing_ledger (
    request_id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,

    api_key_id UUID NOT NULL,

    provider VARCHAR(80) NOT NULL,

    input_tokens INTEGER NOT NULL,

    output_tokens INTEGER NOT NULL,

    input_price_per_million NUMERIC(19, 6) NOT NULL,

    output_price_per_million NUMERIC(19, 6) NOT NULL,

    cost_usd NUMERIC(25, 12) NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_billing_organization
        FOREIGN KEY (organization_id)
        REFERENCES organizations(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_billing_api_key_owner
        FOREIGN KEY (organization_id, api_key_id)
        REFERENCES api_keys(organization_id, id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_billing_token_counts
        CHECK (input_tokens >= 0 AND output_tokens >= 0),

    CONSTRAINT chk_billing_provider
        CHECK (char_length(btrim(provider)) > 0),

    CONSTRAINT chk_billing_prices
        CHECK (
            input_price_per_million BETWEEN 0 AND 1000000
            AND output_price_per_million BETWEEN 0 AND 1000000
        ),

    CONSTRAINT chk_billing_cost
        CHECK (
            cost_usd >= 0
            AND cost_usd <> 'NaN'::numeric
            AND cost_usd = (
                input_tokens * input_price_per_million
                + output_tokens * output_price_per_million
            ) * 0.000001::numeric
        )
);

CREATE INDEX idx_billing_organization_created_at
    ON billing_ledger (organization_id, created_at);