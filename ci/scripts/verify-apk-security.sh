#!/usr/bin/env bash
set -euo pipefail

APK="${1:?Usage: verify-apk-security.sh <path-to-apk> [--offline]}"
MODE="${2:-}"
echo "[woof-verify] Auditing $APK ${MODE}"

# Android SDK tools on PATH (CI runners vary)
if [[ -n "${ANDROID_HOME:-}" ]]; then
  LATEST_BT=$(ls -1 "$ANDROID_HOME/build-tools" 2>/dev/null | sort -V | tail -n1 || true)
  export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/build-tools/$LATEST_BT:$PATH"
fi

# 1. Exact forbidden DEX package prefix scan
FORBIDDEN_REGEX='^(com\.google\.android\.(gms|ads|ump|play)|com\.google\.firebase|com\.crashlytics|.*doubleclick|.*googlesyndication|.*pagead2|.*admob|.*app-measurement)'
HITS=$(apkanalyzer dex packages "$APK" | awk '{print $4}' | grep -E "$FORBIDDEN_REGEX" || true)
if [[ -n "$HITS" ]]; then
  echo "FAIL: Forbidden tracker/Google packages detected:"
  echo "$HITS"
  exit 1
fi
echo "PASS: Zero forbidden DEX packages"

# 2. 16 KB page-size alignment: DATA offset of STORED arsc/.so entries
python3 - "$APK" "${MODE:-debug}" <<'PY2'
import sys, struct, zipfile
apk, mode = sys.argv[1], sys.argv[2]
z = zipfile.ZipFile(apk)
raw = open(sys.argv[1], "rb")
bad = []
for i in z.infolist():
    needs = (i.filename == "resources.arsc" or i.filename.endswith(".so"))
    if not needs or i.compress_type != 0: continue
    raw.seek(i.header_offset)
    hdr = raw.read(30)
    fnlen, exlen = struct.unpack("<HH", hdr[26:30])
    data_off = i.header_offset + 30 + fnlen + exlen
    if data_off % 16384 != 0: bad.append(f"{i.filename}@{data_off % 16384}")
if bad:
    if sys.argv[2] == "release": sys.exit("FAIL: 16KB misaligned: " + ", ".join(bad))
    print("WARN: debug build not zipaligned (release gate still applies)")
else:
    print("PASS: 16 KB alignment verified (data offsets)")
PY2

# 3. Proper TLV APK Signing Block parser: 0x504b4453 must be ABSENT
python3 - "$APK" <<'PY'
import sys, struct
with open(sys.argv[1], "rb") as f:
    data = f.read()

eocd = data.rfind(b"\x50\x4b\x05\x06")
if eocd == -1:
    sys.exit("FAIL: Invalid APK (missing EOCD)")
cd_offset = struct.unpack("<I", data[eocd + 16 : eocd + 20])[0]
if cd_offset >= 24 and data[cd_offset - 16 : cd_offset] == b"APK Sig Block 42":
    block_size = struct.unpack("<Q", data[cd_offset - 24 : cd_offset - 16])[0]
    pos = cd_offset - block_size
    end = cd_offset - 24
    while pos + 12 <= end:
        entry_len = struct.unpack("<Q", data[pos : pos + 8])[0]
        entry_id = struct.unpack("<I", data[pos + 8 : pos + 12])[0]
        if entry_id == 0x504B4453:
            sys.exit("FAIL: Google DependencyInfoBlock (0x504b4453) found in APK Signing Block!")
        pos += 8 + entry_len
print("PASS: No DependencyInfoBlock (0x504b4453) present")
PY

# 4. Merged manifest checks
MANIFEST=$(apkanalyzer manifest print "$APK")
echo "$MANIFEST" | grep -q 'android:allowBackup="false"' || { echo "FAIL: allowBackup not false"; exit 1; }
echo "$MANIFEST" | grep -q 'android:dataExtractionRules=' || { echo "FAIL: dataExtractionRules missing"; exit 1; }

if [[ "$MODE" == "--offline" ]]; then
  if echo "$MANIFEST" | grep -q 'android.permission.INTERNET'; then
    echo "FAIL: Offline build (:app-foss) MUST NOT declare INTERNET permission!"
    exit 1
  fi
  echo "PASS: Zero INTERNET permission in :app-foss"
fi
echo "PASS: Merged manifest hardened"
