-- Load-test data (SRS §5.6, §10 criterion 7): 50,000 assets, 2,000 employees, 25 departments, 145 locations,
-- 12 categories. Run once on an empty, migrated database; deterministic, so every run sees the same data.
-- Rows are for reading: seeded IN_USE assets have a holder but no assignment or BAST behind them.
\set ON_ERROR_STOP on
BEGIN;

-- 5 sites × 4 floors × 6 rooms
INSERT INTO location (kind, name)
SELECT 'SITE', s FROM unnest(ARRAY['Head Office', 'Cikarang Plant', 'Surabaya Branch', 'Medan Branch', 'Warehouse Bekasi']) s;
INSERT INTO location (parent_id, kind, name)
SELECT l.id, 'FLOOR', f || 'F' FROM location l, generate_series(1, 4) f WHERE l.kind = 'SITE';
INSERT INTO location (parent_id, kind, name)
SELECT l.id, 'ROOM', 'Room ' || substr(l.name, 1, 1) || '0' || r FROM location l, generate_series(1, 6) r WHERE l.kind = 'FLOOR';

INSERT INTO department (code, name, cost_centre)
SELECT 'D' || lpad(d::text, 2, '0'),
       (ARRAY['Finance', 'Human Resources', 'IT', 'General Affairs', 'Sales', 'Marketing', 'Production', 'Quality',
              'Procurement', 'Logistics', 'Legal', 'Engineering', 'Customer Service', 'R&D', 'Warehouse'])[1 + (d - 1) % 15]
           || CASE WHEN d > 15 THEN ' ' || (d - 15) ELSE '' END,
       'CC-' || (1000 + d)
FROM generate_series(1, 25) d;

-- The dev users first, so their sign-in links to them by e-mail; dept.head heads D01 and holds a few assets below.
INSERT INTO employee (name, email, job_title, department_id)
SELECT initcap(replace(u, '.', ' ')), u || '@assethub.local', 'Dev user', (SELECT id FROM department WHERE code = 'D01')
FROM unnest(ARRAY['admin', 'it.manager', 'ga.manager', 'finance', 'dept.head', 'employee', 'auditor']) u;
UPDATE department SET head_employee_id = (SELECT id FROM employee WHERE email = 'dept.head@assethub.local') WHERE code = 'D01';

INSERT INTO employee (name, email, phone, job_title, department_id)
SELECT f || ' ' || l || CASE WHEN n > 400 THEN ' ' || n ELSE '' END,
       'karyawan' || n || '@example.co.id', '+62812' || lpad(n::text, 7, '0'),
       (ARRAY['Staff', 'Senior Staff', 'Supervisor', 'Manager', 'Analyst'])[1 + n % 5],
       (SELECT id FROM department WHERE code = 'D' || lpad((1 + n % 25)::text, 2, '0'))
FROM generate_series(1, 1993) n,
     LATERAL (SELECT (ARRAY['Budi', 'Siti', 'Agus', 'Dewi', 'Rina', 'Andi', 'Putri', 'Hendra', 'Wati', 'Yusuf',
                            'Ayu', 'Bayu', 'Citra', 'Dimas', 'Eka', 'Fajar', 'Gita', 'Hadi', 'Indah', 'Joko'])[1 + n % 20] f,
                     (ARRAY['Santoso', 'Wijaya', 'Pratama', 'Lestari', 'Hidayat', 'Saputra', 'Kusuma', 'Nugroho',
                            'Halim', 'Siregar', 'Purnomo', 'Setiawan', 'Gunawan', 'Wibowo', 'Tanjung', 'Rahman',
                            'Susanto', 'Utama', 'Permana', 'Harahap'])[1 + (n / 20) % 20] l) names;

