# Store assets tooling

Draws the Google Play screenshots and feature graphic, in English and French, from the real app and HTML templates.

```sh
tools/store/capture.sh            # save the app screens in both languages
node tools/store/generate.mjs     # draw every picture into fastlane/metadata/android
```

The capture is only needed when the app screens change. Review `tools/store/build/overview.html` before publishing: it
shows both listings as they would be uploaded. Then `_ci/playstore.sh` publishes the store assets.

| To change | Edit |
|---|---|
| Captions and order of the screenshots | `captions.json` (`\n` breaks the line) |
| Phones, colours, layout of the screenshots | `templates/screenshots.html` |
| Feature graphic | `templates/feature-graphic.html` |
| App icon | `tools/icons` (see its `README.md`) |
| Background pattern | `folds.mjs`, and its size and seed in `generate.mjs` |
| Tasks shown in the app | `StoreContent.kt` in `tasks-app-android/src/androidTest` |
| Screens captured | `StoreScreenCaptureTest.kt`, same place |
| Account shown in the app | `StoreAccount.kt`, same place, its avatar in `androidTest/assets/store` |

`generate.mjs` accepts steps to run only part of the work: `graphic`, `screenshots`, `overview`.

## The idea

The screenshots are cut from one wide scene. Large facets of folded paper run across the cuts, over a green that
brightens and then turns to night. The first and last phones lean and mirror each other: a lower corner of each reaches
into its neighbour. The feature graphic uses the same folds, lit from above. They are drawn by code from a fixed seed:
another `seed` in `generate.mjs` gives another arrangement.

## Good to know

- `capture.sh` runs in apksim, without any device. With `ANDROID_SERIAL=<serial>` it uses a device or an emulator, which
  must be unlocked. An installed Taskfolio is never touched: the capture uses a debug build, a separate app.
- The tasks are made up and written straight to the local database. The account is signed in without Google, and
  Google Tasks is out of reach: no sync, no request leaves the device.
- The status bar is left out of the captures, and drawn by the template.
- The app writes dates other than yesterday, today and tomorrow in English, even in French: keep them out of the content.
- Play refuses screenshots longer than 2:1 and pictures with transparency: 1080 x 1920 and 1024 x 500, without alpha.
- To add a screenshot: a `capture` line in `StoreScreenCaptureTest.kt`, and its caption in each language. The last phone is
  made to hang, so keep an even number of screenshots, or adapt the end of the template.
- The main README and the website (through the `website/screenshots` link) show the English screenshots: update
  both when a file name changes.
- `build/` is not committed.

Requirements: Node, Google Chrome (override with `CHROME=`), ImageMagick, and the `android` CLI (apksim) or `adb`.
The font is Poppins, under the SIL Open Font License (`fonts/Poppins-OFL.txt`).
