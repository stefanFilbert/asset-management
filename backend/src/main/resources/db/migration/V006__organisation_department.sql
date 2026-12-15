-- Departments (FR-DEP-01). Deactivated, never deleted (FR-DEP-04).
CREATE TABLE department (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code               VARCHAR(20)  NOT NULL,
    name               VARCHAR(120) NOT NULL,
    parent_id          BIGINT REFERENCES department (id),
    head_employee_id   BIGINT REFERENCES employee (id),
    backup_approver_id BIGINT REFERENCES employee (id),
    head_away          BOOLEAN      NOT NULL DEFAULT false,  -- backup approver decides while true (FR-DEP-02)
    cost_centre        VARCHAR(32),
    active             BOOLEAN      NOT NULL DEFAULT true
);

CREATE UNIQUE INDEX department_code_unique ON department (lower(code));

-- Sites the department works at
CREATE TABLE department_site (
    department_id BIGINT NOT NULL REFERENCES department (id),
    location_id   BIGINT NOT NULL REFERENCES location (id),
    PRIMARY KEY (department_id, location_id)
);

ALTER TABLE employee ADD COLUMN department_id BIGINT REFERENCES department (id);
CREATE INDEX employee_department_idx ON employee (department_id);
