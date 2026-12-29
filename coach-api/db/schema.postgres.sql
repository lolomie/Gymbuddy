-- Apply only as Supabase project administrator in a dedicated transaction.
-- No data of the CREW schema is read, granted or modified. No secret is present here.
-- This is intentionally a one-time migration: existing role/schema conflicts abort, rather than silently broaden.
BEGIN;
CREATE ROLE coach_beta_api NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS;
CREATE SCHEMA gymcoach;
REVOKE ALL ON SCHEMA gymcoach FROM PUBLIC, anon, authenticated;
GRANT USAGE ON SCHEMA gymcoach TO coach_beta_api;

CREATE TABLE gymcoach.invite (
  invite_hash text PRIMARY KEY CHECK(invite_hash ~ '^[0-9a-f]{64}$'),
  expires_at timestamptz NOT NULL,
  redeemed_device_hash text CHECK(redeemed_device_hash ~ '^[0-9a-f]{64}$'),
  redeemed_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  CHECK(expires_at > created_at AND expires_at <= created_at + interval '7 days'),
  CHECK((redeemed_device_hash IS NULL) = (redeemed_at IS NULL))
);
CREATE TABLE gymcoach.device (
  device_hash text PRIMARY KEY CHECK(device_hash ~ '^[0-9a-f]{64}$'),
  consent_version text NOT NULL CHECK(consent_version = 'coach-cloud-v1'),
  enrolled_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  expires_at timestamptz NOT NULL,
  CHECK(expires_at > enrolled_at AND expires_at <= enrolled_at + interval '90 days')
);
CREATE TABLE gymcoach.day_budget (
  utc_day date PRIMARY KEY,
  requests integer NOT NULL CHECK(requests >= 0 AND requests <= 100)
);
CREATE TABLE gymcoach.device_budget (
  device_hash text NOT NULL CHECK(device_hash ~ '^[0-9a-f]{64}$'),
  utc_day date NOT NULL,
  requests integer NOT NULL CHECK(requests >= 1 AND requests <= 3),
  last_at timestamptz NOT NULL,
  PRIMARY KEY(device_hash, utc_day)
);
-- Defense in depth: no anonymous/authenticated/PostgREST grants. Keep schema unexposed.
ALTER TABLE gymcoach.invite ENABLE ROW LEVEL SECURITY;
ALTER TABLE gymcoach.device ENABLE ROW LEVEL SECURITY;
ALTER TABLE gymcoach.day_budget ENABLE ROW LEVEL SECURITY;
ALTER TABLE gymcoach.device_budget ENABLE ROW LEVEL SECURITY;
CREATE POLICY invite_read ON gymcoach.invite FOR SELECT TO coach_beta_api USING (true);
CREATE POLICY invite_redeem ON gymcoach.invite FOR UPDATE TO coach_beta_api USING (true) WITH CHECK(true);
CREATE POLICY device_read ON gymcoach.device FOR SELECT TO coach_beta_api USING (true);
CREATE POLICY device_add ON gymcoach.device FOR INSERT TO coach_beta_api WITH CHECK(true);
CREATE POLICY device_revoke ON gymcoach.device FOR DELETE TO coach_beta_api USING(true);
CREATE POLICY day_read ON gymcoach.day_budget FOR SELECT TO coach_beta_api USING (true);
CREATE POLICY day_add ON gymcoach.day_budget FOR INSERT TO coach_beta_api WITH CHECK(true);
CREATE POLICY day_increment ON gymcoach.day_budget FOR UPDATE TO coach_beta_api USING(true) WITH CHECK(true);
CREATE POLICY device_budget_read ON gymcoach.device_budget FOR SELECT TO coach_beta_api USING (true);
CREATE POLICY device_budget_add ON gymcoach.device_budget FOR INSERT TO coach_beta_api WITH CHECK(true);
CREATE POLICY device_budget_increment ON gymcoach.device_budget FOR UPDATE TO coach_beta_api USING(true) WITH CHECK(true);
-- Privileges of the private, server-only role are limited to these four tables; invokers are not elevated.
REVOKE ALL ON ALL TABLES IN SCHEMA gymcoach FROM PUBLIC, anon, authenticated;
GRANT SELECT ON gymcoach.invite, gymcoach.device, gymcoach.day_budget, gymcoach.device_budget TO coach_beta_api;
GRANT UPDATE(redeemed_device_hash,redeemed_at) ON gymcoach.invite TO coach_beta_api;
GRANT INSERT ON gymcoach.device TO coach_beta_api;
-- PostgreSQL row locks require an UPDATE grant and policy; restrict to the immutable consent-version column.
GRANT UPDATE(consent_version) ON gymcoach.device TO coach_beta_api;
CREATE POLICY device_lock ON gymcoach.device FOR UPDATE TO coach_beta_api USING (true) WITH CHECK(consent_version = 'coach-cloud-v1');
GRANT DELETE ON gymcoach.device TO coach_beta_api;
GRANT INSERT ON gymcoach.day_budget, gymcoach.device_budget TO coach_beta_api;
GRANT UPDATE(requests) ON gymcoach.day_budget TO coach_beta_api;
GRANT UPDATE(requests,last_at) ON gymcoach.device_budget TO coach_beta_api;

