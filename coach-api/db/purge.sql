-- Administrator-only maintenance, scheduled daily in UTC (e.g. existing pg_cron capability).
-- Dry-run verify before activation and never expose as an API endpoint.
BEGIN;
DELETE FROM gymcoach.invite WHERE expires_at <= clock_timestamp();
DELETE FROM gymcoach.device WHERE expires_at <= clock_timestamp();
DELETE FROM gymcoach.device_budget WHERE utc_day < (clock_timestamp() AT TIME ZONE 'UTC')::date;
DELETE FROM gymcoach.day_budget WHERE utc_day < (clock_timestamp() AT TIME ZONE 'UTC')::date;
COMMIT;
