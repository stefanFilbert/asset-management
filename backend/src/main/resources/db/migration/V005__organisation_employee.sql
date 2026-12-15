-- Employees: asset holders, BAST signers and approvers. Only needed fields are stored (NFR-SEC-10, UU PDP).
CREATE TABLE employee (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    idp_subject VARCHAR(64) UNIQUE,      -- set when the employee first signs in
    name        VARCHAR(160) NOT NULL,
    email       VARCHAR(254) NOT NULL,
    phone       VARCHAR(32),
    job_title   VARCHAR(120),
    status      VARCHAR(8)   NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'LEFT')),
    last_day    DATE
);

CREATE UNIQUE INDEX employee_email_unique ON employee (lower(email));
CREATE INDEX employee_name_trgm ON employee USING gin (name gin_trgm_ops);  -- holder search (FR-AST-02)
