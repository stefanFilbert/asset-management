-- Site › floor › room (FR-LOC-01). Locations are deactivated, never deleted (FR-LOC-02).
CREATE TABLE location (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id BIGINT REFERENCES location (id),
    kind      VARCHAR(8)   NOT NULL CHECK (kind IN ('SITE', 'FLOOR', 'ROOM')),
    name      VARCHAR(120) NOT NULL,
    active    BOOLEAN      NOT NULL DEFAULT true,
    CONSTRAINT location_site_has_no_parent CHECK ((kind = 'SITE') = (parent_id IS NULL))
);

CREATE UNIQUE INDEX location_name_unique ON location (COALESCE(parent_id, 0), lower(name));
CREATE INDEX location_parent_idx ON location (parent_id);