INSERT INTO category (code, name, asset_group, tag_prefix, depreciation_method, tax_group, useful_life_months)
VALUES ('LAPTOP', 'Laptop', 'IT', 'LT', 'STRAIGHT_LINE', 1, 48),
       ('DESKTOP', 'Desktop PC', 'IT', 'PC', 'STRAIGHT_LINE', 1, 48),
       ('MONITOR', 'Monitor', 'IT', 'MON', 'DECLINING_BALANCE', 1, 48),
       ('PHONE', 'Mobile phone', 'IT', 'HP', 'STRAIGHT_LINE', 1, 48),
       ('PRINTER', 'Printer', 'IT', 'PRN', 'DECLINING_BALANCE', 1, 48),
       ('NETWORK', 'Network device', 'IT', 'NET', 'STRAIGHT_LINE', 2, 96),
       ('SERVER', 'Server', 'IT', 'SRV', 'STRAIGHT_LINE', 2, 96),
       ('FURNITURE', 'Furniture', 'COMPANY', 'FUR', 'STRAIGHT_LINE', 2, 96),
       ('VEHICLE', 'Vehicle', 'COMPANY', 'VEH', 'DECLINING_BALANCE', 2, 96),
       ('AIRCON', 'Air conditioner', 'COMPANY', 'AC', 'STRAIGHT_LINE', 2, 96),
       ('OFFICE-EQ', 'Office equipment', 'COMPANY', 'OEQ', 'STRAIGHT_LINE', 1, 48),
       ('TOOLS', 'Tools', 'COMPANY', 'TLS', 'NONE', NULL, NULL);

INSERT INTO category_field (category_id, field_key, label, type, required, options, sort_order)
SELECT c.id, f.key, f.label, f.type, false, f.options, f.sort
FROM category c
JOIN (VALUES ('LAPTOP', 'ram_gb', 'RAM (GB)', 'DROPDOWN', ARRAY['8', '16', '32', '64'], 1),
             ('LAPTOP', 'cpu', 'Processor', 'TEXT', NULL, 2),
             ('DESKTOP', 'ram_gb', 'RAM (GB)', 'DROPDOWN', ARRAY['8', '16', '32', '64'], 1),
             ('VEHICLE', 'plate', 'Licence plate', 'TEXT', NULL, 1),
             ('VEHICLE', 'stnk_expiry', 'STNK expiry', 'DATE', NULL, 2)) f(cat, key, label, type, options, sort)
  ON c.code = f.cat;

-- 50,000 assets. Category weights: laptops, monitors and furniture are the most common.
CREATE TEMP TABLE seed_asset ON COMMIT DROP AS
SELECT n,
       (ARRAY['LAPTOP', 'LAPTOP', 'LAPTOP', 'LAPTOP', 'DESKTOP', 'DESKTOP', 'MONITOR', 'MONITOR', 'MONITOR', 'PHONE',
              'PHONE', 'PRINTER', 'NETWORK', 'SERVER', 'FURNITURE', 'FURNITURE', 'FURNITURE', 'FURNITURE', 'VEHICLE',
              'AIRCON', 'AIRCON', 'OFFICE-EQ', 'OFFICE-EQ', 'TOOLS', 'TOOLS'])[1 + (n * 7919) % 25] AS cat,
       ((n::bigint * 104729) % 100)::int AS pct
FROM generate_series(1, 50000) n;

INSERT INTO asset (tag, name, asset_group, category_id, brand, model, serial, hostname, status, condition, location_id,
                   department_id, holder_employee_id, purchase_cost, purchase_date, vendor, po_number, warranty_end,
                   custom_fields, created_by, updated_by, created_at, updated_at)
