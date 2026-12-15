-- Search on tag, name, serial, hostname, holder name (FR-AST-02)
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- ShedLock: scheduled jobs run once across instances (NFR-REL-05)
CREATE TABLE shedlock (
    name       VARCHAR(64)  PRIMARY KEY,
    lock_until TIMESTAMPTZ  NOT NULL,
    locked_at  TIMESTAMPTZ  NOT NULL,
    locked_by  VARCHAR(255) NOT NULL
);
