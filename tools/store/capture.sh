#!/usr/bin/env bash
# Captures the app screens shown in the store screenshots, in every language, into tools/store/build/raw.
#
#   tools/store/capture.sh                               # in apksim, no device needed
#   ANDROID_SERIAL=<serial> tools/store/capture.sh       # on a device or an emulator, unlocked
#
# An instrumented test shows the real app with made up tasks (StoreContent.kt). It uses the "dev" flavor, a separate
# app: an installed Taskfolio, its tasks and its account are never touched.

set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
root=$(cd "${here}/../.." && pwd)
raw="${here}/build/raw"
log="${here}/build/capture.log"
package="net.opatry.tasks.app.dev"
apks="${root}/tasks-app-android/build/outputs/apk"
app_apk="${apks}/dev/debug/tasks-app-android-dev-debug.apk"
test_apk="${apks}/androidTest/dev/debug/tasks-app-android-dev-debug-androidTest.apk"
instrument=(
  instrument -w
  -e storeCapture true
  -e class net.opatry.tasks.app.test.store.StoreScreenCaptureTest
  "${package}.test/net.opatry.tasks.app.test.TaskfolioTestRunner"
)

# The exit code of "am instrument" says nothing of the tests: only its report does.
function check_report {
  grep -q "^OK (" "${log}" || { cat "${log}" >&2; echo "capture failed, see ${log}" >&2; exit 1; }
}

function capture_in_apksim {
  export ANDROID_CLI_APKSIM=1
  local instance="taskfolio-store"
  for apk in "${app_apk}" "${test_apk}"; do
    android apksim -- install --instance "${instance}" "${apk}" > "${log}" 2>&1 || { cat "${log}" >&2; exit 1; }
  done
  android apksim -- am --instance "${instance}" "${instrument[@]}" > "${log}" 2>&1 || true
  check_report
  cp -R "${HOME}/.apksim/run/${instance}/data/data/${package}/files/store/." "${raw}/"
}

function capture_on_device {
  export ANDROID_SERIAL
  local was_installed
  was_installed=$(adb shell pm list packages "${package}" | tr -d '\r' | grep -cx "package:${package}" || true)
  adb install -r "${app_apk}" >/dev/null
  adb install -r -t "${test_apk}" >/dev/null
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell am "${instrument[@]}" > "${log}" 2>&1 || true
  if grep -q "^OK (" "${log}"; then
    adb exec-out run-as "${package}" tar -cf - -C files/store . | tar -xf - -C "${raw}"
    adb shell run-as "${package}" rm -r files/store
  fi
  adb uninstall "${package}.test" >/dev/null
  [ "${was_installed}" -gt 0 ] || adb uninstall "${package}" >/dev/null
  check_report
}

(cd "${root}" && ./gradlew :tasks-app-android:assembleDevDebug :tasks-app-android:assembleDevDebugAndroidTest --console=plain -q)
rm -rf "${raw}"
mkdir -p "${raw}"
if [ -n "${ANDROID_SERIAL:-}" ]; then
  capture_on_device
else
  capture_in_apksim
fi
find "${raw}" -name '*.png' | sort | sed "s|^${root}/||"
