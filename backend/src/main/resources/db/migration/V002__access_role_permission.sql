-- Role–permission matrix (FR-SET-01). Roles use Keycloak realm role names.
CREATE TABLE role_permission (
    role       VARCHAR(64) NOT NULL,
    permission VARCHAR(64) NOT NULL,
    scope      VARCHAR(16) NOT NULL CHECK (scope IN ('ALL', 'IT', 'COMPANY', 'OWN_DEPARTMENT', 'OWN')),
    PRIMARY KEY (role, permission, scope)
);

-- Default matrix; Admin can change it later.
INSERT INTO role_permission (role, permission, scope)
SELECT 'admin', p, 'ALL' FROM unnest(ARRAY[
    'ASSET_VIEW', 'ASSET_EDIT', 'ASSET_COST_VIEW', 'ASSET_IMPORT', 'ASSET_CHECKOUT', 'LABEL_PRINT',
    'CATEGORY_MANAGE', 'CATEGORY_DEPRECIATION_EDIT', 'DEPARTMENT_MANAGE', 'DEPARTMENT_COST_CENTRE_EDIT',
    'LOCATION_MANAGE', 'OPNAME_MANAGE', 'OPNAME_SCAN', 'DEPRECIATION_VIEW', 'AUDIT_LOG_VIEW',
    'PERMISSION_MANAGE', 'SETTINGS_MANAGE']) AS p;

INSERT INTO role_permission (role, permission, scope)
SELECT r.role, p, r.scope
FROM (VALUES ('it-asset-manager', 'IT'), ('ga-asset-manager', 'COMPANY')) AS r(role, scope),
     unnest(ARRAY['ASSET_VIEW', 'ASSET_EDIT', 'ASSET_COST_VIEW', 'ASSET_IMPORT', 'ASSET_CHECKOUT', 'LABEL_PRINT',
                  'CATEGORY_MANAGE', 'OPNAME_MANAGE', 'OPNAME_SCAN']) AS p;

INSERT INTO role_permission (role, permission, scope) VALUES
    ('ga-asset-manager', 'LOCATION_MANAGE', 'ALL'),
    ('finance', 'ASSET_VIEW', 'ALL'),
    ('finance', 'ASSET_COST_VIEW', 'ALL'),
    ('finance', 'CATEGORY_DEPRECIATION_EDIT', 'ALL'),
    ('finance', 'DEPARTMENT_COST_CENTRE_EDIT', 'ALL'),
    ('finance', 'DEPRECIATION_VIEW', 'ALL'),
    ('department-head', 'ASSET_VIEW', 'OWN_DEPARTMENT'),
    ('employee', 'ASSET_VIEW', 'OWN'),
    ('auditor', 'OPNAME_SCAN', 'ALL');
