-- General settings (FR-SET-03): one row.
CREATE TABLE setting (
    id               SMALLINT     PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    company_name     VARCHAR(120) NOT NULL,
    tag_format       VARCHAR(40)  NOT NULL,   -- for example {PREFIX}-{NNNNN}; checked by the settings module
    default_language CHAR(2)      NOT NULL CHECK (default_language IN ('id', 'en')),
    logo             BYTEA,
    logo_type        VARCHAR(16)  CHECK (logo_type IN ('image/png', 'image/jpeg')),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by       VARCHAR(64),
    CHECK ((logo IS NULL) = (logo_type IS NULL))
);

INSERT INTO setting (company_name, tag_format, default_language) VALUES ('AssetHub', '{PREFIX}-{NNNNN}', 'id');
