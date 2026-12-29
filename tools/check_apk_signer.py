"""Verify install/update certificate continuity without exposing key material."""
import argparse
import pathlib
import re
import subprocess
import sys

# Historical 4.1/4.2 and initial 5.0 signer. Change only with a documented,
# user-approved signing-key migration and verified backup/reinstall procedure.
EXPECTED = 'dda9c537fb257b96805306df24194c45f8597c2d94f412671a67f56d8806503c'

def check(apksigner: str, apk: str, report_only: bool) -> bool:
    result = subprocess.run([apksigner, 'verify', '--print-certs', apk], capture_output=True, text=True)
    if result.returncode:
        print(f'APK signature verification failed: {pathlib.Path(apk).name}', file=sys.stderr)
        return False
    matches = re.findall(r'^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-fA-F:]+)\s*$', result.stdout, re.M)
    normalized = [v.replace(':', '').lower() for v in matches]
    actual = normalized[0] if len(normalized) == 1 else '<missing or multiple signers>'
    print(f'{pathlib.Path(apk).name}: public SHA-256 signer {actual}')
    if normalized != [EXPECTED]:
        print('Update certificate does not match the pinned historical signer. Do not distribute or uninstall the installed app.', file=sys.stderr)
        return report_only
    return True

parser = argparse.ArgumentParser()
parser.add_argument('--apksigner', required=True)
parser.add_argument('--report-only', action='store_true', help='Verify APK integrity; non-matching historical signer is reported but not required (test-only).')
parser.add_argument('apk', nargs='+')
args = parser.parse_args()
checks = [check(args.apksigner, apk, args.report_only) for apk in args.apk]
raise SystemExit(0 if all(checks) else 1)
