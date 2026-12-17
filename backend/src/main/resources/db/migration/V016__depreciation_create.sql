-- Monthly depreciation (FR-DPR-01…03). A period is the first day of its month. Finance calculates a month, may
-- calculate it again while it is open, and closes it; closed months and their entries never change.
CREATE TABLE depreciation_period (
    period        DATE        PRIMARY KEY CHECK (EXTRACT(DAY FROM period) = 1),
    calculated_at TIMESTAMPTZ NOT NULL,
    calculated_by VARCHAR(64),            -- null for the monthly job
    -- per asset group and currency: [{group, currency, assets, cost, amount, accumulated, bookValue}]
    totals        JSONB       NOT NULL DEFAULT '[]',
    closed_at     TIMESTAMPTZ,
    closed_by     VARCHAR(64)
);

-- One row per asset per month while it depreciates. Amounts are in the asset's purchase currency.
CREATE TABLE depreciation_entry (
    asset_id    BIGINT         NOT NULL REFERENCES asset (id),
    period      DATE           NOT NULL REFERENCES depreciation_period (period),
    currency    CHAR(3)        NOT NULL,
    cost        NUMERIC(18, 2) NOT NULL,
    amount      NUMERIC(18, 2) NOT NULL CHECK (amount >= 0),
    accumulated NUMERIC(18, 2) NOT NULL,
    book_value  NUMERIC(18, 2) NOT NULL,
    PRIMARY KEY (asset_id, period)
);

CREATE INDEX depreciation_entry_period_idx ON depreciation_entry (period);

CREATE FUNCTION depreciation_closed_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME = 'depreciation_period' THEN
        IF OLD.closed_at IS NOT NULL THEN
            RAISE EXCEPTION 'depreciation period % is closed', OLD.period;
        END IF;
    ELSIF EXISTS (SELECT 1 FROM depreciation_period p
                  WHERE p.period = CASE WHEN TG_OP = 'DELETE' THEN OLD.period ELSE NEW.period END
                    AND p.closed_at IS NOT NULL)
       OR (TG_OP = 'UPDATE' AND EXISTS (SELECT 1 FROM depreciation_period p WHERE p.period = OLD.period AND p.closed_at IS NOT NULL)) THEN
        RAISE EXCEPTION 'depreciation period is closed';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$;

CREATE TRIGGER depreciation_period_closed BEFORE UPDATE OR DELETE ON depreciation_period
    FOR EACH ROW EXECUTE FUNCTION depreciation_closed_guard();
CREATE TRIGGER depreciation_entry_closed BEFORE INSERT OR UPDATE OR DELETE ON depreciation_entry
    FOR EACH ROW EXECUTE FUNCTION depreciation_closed_guard();

-- Calculating and closing months (FR-DPR-02).
INSERT INTO role_permission (role, permission, scope) VALUES
    ('admin', 'DEPRECIATION_MANAGE', 'ALL'),
    ('finance', 'DEPRECIATION_MANAGE', 'ALL');
