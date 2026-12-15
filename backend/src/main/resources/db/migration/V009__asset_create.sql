-- Assets (SRS §6.1, FR-AST, FR-ADD). Never hard-deleted once they have history (SRS §6.2).
CREATE TABLE asset (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tag                 VARCHAR(32)  NOT NULL CONSTRAINT asset_tag_unique UNIQUE,
    name                VARCHAR(160) NOT NULL,
    asset_group         VARCHAR(8)   NOT NULL CHECK (asset_group IN ('IT', 'COMPANY')),   -- copied from the category
    category_id         BIGINT       NOT NULL REFERENCES category (id),
    brand               VARCHAR(80),
    model               VARCHAR(120),
    serial              VARCHAR(80),
    hostname            VARCHAR(63),
    status              VARCHAR(12)  NOT NULL
        CHECK (status IN ('DRAFT', 'AVAILABLE', 'IN_USE', 'MAINTENANCE', 'RETIRED', 'DISPOSED')),
    condition           VARCHAR(8)   NOT NULL CHECK (condition IN ('GOOD', 'FAIR', 'POOR', 'BROKEN')),
    location_id         BIGINT REFERENCES location (id),
    department_id       BIGINT REFERENCES department (id),
    holder_employee_id  BIGINT REFERENCES employee (id),   -- set by check-out (assignment module)
    purchase_cost       NUMERIC(18, 2) CHECK (purchase_cost >= 0),
    purchase_date       DATE,
    vendor              VARCHAR(160),
    po_number           VARCHAR(64),
    warranty_end        DATE,
    depreciation_method VARCHAR(20) CHECK (depreciation_method IN ('STRAIGHT_LINE', 'DECLINING_BALANCE', 'NONE')),
    useful_life_months  INTEGER CHECK (useful_life_months > 0),
    -- Validated against category_field; ENCRYPTED_TEXT values are stored as {"enc": "v1:…"}
    custom_fields       JSONB        NOT NULL DEFAULT '{}',
    version             BIGINT       NOT NULL DEFAULT 0,   -- optimistic lock (If-Match)
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by          VARCHAR(64),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by          VARCHAR(64)
);

-- FR-ADD-03: serial unique per category
CREATE UNIQUE INDEX asset_serial_unique ON asset (category_id, lower(serial)) WHERE serial IS NOT NULL;

-- Register filters (FR-AST-01) and search (FR-AST-02)
CREATE INDEX asset_category_idx ON asset (category_id);
CREATE INDEX asset_location_idx ON asset (location_id);
CREATE INDEX asset_department_idx ON asset (department_id);
CREATE INDEX asset_holder_idx ON asset (holder_employee_id);
CREATE INDEX asset_status_idx ON asset (status);
CREATE INDEX asset_tag_trgm ON asset USING gin (tag gin_trgm_ops);
CREATE INDEX asset_name_trgm ON asset USING gin (name gin_trgm_ops);
CREATE INDEX asset_serial_trgm ON asset USING gin (serial gin_trgm_ops);
CREATE INDEX asset_hostname_trgm ON asset USING gin (hostname gin_trgm_ops);
CREATE INDEX asset_custom_fields_gin ON asset USING gin (custom_fields jsonb_path_ops);   -- FR-AST-05 later
