#!/usr/bin/env bash
# Smoke-Test der Release-APK (R8/Minify), wie F-Droid sie baut (#108).
#
# Signiert die unsignierte Release-APK mit einem Wegwerf-Schlüssel, installiert
# sie, startet die App und lässt monkey zufällige Eingaben machen. Schlägt fehl,
# wenn die App abstürzt (Crash-Log oder monkey-Abbruch). ANRs werden ignoriert,
# da der Emulator in der CI dafür zu langsam und zu unzuverlässig ist.
#
# Aufruf: tools/ci/release-smoke-test.sh <unsigned-release.apk> <output-dir>

set -u
cd "$(dirname "$0")/../.." || exit 1

UNSIGNED_APK=${1:?Aufruf: $0 <unsigned-release.apk> <output-dir>}
OUT=${2:?Aufruf: $0 <unsigned-release.apk> <output-dir>}
ADB=${ADB:-adb}
EVENTS=${EVENTS:-4000}
SEEDS=${SEEDS:-"108 1080 10800"}
PACKAGE=$(sed -n -E 's/^ *applicationId = "([^"]+)".*/\1/p' uhabits-android/build.gradle.kts)

mkdir -p "$OUT"
BUILD_TOOLS=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
KEYSTORE="$OUT/smoke.keystore"
SIGNED_APK="$OUT/release-smoke.apk"

keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias smoke -keyalg RSA -keysize 2048 -validity 1 -dname "CN=smoke" > /dev/null 2>&1 || exit 1
"$BUILD_TOOLS/zipalign" -f -p 4 "$UNSIGNED_APK" "$OUT/aligned.apk" || exit 1
"$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android \
    --out "$SIGNED_APK" "$OUT/aligned.apk" || exit 1

$ADB install -r "$SIGNED_APK" || exit 1

# Systemhinweis "Viewing full screen" (Einführung läuft im Vollbild) als gesehen
# markieren, sonst verdeckt er die App.
$ADB shell settings put secure immersive_mode_confirmations confirmed
$ADB logcat -c

status=0

# 1. Kaltstart: die App muss nach dem Start noch laufen.
$ADB shell monkey -p "$PACKAGE" -c android.intent.category.LAUNCHER 1 > /dev/null
sleep 5
if ! $ADB shell pidof "$PACKAGE" > /dev/null; then
    echo "::error::Release-APK läuft nach dem Start nicht mehr."
    status=1
fi