CREATE FUNCTION gymcoach.verify_device(p_device text, p_consent text)
RETURNS boolean LANGUAGE sql STABLE SECURITY INVOKER SET search_path = pg_catalog, gymcoach AS $$
  SELECT p_consent = 'coach-cloud-v1' AND EXISTS (
    SELECT 1 FROM gymcoach.device d WHERE d.device_hash = p_device AND d.consent_version = p_consent
      AND d.expires_at > statement_timestamp()
  );
$$;

CREATE FUNCTION gymcoach.enroll_device(p_device text,p_invite text,p_consent text)
RETURNS text LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,gymcoach AS $$
DECLARE i gymcoach.invite%ROWTYPE; t timestamptz; inserted int;
BEGIN
  IF p_device IS NULL OR p_device !~ '^[0-9a-f]{64}$' OR p_invite IS NULL OR
     p_invite !~ '^[0-9a-f]{64}$' OR p_consent IS DISTINCT FROM 'coach-cloud-v1' THEN
     RETURN 'unauthorized';
  END IF;
  SELECT * INTO i FROM gymcoach.invite WHERE invite_hash=p_invite FOR UPDATE;
  t := clock_timestamp();
  IF NOT FOUND OR i.expires_at <= t THEN RETURN 'unauthorized'; END IF;
  IF i.redeemed_at IS NOT NULL THEN
    -- Same-key retry is idempotent while enrolled; revoked device cannot use the spent invitation again.
    IF i.redeemed_device_hash=p_device AND gymcoach.verify_device(p_device,p_consent) THEN RETURN 'ok'; END IF;
    RETURN 'unauthorized';
  END IF;
  INSERT INTO gymcoach.device(device_hash,consent_version,enrolled_at,expires_at)
    VALUES(p_device,p_consent,t,t+interval '90 days')
    ON CONFLICT(device_hash) DO NOTHING;
  GET DIAGNOSTICS inserted=ROW_COUNT;
  IF inserted <> 1 THEN
    -- Existing active device need not consume a second invite; expired/revoked key is not silently reinstated.
    IF gymcoach.verify_device(p_device,p_consent) THEN RETURN 'ok'; END IF;
    RETURN 'unauthorized';
  END IF;
  UPDATE gymcoach.invite SET redeemed_device_hash=p_device,redeemed_at=t WHERE invite_hash=p_invite;
  IF NOT FOUND THEN RAISE EXCEPTION 'invite update failed'; END IF;
  RETURN 'ok';
END;
$$;

CREATE FUNCTION gymcoach.claim_request(p_device text,p_consent text)
RETURNS text LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,gymcoach AS $$
DECLARE d gymcoach.device%ROWTYPE; usage gymcoach.device_budget%ROWTYPE; t timestamptz; today date;
BEGIN
  IF p_device IS NULL OR p_device !~ '^[0-9a-f]{64}$' OR
     p_consent IS DISTINCT FROM 'coach-cloud-v1' THEN RETURN 'unauthorized'; END IF;
  -- Stable per-device row lock serializes claim/revoke and protects device quota without global application memory.
  SELECT * INTO d FROM gymcoach.device WHERE device_hash=p_device FOR UPDATE;
  t := clock_timestamp();
  IF NOT FOUND OR d.expires_at <= t OR d.consent_version <> p_consent THEN RETURN 'unauthorized'; END IF;
  today := (t AT TIME ZONE 'UTC')::date;
  -- Avoid a boundary-crossing reservation being charged by the provider on another UTC day.
  IF (t AT TIME ZONE 'UTC')::time >= time '23:59:50' THEN RETURN 'rate_limited'; END IF;
  SELECT * INTO usage FROM gymcoach.device_budget WHERE device_hash=p_device AND utc_day=today;
  IF FOUND AND (usage.requests >= 3 OR usage.last_at > t-interval '60 seconds') THEN RETURN 'rate_limited'; END IF;
  -- The only account-wide counter is updated under a PostgreSQL row lock. Exactly 100 daily credits maximum.
  INSERT INTO gymcoach.day_budget(utc_day,requests) VALUES(today,0) ON CONFLICT(utc_day) DO NOTHING;
  UPDATE gymcoach.day_budget SET requests=requests+1 WHERE utc_day=today AND requests < 100;
  IF NOT FOUND THEN RETURN 'rate_limited'; END IF;
  INSERT INTO gymcoach.device_budget(device_hash,utc_day,requests,last_at) VALUES(p_device,today,1,t)
    ON CONFLICT(device_hash,utc_day) DO UPDATE SET requests=gymcoach.device_budget.requests+1,last_at=excluded.last_at;
  RETURN 'ok';
END;
$$;

CREATE FUNCTION gymcoach.revoke_device(p_device text)
RETURNS boolean LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,gymcoach AS $$
BEGIN
  IF p_device IS NULL OR p_device !~ '^[0-9a-f]{64}$' THEN RETURN false; END IF;
  DELETE FROM gymcoach.device WHERE device_hash=p_device;
  -- Daily counters remain only until routine expiry, preventing quota reuse and protecting all other users.
  RETURN true;
END;
$$;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA gymcoach FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION gymcoach.verify_device(text,text),gymcoach.enroll_device(text,text,text),
  gymcoach.claim_request(text,text),gymcoach.revoke_device(text) TO coach_beta_api;
COMMIT;
-- AFTER reviewing permissions: set a cryptographically random role password using an approved secret-entry
-- mechanism and ALTER ROLE ... LOGIN. Do not write a plaintext password into this migration or source control.
-- Keep DB incoming SSL enforcement enabled; use the transaction pooler (6543) with full CA/hostname validation.
