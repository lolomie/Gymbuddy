#!/usr/bin/env bash
# Run only on an already booted disposable Android emulator / free CI worker.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Android SDK required}"
: "${ANDROID_SERIAL:?Explicit disposable emulator serial required}"
[[ "${GITHUB_ACTIONS:-}" == true && "${CREW_CONTRACT_DISPOSABLE:-}" == 1 ]] || { echo "Disposable CI runner only"; exit 1; }
[[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]]
adb get-state | grep -Fx device
test -z "${CREW_PG_DSN:-}"
test -z "${VERCEL:-}"
test ! -f local.properties
tmp="$(mktemp -d "${TMPDIR:-/tmp}/gymos-crew-contract-XXXXXXXX")"
chmod 700 "$tmp"
server_pid=''
reverse_installed=0
cleanup() {
  local rc=$?
  trap - EXIT
  if [[ "$reverse_installed" == 1 ]]; then adb reverse --remove tcp:8443 >/dev/null 2>&1 || true; fi
  if [[ -n "$server_pid" ]]; then kill "$server_pid" 2>/dev/null || true; wait "$server_pid" 2>/dev/null || true; fi
  rm -rf -- "$tmp"
  exit "$rc"
}
trap cleanup EXIT
umask 077
export CREW_CONTRACT_DIR="$tmp" CREW_DB="$tmp/fixture.sqlite" CREW_ENABLED=1
export CREW_USERNAME_ACCOUNTS=1 CREW_SELF_ENROLLMENT=0 CREW_MEDIA_ENABLED=0
export CREW_RATE_PEPPER="$(printf 'ab%.0s' {1..32})"
unset CREW_ENROLLMENT_START_UTC CREW_ENROLLMENT_END_UTC
python tools/crew_https_fixture.py
test -f "$CREW_DB"
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -sha256 -subj '/CN=GYMOS ephemeral test CA' \
   -addext 'basicConstraints=critical,CA:TRUE' -addext 'keyUsage=critical,keyCertSign,cRLSign' \
   -keyout "$tmp/ca.key" -out "$tmp/ca.pem" >/dev/null 2>&1
openssl req -new -newkey rsa:2048 -nodes -subj '/CN=127.0.0.1' -keyout "$tmp/server.key" -out "$tmp/server.csr" >/dev/null 2>&1
printf '%s\n' 'subjectAltName=IP:127.0.0.1' 'basicConstraints=critical,CA:FALSE' 'keyUsage=critical,digitalSignature,keyEncipherment' 'extendedKeyUsage=serverAuth' > "$tmp/ext.cnf"
openssl x509 -req -in "$tmp/server.csr" -CA "$tmp/ca.pem" -CAkey "$tmp/ca.key" -CAcreateserial -days 1 -sha256 -extfile "$tmp/ext.cnf" -out "$tmp/server.pem" >/dev/null 2>&1
python -m uvicorn --app-dir crew server:app --host 127.0.0.1 --port 8443 --ssl-keyfile "$tmp/server.key" --ssl-certfile "$tmp/server.pem" --no-access-log --log-level warning >"$tmp/server.log" 2>&1 &
server_pid=$!
for i in {1..40}; do
  kill -0 "$server_pid" || exit 1
  if curl --noproxy '*' --cacert "$tmp/ca.pem" -fsS --max-time 2 -X POST -H 'Content-Type: application/json' --data '{"op":"capabilities"}' https://127.0.0.1:8443/v1 >"$tmp/cap.json"; then break; fi
  sleep 0.5
done
python -c 'import json,sys; assert json.load(open(sys.argv[1]))==dict(usernameAccounts=True,registrationEnabled=False,mediaEnabled=False)' "$tmp/cap.json"
# The standard build remains offline and the contract flag is off.
./gradlew --no-daemon -PcrewContractTest=false -PcrewUrl= -PcrewPush=false -PlocalAiRuntime=false -PlocalePilot=false -PappearancePreview=false -PonlineKnowledgePreview=false :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
grep -F 'CREW_CONTRACT_TEST = false;' app/build/generated/source/buildConfig/debug/de/gymos/BuildConfig.java
"$ANDROID_HOME/build-tools/35.0.0/aapt" dump permissions app/build/outputs/apk/debug/app-debug.apk > "$tmp/standard-permissions.txt"
! grep -F 'android.permission.INTERNET' "$tmp/standard-permissions.txt"
# Explicit isolated debug build only. No local model, coach provider, push or live endpoint.
./gradlew --no-daemon -PcrewContractTest=true -PcrewUrl=https://127.0.0.1:8443/v1 -PcrewPush=false -PlocalAiRuntime=false -PlocalePilot=false -PappearancePreview=false -PonlineKnowledgePreview=false :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
config=app/build/generated/source/buildConfig/debug/de/gymos/BuildConfig.java
grep -F 'CREW_CONTRACT_TEST = true;' "$config"
grep -F 'LOCAL_AI_RUNTIME = false;' "$config"
grep -F 'CREW_URL = "https://127.0.0.1:8443/v1";' "$config"
"$ANDROID_HOME/build-tools/35.0.0/aapt" dump permissions app/build/outputs/apk/debug/app-debug.apk | grep -F 'android.permission.INTERNET'
adb reverse tcp:8443 tcp:8443
reverse_installed=1
adb install app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm clear de.gymos
ca="$(openssl x509 -in "$tmp/ca.pem" -outform DER | base64 -w0)"
timeout 240 adb shell am instrument -w -e class de.gymos.CrewHttpsContractDeviceTest#realTlsClosedPilotPrivateFriendJourney -e crewTestCa "$ca" de.gymos.test/androidx.test.runner.AndroidJUnitRunner | tee "$tmp/test.log"
grep -E '^OK \(1 test\)' "$tmp/test.log"
! grep -E 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed|INSTRUMENTATION_ABORTED' "$tmp/test.log"
# No artifact upload, no APK distribution. Disposable runner removes all files.
