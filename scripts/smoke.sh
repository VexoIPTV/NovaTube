#!/usr/bin/env bash
# Rauchtest für VexoTube auf dem Emulator.
# Aufruf aus dem Projektordner: bash scripts/smoke.sh (das macht .github/workflows/smoke.yml).
#
# Geprüft wird nur: Die Debug-App lässt sich installieren, startet, stürzt nicht ab und lässt sich mit dem
# D-Pad bedienen. Eine Verbindung zu YouTube ist dafür nicht nötig.
#
# Ergebnisse im Projektordner:
#   shots/NN-name.png    Bildschirmfoto nach jedem Schritt
#   logcat.txt           komplettes Logcat
#   fehlerprotokoll.txt  Fehlerprotokoll der App (falls lesbar)
#   bericht.txt          Bewertung in Klartext
# Ende mit Exit-Code 1, wenn ein Absturz, ein ANR oder ein beendeter Prozess gefunden wurde.

# Bewusst kein "set -e": Eine einzelne fehlschlagende Eingabe soll den Lauf nicht abbrechen.
set -u

PKG="app.novatube.tv"                 # applicationId (der Debug-Build hat kein Suffix, siehe app/build.gradle.kts)
ACTIVITY="app.novatube.MainActivity"  # namespace "app.novatube" + ".MainActivity" aus dem Manifest
APK="${APK:-app/build/outputs/apk/debug/app-debug.apk}"
API_LEVEL="${API_LEVEL:-unbekannt}"

SHOTS_DIR="shots"
LOGCAT_FILE="logcat.txt"
CRASH_FILE="fehlerprotokoll.txt"
REPORT_FILE="bericht.txt"
# Hier legt die App ihr Fehlerprotokoll ab (getExternalFilesDir, siehe CrashLog.kt).
CRASH_REMOTE="/sdcard/Android/data/$PKG/files/VexoTube-Fehlerprotokoll.txt"

# Tastencodes (android.view.KeyEvent)
K_BACK=4
K_UP=19
K_DOWN=20
K_LEFT=21
K_RIGHT=22
K_CENTER=23
K_WAKEUP=224

problems=0
warnings=0
key_errors=0
shot_no=0

# ---------- Hilfsfunktionen ----------

log() {
  echo "[smoke] $*"
}

report() {
  echo "$*" | tee -a "$REPORT_FILE"
}

problem() {
  problems=$((problems + 1))
  report "FEHLER: $*"
  echo "::error::$*"
}

warn() {
  warnings=$((warnings + 1))
  report "Hinweis: $*"
  echo "::warning::$*"
}

# Shell auf dem Gerät. Stdin wird gesperrt, damit adb nichts vom Skript verschluckt.
dsh() {
  adb shell "$@" < /dev/null
}

# Eine Taste senden, danach kurz warten. Ein Fehler wird nur gezählt und gemeldet.
key() {
  local code="$1" pause="${2:-0.7}"
  if ! dsh input keyevent "$code" > /dev/null 2>&1; then
    key_errors=$((key_errors + 1))
    log "Taste $code konnte nicht gesendet werden."
  fi
  sleep "$pause"
}

# Dieselbe Taste mehrmals senden: repeat_key ANZAHL TASTE [PAUSE]
repeat_key() {
  local count="$1" code="$2" pause="${3:-0.5}" i
  for ((i = 0; i < count; i++)); do
    key "$code" "$pause"
  done
}

# Bildschirmfoto als shots/NN-name.png (NN zählt hoch).
shot() {
  local name="$1" file
  shot_no=$((shot_no + 1))
  file=$(printf '%s/%02d-%s.png' "$SHOTS_DIR" "$shot_no" "$name")
  if adb exec-out screencap -p < /dev/null > "$file" 2> /dev/null && [ "$(wc -c < "$file")" -gt 2000 ]; then
    log "Bild gespeichert: $file"
  else
    rm -f "$file"
    warn "Bildschirmfoto \"$name\" ist fehlgeschlagen."
  fi
}

# Prozess-ID der App (leer, wenn sie nicht läuft). Erst pidof, sonst ps (ältere Geräte haben kein pidof).
app_pid() {
  local out
  out=$(dsh pidof "$PKG" 2> /dev/null | tr -d '\r' | grep -E '^[0-9 ]+$' | head -n 1)
  if [ -z "$out" ]; then
    out=$(dsh "ps -A 2>/dev/null || ps" 2> /dev/null | tr -d '\r' | awk -v p="$PKG" '$NF == p { print $2; exit }')
  fi
  echo "$out"
}

