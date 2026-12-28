#!/usr/bin/env bash
# Test only a fresh disposable synthetic-data package.
set -uo pipefail
mkdir -p evidence
APP=app.somyo.profilesAcceptance.dev
PKG="$APP.test"
CLASS=eu.kanade.tachiyomi.profile.ProfileAcceptanceTest
MAIN=eu.kanade.tachiyomi.ui.main.MainActivity
STATUS=evidence/results.tsv
printf 'scenario\tresult\n' > "$STATUS"
adb install -r -g apk/app.apk || exit 1
adb install -r -g apk/test.apk || exit 1
RUNNER="$(adb shell pm list instrumentation | tr -d '\r' | awk -v pkg="$APP" '$0 ~ "target="pkg"\\)" {sub(/^instrumentation:/,"",$1); print $1}' | head -n1)"
test -n "$RUNNER" && [[ "$RUNNER" == "$PKG/"* ]] || { echo "No expected instrumentation runner: $RUNNER"; exit 1; }
adb logcat -c
failures=0
record() { printf '%s\t%s\n' "$1" "$2" | tee -a "$STATUS"; }
capture() {
    adb exec-out screencap -p > "evidence/$1.png" || true
    adb shell uiautomator dump /sdcard/somyo-qa-window.xml >/dev/null 2>&1 || true
    adb pull /sdcard/somyo-qa-window.xml "evidence/$1.xml" >/dev/null 2>&1 || true
}
reset() {
    adb shell am force-stop "$APP" || true
    adb shell am force-stop "$PKG" || true
    adb shell pm clear "$APP" | grep Success || exit 1
}
run_case() {
    local name="$1" method="$2"
    shift 2
    adb shell am force-stop "$APP" || true
    adb shell am force-stop "$PKG" || true
    if timeout 150 adb shell am instrument -w -r -e class "$CLASS#$method" "$@" "$RUNNER" | tee "evidence/$name.txt" &&
        grep -Eq 'OK \(1 test\)' "evidence/$name.txt" &&
        grep -Eq 'INSTRUMENTATION_STATUS_CODE: 0' "evidence/$name.txt" &&
        ! grep -Eqi 'FAILURES!!!|INSTRUMENTATION_FAILED|assumption failure|Process crashed|INSTRUMENTATION_STATUS_CODE: -[1-4]' "evidence/$name.txt"; then
        record "$name" PASS
        return 0
    fi
    record "$name" FAIL
    failures=$((failures + 1))
    capture "$name-failure"
    return 1
}

# Real Activity launch on each real emulator; inspect output and persisted screenshot.
if adb shell am start -W -n "$APP/$MAIN" | tee evidence/launch.txt && grep -q 'Status: ok' evidence/launch.txt; then
    record cold-launch PASS
else
    record cold-launch FAIL
    failures=$((failures + 1))
fi
sleep 4
capture cold-launch

reset
run_case registry-startup-recovery profileStartupRecoveryAndPin || true
run_case registry-management profileRegistryPublishesManagementChanges || true
reset
run_case singleton-transfer-and-duplicate crossProfileMovePreservesProgressAndDownloads -e profileTransfer true || true
adb shell am start -W -n "$APP/$MAIN" > evidence/after-transfer-launch.txt || true
sleep 3
capture after-transfer-launch

reset
run_case multi-title-transfer-and-reader qaMultiTitleTransferAndReader -e profileTransfer true || true
adb exec-out run-as "$APP" cat files/qa-reader.png > evidence/reader.png 2>/dev/null || true
if [ ! -s evidence/reader.png ]; then rm -f evidence/reader.png; fi
adb exec-out run-as "$APP" cat files/qa-reader-page-turn.png > evidence/reader-page-turn.png 2>/dev/null || true
if [ ! -s evidence/reader-page-turn.png ]; then rm -f evidence/reader-page-turn.png; fi
reset

# Distinct Android processes verify persisted namespace/reader prefs, auth cookies, queue metadata, private extensions and DB.
# Stop dependent phases after a failure, but retain each completed phase and its raw test output.
prefix_ok=1
for phase in seedOriginal seedOther verifyOriginal verifyOther verifyOriginal verifySwitchDuringDownload; do
    if [ "$prefix_ok" = 0 ]; then record "isolation-$phase" NOT_RUN; continue; fi
    name="isolation-$phase"
    if [ -e "evidence/$name.txt" ]; then name="$name-repeat"; fi
    run_case "$name" isolatedProfileData -e profilePhase "$phase" || prefix_ok=0
done
adb shell am start -W -n "$APP/$MAIN" > evidence/restart-launch.txt || true
sleep 3
capture restart-launch
cat "$STATUS"
[ "$failures" = 0 ]
