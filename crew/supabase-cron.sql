-- Run only as the administrator of an isolated CREW test database after
-- schema.postgres.sql was initialized, verifying the project is Free and EU.
CREATE EXTENSION IF NOT EXISTS pg_cron;
SELECT cron.schedule('gymcrew-expiry', '* * * * *', 'select gymcrew.purge_expired()');
-- Verify enabled schedule with: SELECT jobname, schedule, active FROM cron.job
-- WHERE jobname = 'gymcrew-expiry';
-- Do not automatically configure FCM or public HTTP dispatch here.