# Bildschirmtexte über uiautomator lesen (nur ein Versuch, kann bei dauernden Animationen fehlschlagen).
ui_text() {
  timeout 45 adb shell "rm -f /data/local/tmp/nt-ui.xml; uiautomator dump /data/local/tmp/nt-ui.xml >/dev/null 2>&1; cat /data/local/tmp/nt-ui.xml 2>/dev/null" \
    < /dev/null 2> /dev/null | tr -d '\r'
}

# Steht der Einrichtungs-Assistent noch auf dem Bildschirm? (0 = ja, 1 = nein oder nicht feststellbar)
einrichtung_offen() {
  local text
  text=$(ui_text)
  case "$text" in
    *"berspringen"* | *"VexoTube starten"*) return 0 ;;
    *) return 1 ;;
  esac
}

# ---------- Schritte ----------

prepare_device() {
  log "Warte auf das Gerät ..."
  adb wait-for-device
  local i
  for i in $(seq 1 60); do
    if [ "$(dsh getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = "1" ]; then
      break
    fi
    sleep 2
  done
  dsh input keyevent "$K_WAKEUP" > /dev/null 2>&1
  # Bildschirm anlassen, keine Fehlerfenster fremder Systemprozesse (die würden die Tasten abfangen).
  dsh svc power stayon true > /dev/null 2>&1
  dsh settings put system screen_off_timeout 1800000 > /dev/null 2>&1
  dsh settings put global hide_error_dialogs 1 > /dev/null 2>&1
  # Größerer Logcat-Puffer, damit frühe Meldungen nicht überschrieben werden; dann leeren.
  adb logcat -G 16M < /dev/null > /dev/null 2>&1
  adb logcat -c < /dev/null > /dev/null 2>&1

  report "Testlauf Emulator, API-Stufe $API_LEVEL"
  report "Android $(dsh getprop ro.build.version.release 2> /dev/null | tr -d '\r'), ABI $(dsh getprop ro.product.cpu.abi 2> /dev/null | tr -d '\r')"
}

# Fernseh-Auflösung sicherstellen: 1920x1080 quer. Nur wenn das Profil sie nicht schon liefert, wird sie gesetzt.
ensure_tv_size() {
  local size
  size=$(dsh wm size 2> /dev/null | tr -d '\r' | tr '\n' ' ')
  log "Bildschirm: $size"
  case "$size" in
    *1920x1080*) ;;
    *)
      log "Setze 1920x1080 mit Dichte 320."
      dsh wm size 1920x1080 > /dev/null 2>&1
      dsh wm density 320 > /dev/null 2>&1
      size=$(dsh wm size 2> /dev/null | tr -d '\r' | tr '\n' ' ')
      ;;
  esac
  report "Bildschirm: $size, $(dsh wm density 2> /dev/null | tr -d '\r' | tr '\n' ' ')"
}

install_app() {
  if [ ! -f "$APK" ]; then
    problem "Debug-APK nicht gefunden: $APK"
    return 1
  fi
  local attempt out
  for attempt in 1 2 3; do
    out=$(adb install -r -t "$APK" < /dev/null 2>&1)
    echo "$out"
    if echo "$out" | grep -q "Success"; then
      report "Installation: ok"
      return 0
    fi
    log "Installation, Versuch $attempt, fehlgeschlagen."
    sleep 5
  done
  problem "Die App ließ sich nicht installieren."
  return 1
}

start_app() {
  local out total
  out=$(dsh am start -W -n "$PKG/$ACTIVITY" 2>&1 | tr -d '\r')
  echo "$out"
  if echo "$out" | grep -qE "^Error|Exception"; then
    problem "Die App ließ sich nicht starten (am start meldet einen Fehler)."
    return 1
  fi
  total=$(echo "$out" | grep -o 'TotalTime: [0-9]*' | head -n 1)
  report "Start: ok${total:+, $total ms}"
  return 0
}