# Tippt auf die Mitte der ersten View, deren resource-id oder Text auf das
# Muster passt (uiautomator dump). Rückgabe 1, wenn keine gefunden wurde.
tap_view() {
    local pattern=$1 bounds
    $ADB shell uiautomator dump /sdcard/ui.xml > "$OUT/uiautomator.txt" 2>&1
    $ADB pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1 || return 1
    bounds=$(tr '>' '\n' < "$OUT/ui.xml" |
        grep -E "(resource-id|text)=\"($pattern)\"" | head -1 |
        sed -n -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/p')
    [ -n "$bounds" ] || return 1
    set -- $bounds
    $ADB shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
}

# Bildschirmfoto ins Ausgabeverzeichnis, zur Fehlersuche.
screenshot() {
    $ADB exec-out screencap -p > "$OUT/screen-$1.png" 2>/dev/null || true
}

# 2. Die Einführung beim ersten Start überspringen, sonst landen fast alle
#    monkey-Eingaben dort statt in der eigentlichen App.
if tap_view "$PACKAGE:id/skip|SKIP|Skip"; then
    echo "Einführung übersprungen."
else
    echo "::warning::Skip-Schaltfläche der Einführung nicht gefunden."
fi
sleep 2
screenshot after-skip

# 3. Fester Ablauf: Gewohnheiten anlegen und öffnen (Editor, Habit-Ansicht,
#    Diagramme), damit diese Bildschirme sicher im Release-Build laufen und
#    monkey danach eine gefüllte Liste vorfindet.
step() {
    local name=$1 pattern=$2 i
    for i in 1 2 3 4 5 6 7 8 9 10; do
        if tap_view "$pattern"; then
            sleep 1
            return 0
        fi
        sleep 1
    done
    echo "::error::Ablauf: Schritt \"$name\" nicht möglich, \"$pattern\" nicht gefunden."
    screenshot "step-failed"
    status=1
    return 1
}

# Rückgabe 0, wenn eine View mit passender resource-id oder passendem Text sichtbar ist.
visible() {
    $ADB shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 &&
        $ADB pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1 &&
        tr '>' '\n' < "$OUT/ui.xml" | grep -qE "(resource-id|text)=\"($1)\""
}

# Closes the keyboard if it is open (BACK would leave the screen if it was not).
hide_keyboard() {
    if $ADB shell dumpsys input_method | grep -q "mInputShown=true"; then
        $ADB shell input keyevent KEYCODE_BACK
        sleep 1
    fi
}

# Scrolls the editor until the view with the given id is on screen. Slow drags do not fling;
# scroll back up if it was passed.
scroll_to() {
    local id=$1 size w h i
    size=$($ADB shell wm size | grep -oE "[0-9]+x[0-9]+" | tail -1)
    w=${size%x*}
    h=${size#*x}
    for i in 1 2 3 4 5 6 7 8 9 10; do
        visible "$PACKAGE:id/$id" && return 0
        $ADB shell input swipe $((w / 2)) $((h * 60 / 100)) $((w / 2)) $((h * 40 / 100)) 800
        sleep 1
    done
    for i in 1 2 3 4 5 6 7 8 9 10; do
        visible "$PACKAGE:id/$id" && return 0
        $ADB shell input swipe $((w / 2)) $((h * 40 / 100)) $((w / 2)) $((h * 60 / 100)) 800
        sleep 1
    done
}

# Legt eine Gewohnheit über den Editor an. Mit drittem Argument wird es als Ziel
# eingetragen (Pflichtfeld bei messbaren Gewohnheiten).
create_habit() {
    local type_id=$1 name=$2 target=${3:-}
    step "Neue Gewohnheit" "$PACKAGE:id/actionCreateHabit" &&
        step "Aufbauen" "$PACKAGE:id/buttonBuild" &&
        step "Typ" "$PACKAGE:id/$type_id" &&
        step "Name" "$PACKAGE:id/nameInput" &&
        $ADB shell input text "$name" || return 1
    if [ -n "$target" ]; then
        # The target field is below the fold (unit type, source, unit and step size come first).
        # Close the keyboard first: with it open, only a thin strip of the fields is left (less
        # still when the save button does not give way in time), and a swipe can land on the save
        # button or fling past the field. Slow drags do not fling; scroll back up if it was passed.
        hide_keyboard
        # A measurable habit has no unit type preselected: choose one (see #266)
        scroll_to unitKindPicker
        step "Einheitentyp" "$PACKAGE:id/unitKindPicker" &&
            step "Eigene Einheit" "Own unit" || return 1
        # The target is set in the target sheet (the "Target" row, see #309). It starts with a
        # schedule, so only the amount is typed; the keyboard has to be closed to reach "Apply".
        scroll_to frequencyPicker
        step "Ziel" "$PACKAGE:id/frequencyPicker" &&
            step "Ziel-Feld" "$PACKAGE:id/scheduleTarget" && $ADB shell input text "$target" || return 1
        hide_keyboard
        step "Übernehmen" "$PACKAGE:id/scheduleApply" || return 1
    fi
    # The save button gives way to the fields while the keyboard is open
    hide_keyboard
    step "Speichern" "$PACKAGE:id/buttonSave" || return 1
    sleep 1
    if visible "$PACKAGE:id/buttonSave"; then
        echo "::error::Ablauf: \"$name\" ließ sich nicht speichern, der Editor ist noch offen."
        screenshot "save-failed"
        status=1
        $ADB shell input keyevent KEYCODE_BACK
        $ADB shell input keyevent KEYCODE_BACK
        return 1
    fi
}

echo "::group::Fester Ablauf"
create_habit buttonYesNo "Smoke_yes_no" && echo "Gewohnheit Ja/Nein angelegt."
create_habit buttonMeasurable "Smoke_measurable" 5 && echo "Messbare Gewohnheit angelegt."
if step "Gewohnheit öffnen" "Smoke_yes_no"; then
    sleep 2
    screenshot show-habit
    $ADB shell input keyevent KEYCODE_BACK
    echo "Habit-Ansicht geöffnet."
fi
screenshot after-steps
echo "::endgroup::"

# 4. Zufällige Eingaben in der App (ohne Systemtasten, damit monkey die App
#    nicht verlässt), in mehreren Runden mit verschiedenen Seeds.
: > "$OUT/monkey.txt"

# Counts the crashes of the app in a dump of the crash buffer and prints "<own> <framework>".
# A crash is "framework" when none of its stack frames lies outside the Android platform, for
# example the NullPointerException in ScrollCaptureViewSupport on Android 14: it is not ours to
# fix. Frames of the app (also obfuscated ones, R8 renames them to short names) never start with
# a platform package, so such a crash counts as "own".
crash_counts() {
    awk -v pkg="$PACKAGE" '
        function flush() { if (mine) { if (own) o++; else f++ } mine = 0; own = 0 }
        /AndroidRuntime: FATAL EXCEPTION/ { flush(); active = 1; next }
        active && /AndroidRuntime: Process: / { mine = index($0, "Process: " pkg ",") > 0; next }
        active && /AndroidRuntime:[ \t]+at / {
            frame = $0
            sub(/.*AndroidRuntime:[ \t]+at /, "", frame)
            if (frame !~ /^(android|com\.android|java|javax|dalvik|libcore|sun)\./) own = 1
        }
        END { flush(); print o + 0, f + 0 }
    ' "$1"
}

# monkey zieht mit Wischgesten vom oberen Rand die Schnelleinstellungen herunter
# und tippt dann nur noch dort. Eine Schleife klappt sie während der Läufe zu.
( while true; do $ADB shell cmd statusbar collapse > /dev/null 2>&1; sleep 2; done ) &
collapser=$!
trap 'kill $collapser 2> /dev/null' EXIT
for seed in $SEEDS; do
    echo "::group::monkey ($EVENTS Ereignisse, Seed $seed)"
    $ADB shell monkey -p "$PACKAGE" -s "$seed" --throttle 50 --pct-syskeys 0 \
        --pct-appswitch 0 --ignore-timeouts -v "$EVENTS" > "$OUT/monkey-$seed.txt" 2>&1
    monkey_status=$?
    cat "$OUT/monkey-$seed.txt" >> "$OUT/monkey.txt"
    screenshot "after-monkey-$seed"
    tail -n 5 "$OUT/monkey-$seed.txt"
    echo "::endgroup::"
    if [ $monkey_status -ne 0 ] || grep -q "// CRASH" "$OUT/monkey-$seed.txt"; then
        $ADB logcat -d -b crash > "$OUT/crash.txt"
        read -r own framework <<< "$(crash_counts "$OUT/crash.txt")"
        if [ "$own" -eq 0 ] && [ "$framework" -gt 0 ]; then
            echo "::warning::monkey stopped early with seed $seed: crash inside the Android framework, no frame of the app (see monkey-$seed.txt and crash.txt). Not counted as a failure."
        else
            echo "::error::monkey hat mit Seed $seed einen Absturz der Release-APK gemeldet (siehe monkey-$seed.txt)."
            status=1
        fi
    fi
done
kill $collapser 2> /dev/null

# 5. Crash buffer: every FATAL EXCEPTION of the app that runs through the app's own code is an
#    error. A crash entirely inside the Android framework is only a warning.
$ADB logcat -d -b crash > "$OUT/crash.txt"
$ADB logcat -d > "$OUT/logcat.txt"
read -r own framework <<< "$(crash_counts "$OUT/crash.txt")"
if [ "$own" -gt 0 ]; then
    echo "::error::Release-APK ist abgestürzt:"
    grep -A 30 "Process: $PACKAGE" "$OUT/crash.txt" | head -60
    status=1
elif [ "$framework" -gt 0 ]; then
    echo "::warning::$framework crash(es) inside the Android framework, no frame of the app (see crash.txt). Not counted as a failure."
fi

# Welche Bildschirme erreicht wurden, damit die Abdeckung sichtbar bleibt
# (ActivityTaskManager loggt jeden Start mit "START u0 {... cmp=<paket>/<klasse>}").
activities() {
    grep -oE "START u0 .*cmp=$PACKAGE/[A-Za-z0-9_.]+" "$OUT/logcat.txt" |
        sed -E 's/.*cmp=[^/]+\///' | sort | uniq -c | sort -rn
}
echo "Erreichte Activities (Anzahl Starts):"
activities
{
    echo "### Release-Smoke-Test: erreichte Activities"
    activities | awk '{print "- `" $2 "` (" $1 "x)"}'
} >> "${GITHUB_STEP_SUMMARY:-/dev/null}"

[ $status -eq 0 ] && echo "Release-Smoke-Test bestanden."
exit $status
