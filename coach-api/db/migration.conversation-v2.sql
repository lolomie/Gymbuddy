-- Candidate only, admin review required. Do not execute on hosted DB.
BEGIN;
ALTER TABLE gymcoach.device DROP CONSTRAINT device_consent_version_check;
ALTER TABLE gymcoach.device ADD CONSTRAINT device_consent_version_check CHECK(consent_version IN ('coach-cloud-v1','coach-cloud-v2'));
ALTER POLICY device_lock ON gymcoach.device WITH CHECK(consent_version IN ('coach-cloud-v1','coach-cloud-v2'));
CREATE OR REPLACE FUNCTION gymcoach.verify_device(p_device text, p_consent text)
RETURNS boolean LANGUAGE sql STABLE SECURITY INVOKER SET search_path = pg_catalog, gymcoach AS $$
  SELECT p_consent IN ('coach-cloud-v1','coach-cloud-v2') AND EXISTS (
    SELECT 1 FROM gymcoach.device d WHERE d.device_hash = p_device AND d.consent_version = p_consent
      AND d.expires_at > statement_timestamp()
  );
$$;

CREATE OR REPLACE FUNCTION gymcoach.enroll_device(p_device text,p_invite text,p_consent text)
RETURNS text LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,gymcoach AS $$
DECLARE i gymcoach.invite%ROWTYPE; t timestamptz; inserted int;
BEGIN
  IF p_device IS NULL OR p_device !~ '^[0-9a-f]{64}$' OR p_invite IS NULL OR
     p_invite !~ '^[0-9a-f]{64}$' OR (p_consent IS NULL OR p_consent NOT IN ('coach-cloud-v1','coach-cloud-v2')) THEN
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

CREATE OR REPLACE FUNCTION gymcoach.claim_request(p_device text,p_consent text)
RETURNS text LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,gymcoach AS $$
DECLARE d gymcoach.device%ROWTYPE; usage gymcoach.device_budget%ROWTYPE; t timestamptz; today date;
BEGIN
  IF p_device IS NULL OR p_device !~ '^[0-9a-f]{64}$' OR
     (p_consent IS NULL OR p_consent NOT IN ('coach-cloud-v1','coach-cloud-v2')) THEN RETURN 'unauthorized'; END IF;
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
COMMIT;