# Einrichtungs-Assistent beim ersten Start: Willkommen, Aussehen, Wiedergabe, Abos, Fertig.
run_onboarding() {
  log "Einrichtungs-Assistent: drei Seiten mit OK bestätigen."
  shot "einrichtung-seite-1"
  local i
  for i in 2 3 4; do
    key "$K_CENTER" 2.5
    shot "einrichtung-seite-$i"
  done
  # Auf der Seite "Abos" würde OK den Handy-Server starten. Stattdessen: ein Knopf nach links ("überspringen") und OK.
  key "$K_LEFT" 1.5
  key "$K_CENTER" 4
  shot "nach-einrichtung"
  # Steht der Assistent noch da (anderer Ablauf als gedacht)? Dann großzügig weiter bestätigen.
  local round closed=0
  for round in 1 2 3 4; do
    if ! einrichtung_offen; then
      closed=1
      break
    fi
    log "Einrichtung noch offen, Runde $round: weiter bestätigen."
    key "$K_LEFT" 1
    key "$K_CENTER" 3
    key "$K_CENTER" 3
  done
  if [ "$closed" -eq 0 ] && einrichtung_offen; then
    warn "Der Einrichtungs-Assistent war am Ende noch offen. Siehe Bilder."
  fi
  shot "nach-einrichtung-geprueft"
}

tour_startseite() {
  log "Startseite: durch den Inhalt bewegen."
  sleep 6
  shot "startseite"
  repeat_key 3 "$K_DOWN" 0.8
  shot "startseite-unten"
  repeat_key 3 "$K_RIGHT" 0.8
  shot "startseite-rechts"
  repeat_key 3 "$K_UP" 0.8
  shot "startseite-oben"
}

# Seitenleiste: ganz nach links und oben, dann INDEX Einträge nach unten, OK wählt den Eintrag.
# Reihenfolge: 0 Start, 1 Suche, 2 Abos, 3 Playlists, 4 Verlauf, 5 Einstellungen.
open_tab() {
  local index="$1" name="$2"
  repeat_key 10 "$K_LEFT" 0.3
  repeat_key 7 "$K_UP" 0.3
  repeat_key "$index" "$K_DOWN" 0.6
  key "$K_CENTER" 3
  shot "tab-$name"
}

tour_tabs() {
  log "Seitenleiste: alle Bereiche öffnen."
  open_tab 2 "abos"
  open_tab 3 "playlists"
  open_tab 4 "verlauf"
  open_tab 5 "einstellungen"
  # Einstellungen: erst alle Kategorien links durchgehen (Inhalt rechts wechselt mit), dann in den Inhalt.
  shot "einstellungen-start"
  local k
  for k in 1 2 3 4 5 6 7; do
    key "$K_DOWN" 0.8
    shot "kategorie-$k"
  done
  repeat_key 7 "$K_UP" 0.3
  # Nichts verstellen und nichts auslösen: im Inhalt nur durchblättern.
  key "$K_RIGHT" 1.5
  shot "einstellungen-inhalt"
  local i
  for i in 1 2 3; do
    repeat_key 3 "$K_DOWN" 0.6
    shot "einstellungen-weiter-$i"
  done
  # Die Suche kommt zuletzt: Sie öffnet die Bildschirmtastatur und nimmt danach alle Tasten.
  open_tab 1 "suche"
  # Schließt die Bildschirmtastatur, sonst geht die App zur Startseite zurück.
  key "$K_BACK" 2.5
}

tour_zurueck() {
  log "Zurück-Taste und Neustart der Oberfläche."
  key "$K_BACK" 3
  shot "zurueck-1"
  key "$K_BACK" 3
  shot "zurueck-2"
  # Warmstart: Ist die Oberfläche beendet, startet sie neu, sonst kommt sie nach vorn.
  if start_app; then
    sleep 8
    shot "nach-neustart"
  fi
}

# ---------- Auswertung ----------

collect_logs() {
  adb logcat -b all -d -v threadtime < /dev/null > "$LOGCAT_FILE" 2> /dev/null
  if [ ! -s "$LOGCAT_FILE" ]; then
    adb logcat -d -v threadtime < /dev/null > "$LOGCAT_FILE" 2> /dev/null
  fi
  dsh "[ -f '$CRASH_REMOTE' ] && cat '$CRASH_REMOTE'" 2> /dev/null | tr -d '\r' > "$CRASH_FILE"
  if [ ! -s "$CRASH_FILE" ]; then
    rm -f "$CRASH_FILE"
  fi
}

# Zeilennummer der ersten "FATAL EXCEPTION", bei der in den nächsten Zeilen unser Prozess steht.
fatal_line() {
  awk -v pkg="$PKG" '
    /FATAL EXCEPTION/ { start = NR; left = 3; next }
    left > 0 {
      if (index($0, "Process: " pkg) > 0) { print start; exit }
      left--
    }
  ' "$LOGCAT_FILE"
}

