---
name: apksim
description: Reference for running a Taskfolio debug APK or an instrumented test in apksim, a native emulator-free Android runtime launched through the android CLI. Use when the Android app has to be looked at, driven or captured (screens, store screenshots) without a device or an emulator.
---

# apksim

apksim runs an APK natively on macOS arm64 or Linux x86_64, as one process (API 37). No emulator, no system UI. It is
experimental: check its behavior before relying on a result.

Always prefix with `ANDROID_CLI_APKSIM=1` and give each run its own `--instance`: the default is the package name, shared
by every build. Use the `dev` flavor (`net.opatry.tasks.app.dev`).

## Run the app

```bash
./gradlew :tasks-app-android:assembleDevDebug
ANDROID_CLI_APKSIM=1 android apksim -- tasks-app-android/build/outputs/apk/dev/debug/tasks-app-android-dev-debug.apk --headless --instance <name> --timeout 60
```

It stays in the foreground: run it in the background. `--fresh` wipes the data first. Then, from another shell:

```bash
ANDROID_CLI_APKSIM=1 android apksim -- screenshot <name> /absolute/path/out.png
ANDROID_CLI_APKSIM=1 android apksim -- ctl <name> dump-views
ANDROID_CLI_APKSIM=1 android apksim -- input <name> tap X Y
ANDROID_CLI_APKSIM=1 android apksim -- input <name> key BACK
ANDROID_CLI_APKSIM=1 android apksim -- logcat <name>
ANDROID_CLI_APKSIM=1 android apksim -- ctl <name> quit
```

Coordinates are pixels of the screenshot. A tapped web link opens in the browser of the host: do not tap one.

## Run an instrumented test

See `tools/store/capture.sh`, which does it: `install --instance <name>` both APKs, then
`am --instance <name> instrument -w ...`. Seen working in December 2026: Compose UI tests, Room, `takeScreenshot()`.

- The exit code says nothing of the tests: look for `OK (` in the report.
- The files of the app are in `~/.apksim/run/<name>/data/data/<package>/files`.
- Espresso must be 3.7.0 or later (API 37). Older versions crash on `InputManager.getInstance`.
- Once the test had changed the language of the activity, `performClick()` had no effect;
  `performSemanticsAction(SemanticsActions.OnClick)` worked.
- The onboarding screen needs the decrypted Google client secret (`_ci/decrypt_secrets.sh`): without it, the end-to-end
  test fails there.

`AconfigStorageReadException`, `/dev/binder` and `android.xr` messages in the log are harmless.
