-- Currency of the purchase cost; existing costs are Rupiah.
ALTER TABLE asset ADD COLUMN purchase_currency CHAR(3) NOT NULL DEFAULT 'IDR' CHECK (purchase_currency IN ('IDR', 'USD'));
