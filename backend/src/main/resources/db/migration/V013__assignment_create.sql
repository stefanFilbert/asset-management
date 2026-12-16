-- Check-out and check-in (FR-CHK-01, 02, 06). A row stays open until the asset comes back.
CREATE TABLE assignment (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    asset_id         BIGINT      NOT NULL REFERENCES asset (id),
    asset_group      VARCHAR(8)  NOT NULL CHECK (asset_group IN ('IT', 'COMPANY')),   -- copied from the asset, for scopes
    employee_id      BIGINT REFERENCES employee (id),
    location_id      BIGINT REFERENCES location (id),
    type             VARCHAR(9)  NOT NULL CHECK (type IN ('PERMANENT', 'LOAN')),
    due_back         DATE,
    condition_out    VARCHAR(16) NOT NULL,
    accessories_out  VARCHAR(500),
    notes_out        VARCHAR(1000),
    out_document_id  BIGINT      NOT NULL REFERENCES handover_document (id),
    checked_out_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    checked_out_by   VARCHAR(64) NOT NULL,
    condition_in     VARCHAR(16),
    accessories_in   VARCHAR(500),
    notes_in         VARCHAR(1000),
    in_document_id   BIGINT REFERENCES handover_document (id),
    checked_in_at    TIMESTAMPTZ,
    checked_in_by    VARCHAR(64),
    CHECK (employee_id IS NOT NULL OR location_id IS NOT NULL),
    CHECK (type = 'PERMANENT' OR due_back IS NOT NULL),
    CHECK ((checked_in_at IS NULL) = (in_document_id IS NULL))
);

CREATE UNIQUE INDEX assignment_open_unique ON assignment (asset_id) WHERE checked_in_at IS NULL;
CREATE INDEX assignment_employee_idx ON assignment (employee_id);
CREATE INDEX assignment_due_idx ON assignment (due_back) WHERE checked_in_at IS NULL;
