#!/usr/bin/env bash
# Phone helper (Git Bash, phone on USB with USB debugging).
#   ./android/phone.sh install   build the APK, install it and copy the advisor model
#   ./android/phone.sh model     export the model again from the database and copy it
#   ./android/phone.sh captures  bring the saved offer screens to ../data/captures
# Run from the app/ folder. EMAIL defaults to the local test account.
set -euo pipefail
export MSYS_NO_PATHCONV=1

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"          # DriverIQ/
ADB="${ADB:-$ROOT/tools/scrcpy-win64-v5.0.1/adb.exe}"
EMAIL="${EMAIL:-motorista.teste@driveriq.test}"
MODEL="$ROOT/data/advisor-model.json"
PKG=pt.driveriq.advisor
DEST=/sdcard/Android/data/$PKG/files

export_model() {
  (cd "$ROOT/app" && npx tsx --require dotenv/config scripts/export-advisor-model.ts --email "$EMAIL" --out "$MODEL")
}

push_model() {
  # Into the app's private folder (works for this debug build), and its external folder as a fallback.
  "$ADB" push "$MODEL" /data/local/tmp/advisor-model.json
  "$ADB" shell "run-as $PKG sh -c 'mkdir -p files && cp /data/local/tmp/advisor-model.json files/advisor-model.json'" || true
  "$ADB" shell rm -f /data/local/tmp/advisor-model.json
  "$ADB" shell mkdir -p "$DEST"
  "$ADB" push "$MODEL" "$DEST/advisor-model.json"
}

case "${1:-}" in
  install)
    export JAVA_HOME="$ROOT/.toolchain/jdk"
    (cd "$ROOT/app/android" && ./gradlew --no-daemon -q assembleDebug)
    "$ADB" install -r "$ROOT/app/android/app/build/outputs/apk/debug/app-debug.apk"
    [ -f "$MODEL" ] || export_model
    push_model
    echo "Feito. No telemóvel: abrir DriverIQ → 'Ativar a leitura das propostas'."
    ;;
  model)
    export_model
    push_model
    ;;
  captures)
    mkdir -p "$ROOT/data/captures"
    "$ADB" pull "$DEST/captures/." "$ROOT/data/captures/"
    ;;
  *)
    sed -n '2,6p' "$0"
    exit 1
    ;;
esac
