-- Asset imports and go-live migration (FR-ADD-10). Dry runs are kept too, as the report of what would happen.
CREATE TABLE import_batch (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    file_name     VARCHAR(255) NOT NULL,
    category_id   BIGINT       NOT NULL REFERENCES category (id),   -- rows may use this category or its sub-categories
    asset_group   VARCHAR(8)   NOT NULL CHECK (asset_group IN ('IT', 'COMPANY')),   -- for scope checks
    mode          VARCHAR(16)  NOT NULL CHECK (mode IN ('ALL_OR_NOTHING', 'VALID_ROWS')),
    dry_run       BOOLEAN      NOT NULL,
    status        VARCHAR(8)   NOT NULL CHECK (status IN ('CHECKED', 'IMPORTED', 'PARTIAL', 'REJECTED')),
    total_rows    INTEGER      NOT NULL,
    valid_rows    INTEGER      NOT NULL,   -- rows without errors; imported when the status is IMPORTED or PARTIAL
    error_count   INTEGER      NOT NULL,   -- may exceed the stored errors, which are capped
    tags          TEXT[]       NOT NULL DEFAULT '{}',   -- created assets, in file order, for label printing (FR-QR-03)
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by    VARCHAR(64)  NOT NULL
);

CREATE INDEX import_batch_created_idx ON import_batch (created_at DESC);

CREATE TABLE import_row_error (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,   -- keeps the order they were found in
    batch_id    BIGINT       NOT NULL REFERENCES import_batch (id),
    row_number  INTEGER      NOT NULL,   -- as the spreadsheet shows it; the header is row 1
    column_name VARCHAR(64),             -- null when the error is about the whole row
    code        VARCHAR(40)  NOT NULL,
    detail      VARCHAR(500) NOT NULL
);

CREATE INDEX import_row_error_batch_idx ON import_row_error (batch_id, row_number);
