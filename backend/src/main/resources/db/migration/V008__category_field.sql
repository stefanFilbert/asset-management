-- Custom fields per category (FR-CAT-04). A child category gets its ancestors' fields too (FR-CAT-02).
CREATE TABLE category_field (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    category_id BIGINT       NOT NULL REFERENCES category (id),
    field_key   VARCHAR(40)  NOT NULL CHECK (field_key ~ '^[a-z][a-z0-9_]{0,39}$'),
    label       VARCHAR(120) NOT NULL,
    type        VARCHAR(16)  NOT NULL CHECK (type IN ('TEXT', 'NUMBER', 'DATE', 'DROPDOWN', 'BOOLEAN', 'ENCRYPTED_TEXT')),
    required    BOOLEAN      NOT NULL DEFAULT false,
    options     TEXT[],                -- dropdown choices only
    sort_order  INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT category_field_key_unique UNIQUE (category_id, field_key)
);
