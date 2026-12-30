ALTER TABLE fare_policies ADD COLUMN pickup_fee_rate DECIMAL(10,2) NOT NULL DEFAULT 0;
ALTER TABLE fare_policies ADD COLUMN pickup_fee_step_km DECIMAL(10,3) NOT NULL DEFAULT 0.500;
ALTER TABLE fare_policies ADD COLUMN pickup_free_km DECIMAL(10,3) NOT NULL DEFAULT 0.100;
ALTER TABLE fare_quotes ADD COLUMN pickup_distance_km DECIMAL(10,3) NULL;
ALTER TABLE fare_quotes ADD COLUMN pickup_fee DECIMAL(10,2) NOT NULL DEFAULT 0;
ALTER TABLE fare_quotes ADD COLUMN pickup_fee_rate DECIMAL(10,2) NOT NULL DEFAULT 0;
ALTER TABLE fare_quotes ADD COLUMN pickup_fee_step_km DECIMAL(10,3) NOT NULL DEFAULT 0.500;
ALTER TABLE fare_quotes ADD COLUMN pickup_free_km DECIMAL(10,3) NOT NULL DEFAULT 0.100;

-- Preserve historic policies/quotes; enable the agreed placeholder as a new revision per TODA.
INSERT INTO fare_policies (terminal_id, base_fare, base_distance_km, extra_fare_per_km,
    app_service_fee_per_km, pickup_fee_rate, pickup_fee_step_km, pickup_free_km,
    change_reason, created_by, created_at)
SELECT p.terminal_id, p.base_fare, p.base_distance_km, p.extra_fare_per_km,
    p.app_service_fee_per_km, 1.00, 0.500, 0.100,
    'Platform pickup fee placeholder: PHP 1 per started 500 m after the first 100 m free. Review before real operation.',
    'SYSTEM', CURRENT_TIMESTAMP
FROM fare_policies p
LEFT JOIN fare_policies newer ON newer.terminal_id = p.terminal_id AND newer.id > p.id
WHERE newer.id IS NULL;
