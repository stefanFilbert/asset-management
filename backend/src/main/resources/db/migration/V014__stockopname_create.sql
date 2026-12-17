-- Stock opname (FR-AUD-01…09). DRAFT until started; starting takes the expected snapshot; CLOSED keeps the report.
CREATE TABLE opname (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name         VARCHAR(160) NOT NULL,
    period_start DATE         NOT NULL,
    period_end   DATE         NOT NULL CHECK (period_end >= period_start),
    asset_group  VARCHAR(8) CHECK (asset_group IN ('IT', 'COMPANY')),   -- null: both groups, needs the ALL scope
    status       VARCHAR(11)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'IN_PROGRESS', 'CLOSED')),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by   VARCHAR(64)  NOT NULL,
    started_at   TIMESTAMPTZ,
    closed_at    TIMESTAMPTZ,
    closed_by    VARCHAR(64),
    accuracy     NUMERIC(5, 2),   -- % of expected assets confirmed found, fixed at close
    report_pdf   BYTEA,
    CHECK ((status = 'CLOSED') = (report_pdf IS NOT NULL))
);

-- Locations in scope. A location covers its floors and rooms.
CREATE TABLE opname_location (
    opname_id   BIGINT NOT NULL REFERENCES opname (id) ON DELETE CASCADE,
    location_id BIGINT NOT NULL REFERENCES location (id),
    PRIMARY KEY (opname_id, location_id)
);

CREATE TABLE opname_auditor (
    opname_id   BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL REFERENCES employee (id),
    PRIMARY KEY (opname_id, location_id, employee_id),
    FOREIGN KEY (opname_id, location_id) REFERENCES opname_location (opname_id, location_id) ON DELETE CASCADE
);

CREATE INDEX opname_auditor_employee_idx ON opname_auditor (employee_id);

-- What should be found, copied when the opname starts (FR-AUD-02) so later moves do not change it.
CREATE TABLE opname_expected (
    opname_id         BIGINT       NOT NULL REFERENCES opname (id),
    asset_id          BIGINT       NOT NULL REFERENCES asset (id),
    scope_location_id BIGINT       NOT NULL,   -- the opname location it falls under
    location_id       BIGINT       NOT NULL REFERENCES location (id),
    tag               VARCHAR(32)  NOT NULL,
    name              VARCHAR(160) NOT NULL,
    serial            VARCHAR(80),
    holder_name       VARCHAR(160),
    PRIMARY KEY (opname_id, asset_id),
    FOREIGN KEY (opname_id, scope_location_id) REFERENCES opname_location (opname_id, location_id)
);

CREATE INDEX opname_expected_scope_idx ON opname_expected (opname_id, scope_location_id);

-- Scans from the phone. client_uuid makes a resent scan a no-op (FR-AUD-05).
CREATE TABLE opname_scan (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    client_uuid       UUID         NOT NULL CONSTRAINT opname_scan_client_uuid_unique UNIQUE,
    opname_id         BIGINT       NOT NULL REFERENCES opname (id),
    scope_location_id BIGINT       NOT NULL,
    asset_id          BIGINT REFERENCES asset (id),   -- null when the tag is not registered
    tag               VARCHAR(64)  NOT NULL,
    result            VARCHAR(14)  NOT NULL
        CHECK (result IN ('FOUND', 'MISSING', 'WRONG_LOCATION', 'DAMAGED', 'NOT_REGISTERED', 'SERIAL_DIFFERS')),
    note              VARCHAR(1000),
    photo             BYTEA,
    photo_type        VARCHAR(32),
    scanned_at        TIMESTAMPTZ  NOT NULL,   -- on the phone, maybe offline
    scanned_by        VARCHAR(64)  NOT NULL,
    received_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    resolution        VARCHAR(16)
        CHECK (resolution IN ('CONTACT_HOLDER', 'UPDATE_LOCATION', 'OPEN_WORK_ORDER', 'REGISTER_ASSET', 'REVIEW')),
    resolution_note   VARCHAR(1000),
    resolved_at       TIMESTAMPTZ,
    resolved_by       VARCHAR(64),
    FOREIGN KEY (opname_id, scope_location_id) REFERENCES opname_location (opname_id, location_id)
);

CREATE INDEX opname_scan_opname_idx ON opname_scan (opname_id, scope_location_id);
CREATE INDEX opname_scan_asset_idx ON opname_scan (opname_id, asset_id);
