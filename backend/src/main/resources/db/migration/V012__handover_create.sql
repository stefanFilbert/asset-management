-- BAST documents (FR-CHK-03…05). Kept at least 10 years (SRS §6.2); never deleted.
CREATE TABLE handover_number (
    prefix   VARCHAR(32) PRIMARY KEY,   -- BAST/IT/2026/12
    last_seq INTEGER     NOT NULL
);

CREATE TABLE handover_document (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    number               VARCHAR(40) NOT NULL CONSTRAINT handover_number_unique UNIQUE,
    direction            VARCHAR(3)  NOT NULL CHECK (direction IN ('OUT', 'IN')),   -- check-out or return
    asset_id             BIGINT      NOT NULL REFERENCES asset (id),
    asset_group          VARCHAR(8)  NOT NULL CHECK (asset_group IN ('IT', 'COMPANY')),
    receiver_employee_id BIGINT REFERENCES employee (id),   -- who must sign an OUT document
    content              JSONB       NOT NULL,   -- what the document says, fixed when it is created
    status               VARCHAR(8)  NOT NULL CHECK (status IN ('WAITING', 'SIGNED', 'VOID')),
    token_hash           VARCHAR(64) CONSTRAINT handover_token_unique UNIQUE,   -- SHA-256 of the signing link's token
    token_expires_at     TIMESTAMPTZ,
    pdf                  BYTEA,         -- the signed PDF exactly as stored; sha256 is over these bytes
    sha256               VARCHAR(64),
    evidence             JSONB,         -- signer identity from SSO, time, IP, user agent (FR-CHK-05)
    signed_at            TIMESTAMPTZ,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by           VARCHAR(64) NOT NULL
);

CREATE INDEX handover_document_asset_idx ON handover_document (asset_id);
CREATE INDEX handover_document_receiver_idx ON handover_document (receiver_employee_id) WHERE status = 'WAITING';
