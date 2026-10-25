#!/usr/bin/env bash
# Phone helper (Git Bash, phone on USB with USB debugging).
#   ./android/phone.sh install   build the APK, install it and copy the advisor model
#   ./android/phone.sh model     export the model again from the database and copy it
#   ./android/phone.sh captures  bring the saved offer screens to ../data/captures
#   ./android/phone.sh decisions bring the offers log to ../data/decisions.jsonl and match it with the real trips (also the geocoder answers, and a list of addresses still unresolved)
#   ./android/phone.sh backup    copy what the app keeps on the phone (days, readings, weekly totals, settings, offers log) to ../data/backup-telemovel
#   ./android/phone.sh restore   put the latest backup back (after a reinstall; the app is stopped while it is copied)
#   ./android/phone.sh outcomes  judge the accepted offers (good / bad choice) and send ../data/outcomes.json to the phone
# Run from the app/ folder. EMAIL defaults to the local test account.
set -euo pipefail
export MSYS_NO_PATHCONV=1

ROOT="$(cd "$(dirname "$0")/../.." && pwd -W)"          # DriverIQ/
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
  decisions)
    # The log lives in the app's private folder (debug build): read it with run-as, add it to the PC copy,
    # match it with the trip histories and send what was found back to the phone.
    PULLED="$(cygpath -m "$(mktemp)")"
    "$ADB" exec-out "run-as $PKG cat files/decisions.jsonl" > "$PULLED" || true
    node "$ROOT/tools/collect/merge-decisions.mjs" "$PULLED" "$ROOT/data"
    rm -f "$PULLED"
    # The addresses the phone had to ask its geocoder about: the next model learns the streets they agree on.
    ANSWERS="$(cygpath -m "$(mktemp)")"
    "$ADB" exec-out "run-as $PKG cat files/geocoder-cache.json" > "$ANSWERS" || true
    node "$ROOT/tools/collect/merge-geocoder.mjs" "$ANSWERS" "$ROOT/data"
    rm -f "$ANSWERS"
    node "$ROOT/tools/collect/moradas-por-resolver.mjs" "$ROOT/data" || true
    node "$ROOT/tools/collect/match-decisions.mjs" "$ROOT/data"
    if [ -s "$ROOT/data/decisions-resolved.jsonl" ]; then
      "$ADB" push "$ROOT/data/decisions-resolved.jsonl" /data/local/tmp/decisions-resolved.jsonl
      "$ADB" shell "run-as $PKG sh -c 'cp /data/local/tmp/decisions-resolved.jsonl files/decisions-resolved.jsonl'"
      "$ADB" shell rm -f /data/local/tmp/decisions-resolved.jsonl
    fi
    ;;
  outcomes)
    # Run after "decisions" (it needs data/decisions.jsonl). Same private folder, through run-as.
    (cd "$ROOT/app" && npx tsx "$ROOT/tools/collect/match-decisions.ts" "$ROOT/data")
    if [ -s "$ROOT/data/outcomes.json" ]; then
      "$ADB" push "$ROOT/data/outcomes.json" /data/local/tmp/outcomes.json
      "$ADB" shell "run-as $PKG sh -c 'cp /data/local/tmp/outcomes.json files/outcomes.json'"
      "$ADB" shell rm -f /data/local/tmp/outcomes.json
    fi
    ;;
  backup)
    # What an uninstall would lose: the settings and every figure put in the app, the days worked and the offers log.
    DEST="$ROOT/data/backup-telemovel/$(date +%Y-%m-%d_%H%M)"
    mkdir -p "$DEST"
    N=0
    for f in shared_prefs/driveriq.xml shared_prefs/driveriq-day.xml files/days.jsonl files/decisions.jsonl files/decisions-resolved.jsonl files/outcomes.json files/geocoder-cache.json; do
      OUT="$DEST/$(basename "$f")"
      "$ADB" exec-out "run-as $PKG cat $f" > "$OUT" 2>/dev/null || true
      if [ -s "$OUT" ]; then N=$((N+1)); else rm -f "$OUT"; fi
    done
    rm -rf "$ROOT/data/backup-telemovel/ultima"
    cp -r "$DEST" "$ROOT/data/backup-telemovel/ultima"
    echo "Cópia de segurança: $N ficheiros em data/backup-telemovel/ultima"
    ;;
  restore)
    SRC="$ROOT/data/backup-telemovel/ultima"
    [ -d "$SRC" ] || { echo "Sem cópia em data/backup-telemovel/ultima"; exit 1; }
    "$ADB" shell am force-stop $PKG
    for f in driveriq.xml driveriq-day.xml; do
      [ -s "$SRC/$f" ] || continue
      "$ADB" push "$SRC/$f" /data/local/tmp/$f >/dev/null
      "$ADB" shell "run-as $PKG sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/$f shared_prefs/$f'"
      "$ADB" shell rm -f /data/local/tmp/$f
    done
    for f in days.jsonl decisions.jsonl decisions-resolved.jsonl outcomes.json geocoder-cache.json; do
      [ -s "$SRC/$f" ] || continue
      "$ADB" push "$SRC/$f" /data/local/tmp/$f >/dev/null
      "$ADB" shell "run-as $PKG sh -c 'mkdir -p files && cp /data/local/tmp/$f files/$f'"
      "$ADB" shell rm -f /data/local/tmp/$f
    done
    echo "Cópia posta de volta. Abre a DriverIQ."
    ;;
  *)
    sed -n '2,7p' "$0"
    exit 1
    ;;
esac