# Gibt etwa 80 Zeilen des Logcats ab Zeile $1 aus.
show_excerpt() {
  local line="$1" title="$2" from
  from=$((line > 2 ? line - 2 : 1))
  echo "----- $title (Logcat ab Zeile $from) -----"
  sed -n "${from},$((from + 79))p" "$LOGCAT_FILE"
  echo "----- Ende des Auszugs -----"
}

# Ist der Bildschirm nach den Eingaben immer derselbe geblieben?
check_screens_changed() {
  local count distinct
  count=$(find "$SHOTS_DIR" -name '*.png' 2> /dev/null | wc -l)
  if [ "$count" -ge 6 ]; then
    distinct=$(md5sum "$SHOTS_DIR"/*.png | awk '{ print $1 }' | sort -u | wc -l)
    report "Bildschirmfotos: $count, davon verschieden: $distinct"
    if [ "$distinct" -le 2 ]; then
      warn "Fast alle Bildschirmfotos sind gleich. Die Oberfläche reagiert vielleicht nicht auf Eingaben."
    fi
  fi
}

evaluate() {
  local n pid

  pid=$(app_pid)
  if [ -z "$pid" ]; then
    problem "Der Prozess von $PKG läuft am Ende nicht mehr."
  else
    report "Prozess läuft am Ende: ja (PID $pid)"
  fi

  if ! dsh "dumpsys activity activities" 2> /dev/null | grep -E "mResumedActivity|topResumedActivity|mFocusedActivity" | grep -q "$PKG"; then
    warn "Die App ist am Ende nicht die oberste Activity (ein Fremdfenster oder ein Absturz?)."
  fi

  collect_logs

  n=$(fatal_line)
  if [ -n "$n" ]; then
    problem "Absturz gefunden (FATAL EXCEPTION in $PKG)."
    show_excerpt "$n" "Absturz"
  fi

  n=$(grep -nF "ANR in $PKG" "$LOGCAT_FILE" | head -n 1 | cut -d: -f1)
  if [ -n "$n" ]; then
    problem "App reagiert nicht (ANR in $PKG)."
    show_excerpt "$n" "ANR"
  fi

  n=$(grep -nE "Fatal signal [0-9]+.*\($PKG\)|>>> $PKG <<<" "$LOGCAT_FILE" | head -n 1 | cut -d: -f1)
  if [ -n "$n" ]; then
    problem "Absturz im Systemcode gefunden (Fatal signal in $PKG)."
    show_excerpt "$n" "Fatal signal"
  fi

  if [ -f "$CRASH_FILE" ]; then
    if grep -q "ABSTURZ" "$CRASH_FILE"; then
      problem "Das Fehlerprotokoll der App enthält einen Absturz."
      head -n 60 "$CRASH_FILE"
    fi
    if grep -q "Speicher knapp" "$CRASH_FILE"; then
      warn "Die App meldet im Fehlerprotokoll knappen Speicher."
    fi
  fi

  if [ "$key_errors" -gt 0 ]; then
    warn "$key_errors Tastendrücke konnten nicht gesendet werden."
  fi

  check_screens_changed
}

finish() {
  evaluate
  report ""
  if [ "$problems" -gt 0 ]; then
    report "ERGEBNIS: FEHLGESCHLAGEN ($problems Fehler, $warnings Hinweise)"
  else
    report "ERGEBNIS: BESTANDEN ($warnings Hinweise)"
  fi
  if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
    {
      echo "## Testlauf Emulator, API $API_LEVEL"
      echo
      echo '```'
      cat "$REPORT_FILE"
      echo '```'
    } >> "$GITHUB_STEP_SUMMARY"
  fi
  if [ "$problems" -gt 0 ]; then
    exit 1
  fi
  exit 0
}

# ---------- Ablauf ----------

mkdir -p "$SHOTS_DIR"
: > "$REPORT_FILE"

prepare_device
ensure_tv_size
shot "geraet-bereit"

if ! install_app; then
  finish
fi

if ! start_app; then
  finish
fi

log "Warte 15 Sekunden auf den Start ..."
sleep 15
shot "nach-15-sekunden"

if [ -z "$(app_pid)" ]; then
  problem "Der Prozess läuft 15 Sekunden nach dem Start nicht mehr."
  finish
fi

run_onboarding
tour_startseite
tour_tabs
tour_zurueck
finish
