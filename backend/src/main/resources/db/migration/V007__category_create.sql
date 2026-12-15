-- Asset categories (FR-CAT-01…06). Deactivated, never deleted.
CREATE TABLE category (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                VARCHAR(20)  NOT NULL,
    name                VARCHAR(120) NOT NULL,
    asset_group         VARCHAR(8)   NOT NULL CHECK (asset_group IN ('IT', 'COMPANY')),
    parent_id           BIGINT REFERENCES category (id),
    tag_prefix          VARCHAR(16)  NOT NULL CHECK (tag_prefix ~ '^[A-Z0-9]+(-[A-Z0-9]+)*$'),
    next_seq            BIGINT       NOT NULL DEFAULT 1,   -- next asset tag number for this prefix (FR-CAT-03)
    description         TEXT,
    -- Default depreciation; all null = inherit from the parent (FR-CAT-02/05)
    depreciation_method VARCHAR(20) CHECK (depreciation_method IN ('STRAIGHT_LINE', 'DECLINING_BALANCE', 'NONE')),
    tax_group           SMALLINT CHECK (tax_group BETWEEN 1 AND 4),
    useful_life_months  INTEGER CHECK (useful_life_months > 0),
    bast_required       BOOLEAN,                           -- null = inherit
    active              BOOLEAN      NOT NULL DEFAULT true
);

CREATE UNIQUE INDEX category_code_unique ON category (lower(code));
CREATE UNIQUE INDEX category_tag_prefix_unique ON category (tag_prefix);
CREATE INDEX category_parent_idx ON category (parent_id);
