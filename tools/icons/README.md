# Icons tooling

Draws the app icon once, and writes it everywhere it is needed.

```sh
node tools/icons/generate.mjs             # everything
node tools/icons/generate.mjs android     # only some steps
node tools/store/generate.mjs graphic     # the feature graphic also shows the icon
```

`drawing.mjs` holds the shapes, and the colours of the app and of its debug builds.

| Step | Writes |
|---|---|
| `android` | Layers of the adaptive icon, for `main` and `debug`. The foreground is also the themed icon |
| `splash` | Splash screen: animated icon for Android 12 and later, still icon for the earlier ones, and background colour, for `main` and `debug` |
| `shared` | `app_icon.xml`, shown in the About screen |
| `store` | Icon of the Google Play listing |
| `desktop` | `icon.icns` (macOS), `icon.ico` (Windows), `icon.png` (Linux), and the icons of the window |
| `web` | Favicon and icons of the website, and favicon of the page that ends the Google sign-in |
| `idea` | Icon of the project in IntelliJ IDEA and Android Studio |
| `google` | `build/google-consent-screen.png`, not committed: upload it in the Google Cloud console, under Branding |
| `ios` | `AppIcon` and `AppIcon.dev`, with their dark and tinted versions. Skipped until `tasks-app-ios` is there |

Up to 32 px, the ring would blur: the icon becomes the check alone, on a plain tile.

Requirements: Node, Google Chrome (override with `CHROME=`), ImageMagick, and macOS for `icon.icns`.