SELECT c.tag_prefix || '-' || lpad(row_number() OVER (PARTITION BY c.id ORDER BY s.n)::text, 5, '0'),
       m.brand || ' ' || m.model,
       c.asset_group, c.id, m.brand, m.model,
       'SN' || upper(substr(md5(s.n::text), 1, 10)),
       CASE WHEN c.code IN ('LAPTOP', 'DESKTOP', 'SERVER') THEN lower(c.tag_prefix) || '-' || s.n END,
       st.status,
       (ARRAY['GOOD', 'GOOD', 'GOOD', 'FAIR', 'POOR', 'BROKEN'])[1 + s.n % 6],
       (SELECT id FROM location WHERE kind = 'ROOM' ORDER BY id OFFSET s.n % 120 LIMIT 1),
       e.department_id,
       CASE WHEN st.status = 'IN_USE' THEN e.id END,
       round((m.base * (0.8 + (s.n % 41) / 100.0))::numeric, -3),
       DATE '2021-01-01' + (s.n * 31) % 2160,
       (ARRAY['PT Bhinneka', 'PT Datascrip', 'PT Metrodata', 'CV Maju Jaya', 'PT Informa'])[1 + s.n % 5],
       'PO-' || (2021 + s.n % 6) || '-' || lpad((s.n % 9000)::text, 4, '0'),
       DATE '2021-01-01' + (s.n * 31) % 2160 + 730,
       CASE c.code
           WHEN 'LAPTOP' THEN jsonb_build_object('ram_gb', (ARRAY['8', '16', '32', '64'])[1 + s.n % 4], 'cpu', 'Core i' || (3 + 2 * (s.n % 3)))
           WHEN 'DESKTOP' THEN jsonb_build_object('ram_gb', (ARRAY['8', '16', '32'])[1 + s.n % 3])
           WHEN 'VEHICLE' THEN jsonb_build_object('plate', 'B ' || (1000 + s.n % 9000) || ' ' || chr(65 + s.n % 26) || chr(65 + s.n % 23))
           ELSE '{}'::jsonb END,
       'seed', 'seed', now() - make_interval(days => s.n % 900), now() - make_interval(days => s.n % 300)
FROM seed_asset s
JOIN category c ON c.code = s.cat
CROSS JOIN LATERAL (SELECT CASE WHEN s.pct < 55 THEN 'IN_USE' WHEN s.pct < 85 THEN 'AVAILABLE' WHEN s.pct < 92 THEN 'MAINTENANCE'
                                WHEN s.pct < 97 THEN 'RETIRED' ELSE 'DISPOSED' END AS status) st
CROSS JOIN LATERAL (SELECT id, department_id FROM employee WHERE id = 1 + (s.n * 37) % 2000) e
CROSS JOIN LATERAL (SELECT (ARRAY['Lenovo', 'Dell', 'HP', 'Asus', 'Acer', 'Samsung', 'Epson', 'Cisco', 'Informa', 'Toyota',
                                  'Daikin', 'Panasonic', 'Makita'])[1 + (s.n + length(s.cat)) % 13] AS brand,
                           c.code || '-' || (100 + s.n % 50) AS model,
                           CASE c.code WHEN 'LAPTOP' THEN 15000000 WHEN 'DESKTOP' THEN 12000000 WHEN 'MONITOR' THEN 2500000
                                       WHEN 'PHONE' THEN 6000000 WHEN 'PRINTER' THEN 4000000 WHEN 'NETWORK' THEN 9000000
                                       WHEN 'SERVER' THEN 85000000 WHEN 'FURNITURE' THEN 3000000 WHEN 'VEHICLE' THEN 280000000
                                       WHEN 'AIRCON' THEN 7000000 WHEN 'OFFICE-EQ' THEN 5000000 ELSE 1500000 END AS base) m;

-- The employee dev user holds three laptops, for "My assets".
UPDATE asset SET status = 'IN_USE', holder_employee_id = (SELECT id FROM employee WHERE email = 'employee@assethub.local'),
                 department_id = (SELECT id FROM department WHERE code = 'D01')
WHERE tag IN ('LT-00001', 'LT-00002', 'LT-00003');

-- Assets carry their category's depreciation defaults, as AssetService sets them on create.
UPDATE asset a SET depreciation_method = c.depreciation_method, useful_life_months = c.useful_life_months
FROM category c WHERE c.id = a.category_id;

UPDATE category c SET next_seq = 1 + (SELECT count(*) FROM asset a WHERE a.category_id = c.id);

-- History: one creation entry per asset, as an import would write.
INSERT INTO audit_log (at, actor_subject, actor_name, action, entity, entity_id, after)
SELECT created_at, 'seed', 'Load-test seed', 'CREATE', 'asset', id::text, jsonb_build_object('tag', tag, 'name', name)
FROM asset;

COMMIT;
ANALYZE;
