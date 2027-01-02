#!/usr/bin/env node
// Writes every icon of the project from drawing.mjs.
//
//   node tools/icons/generate.mjs             # everything
//   node tools/icons/generate.mjs android     # only some steps: android, splash, shared, store, desktop, web, idea, google, ios
//
// Requires Google Chrome (override with CHROME=), ImageMagick, and macOS for the icon of the macOS app.
import { execFileSync } from "node:child_process";
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { checkLine, checkPath, crossing, iconCircle, palettes, paper, pen, pieces, ringLine, ringPath, smallCheckPath, svgPaths, symbol } from "./drawing.mjs";

const root = join(dirname(fileURLToPath(import.meta.url)), "../..");
const chrome = process.env.CHROME ?? "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome";
const { main } = palettes;

const steps = { android, splash, shared, store, desktop, web, idea, google, ios };
const wanted = process.argv.slice(2);
for (const step of wanted) if (!steps[step]) throw new Error(`unknown step "${step}", expected: ${Object.keys(steps).join(", ")}`);

const work = mkdtempSync(join(tmpdir(), "taskfolio-icons-"));
try {
  for (const [name, start] of Object.entries(steps)) if (wanted.length === 0 || wanted.includes(name)) start();
} finally {
  rmSync(work, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 });
}

/** The adaptive icon of the released app and of debug builds. Its foreground is also the themed icon: Android only keeps its shape. */
function android() {
  for (const [sourceSet, colors] of [["main", palettes.main], ["debug", palettes.dev]]) {
    const res = `tasks-app-android/src/${sourceSet}/res`;
    write(`${res}/drawable/ic_launcher_background.xml`, vectorDrawable(paper(colors)));
    write(`${res}/drawable/ic_launcher_foreground.xml`, vectorDrawable(symbol(colors)));
  }
}

/** The icon of the splash screen. Only Android 12 and later can animate it, earlier ones show the finished icon. */
function splash() {
  for (const [sourceSet, colors] of [["main", palettes.main], ["debug", palettes.dev]]) {
    const res = `tasks-app-android/src/${sourceSet}/res`;
    write(`${res}/drawable/ic_splash.xml`, splashIcon(colors));
    write(`${res}/drawable-v31/ic_splash.xml`, animatedSplashIcon(colors));
    write(`${res}/values/colors_splash.xml`, `<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/icons/generate.mjs -->
<resources>
  <color name="splash_background">#FF${colors.paper.slice(1)}</color>
</resources>
`);
  }
}

/** The icon shown in the app itself, cropped like a launcher does. */
function shared() {
  write("tasks-app-shared/src/commonMain/composeResources/drawable/app_icon.xml", vectorDrawable([...paper(main), ...symbol(main)], 18));
}

/** Google Play rounds the corners by itself. */
function store() {
  const [icon] = draw([square(main, 512)]);
  save(icon, "fastlane/metadata/android/en-US/images/icon.png", { opaque: true });
}

function desktop() {
  const app = "tasks-app-desktop";
  const sizes = [16, 20, 24, 32, 40, 48, 64, 128, 256];
  const windows = draw(sizes.map((size) => tile(main, size)));
  ico(windows, `${app}/icon.ico`);

  const [linux] = draw([tile(main, 512)]);
  save(linux, `${app}/icon.png`);

  // The icon of the window, in the title bar and the task bar of Windows and Linux.
  for (const size of [16, 32, 48, 256]) save(windows[sizes.indexOf(size)], `${app}/src/main/resources/icon/${size}.png`);

  if (process.platform !== "darwin") return console.warn("icon.icns skipped: iconutil only exists on macOS");
  const iconset = join(work, "icon.iconset");
  mkdirSync(iconset);
  const files = [16, 32, 128, 256, 512].flatMap((size) => [[`icon_${size}x${size}`, size], [`icon_${size}x${size}@2x`, size * 2]]);
  draw(files.map(([, size]) => macTile(main, size))).forEach((png, index) => copyFileSync(png, join(iconset, `${files[index][0]}.png`)));
  execFileSync("iconutil", ["--convert", "icns", "--output", join(root, app, "icon.icns"), iconset]);
  console.log(`${app}/icon.icns`);
}

/** The website, and the page shown by the browser at the end of the Google sign-in. */
function web() {
  const favicons = draw([16, 32, 48].map((size) => tile(main, size)));
  ico(favicons, "website/favicon.ico");
  ico(favicons, "google/oauth-http/src/commonMain/resources/static/favicon.ico");
  // Maskable icons may be cut to a circle of 80%: this one keeps more paper around the drawing.
  const [icon, maskable] = draw([tile(main, 512), square(main, 512, 84)]);
  save(icon, "website/icon.png");
  save(maskable, "website/icon-maskable.png", { opaque: true });
  // Next to the title of the landing page, straight on its dark background: no tile.
  write("website/_includes/app-icon.svg", `<svg xmlns="http://www.w3.org/2000/svg" viewBox="30 30 48 48" aria-hidden="true">${svgPaths(symbol(main))}</svg>\n`);
}

/** The project in the lists of IntelliJ IDEA and Android Studio, always shown small. */
function idea() {
  write(".idea/icon.svg", `<svg xmlns="http://www.w3.org/2000/svg" width="40" height="40" viewBox="0 0 16 16">
  <rect width="16" height="16" rx="3.5" fill="${main.tile}"/>
  <path fill="${main.mark}" d="${smallCheckPath}"/>
</svg>
`);
}

/** The logo of the Google consent screen: not in the repository, to upload by hand in the Google Cloud console. */
function google() {
  const [logo] = draw([square(main, 120)]);
  save(logo, "tools/icons/build/google-consent-screen.png", { opaque: true });
}

/** One 1024 px picture per appearance: Xcode makes the other sizes, and iOS rounds the corners. */
function ios() {
  const assets = "tasks-app-ios/Taskfolio/Assets.xcassets";
  if (!existsSync(join(root, assets))) return console.warn(`ios skipped: no ${assets} on this branch`);
  for (const [name, colors] of Object.entries(palettes)) {
    const folder = `${assets}/${name === "main" ? "AppIcon" : `AppIcon.${name}`}.appiconset`;
    mkdirSync(join(root, folder), { recursive: true });
    for (const old of readdirSync(join(root, folder))) if (old.endsWith(".png")) rmSync(join(root, folder, old));

    // iOS puts its own dark background behind the last two, and colours the tinted one from its shades of grey.
    const bright = { ring: main.ring, check: main.check };
    const grey = { ring: "#B8B8B8", check: "#FFFFFF" };
    const [light, dark, tinted] = draw([square(colors, 1024), cropped(symbol(bright), 1024), cropped(symbol(grey), 1024)]);
    save(light, `${folder}/light.png`, { opaque: true });
    save(dark, `${folder}/dark.png`);
    save(tinted, `${folder}/tinted.png`);
    const image = (name) => ({
      ...(name === "light" ? {} : { appearances: [{ appearance: "luminosity", value: name }] }),
      filename: `${name}.png`, idiom: "universal", platform: "ios", size: "1024x1024",
    });
    const contents = { images: ["light", "dark", "tinted"].map(image), info: { author: "xcode", version: 1 } };
    write(`${folder}/Contents.json`, `${JSON.stringify(contents, null, 2)}\n`);
  }
}

/** The middle of the icon, `visible` wide out of 108. */
function cropped(shapes, size, visible = 72) {
  const start = (108 - visible) / 2;
  return { size, body: `<svg viewBox="${start} ${start} ${visible} ${visible}">${svgPaths(shapes)}</svg>` };
}

/** Full square, for the places that cut the corners by themselves. */
function square(colors, size, visible) {
  return cropped([...paper(colors), ...symbol(colors)], size, visible);
}

/** Rounded corners on a transparent background. Up to 32 px, a simpler drawing. */
function tile(colors, size) {
  if (size > 32) return { ...square(colors, size), radius: size * 0.22 };
  return { size, radius: size * 0.22, body: `<svg viewBox="0 0 16 16"><path fill="${colors.tile}" d="M0 0h16v16H0z"/><path fill="${colors.mark}" d="${smallCheckPath}"/></svg>` };
}

/** macOS icons leave a margin around the tile, for its shadow. */
function macTile(colors, size) {
  if (size <= 32) return { ...tile(colors, size), margin: size / 16 };
  return { ...tile(colors, size), margin: size * 100 / 1024, shadow: `0 ${size * 0.01}px ${size * 0.02}px #0000004d` };
}

/** Draws several pictures at their exact size, in one go, and gives the paths of the PNG files. */
function draw(pictures) {
  const folder = mkdtempSync(join(work, "draw-"));
  const width = Math.max(...pictures.map(({ size }) => size));
  let top = 0;
  const places = pictures.map(({ size }) => {
    const place = top;
    top += size;
    return place;
  });
  const boxes = pictures.map(({ size, body, radius = 0, margin = 0, shadow = "none" }, index) => {
    const side = size - 2 * margin;
    return `<div style="left:${margin}px;top:${places[index] + margin}px;width:${side}px;height:${side}px;border-radius:${radius * side / size}px;box-shadow:${shadow}">${body}</div>`;
  });
  const page = join(folder, "page.html");
  const sheet = join(folder, "sheet.png");
  writeFileSync(page, `<!doctype html><meta charset="utf-8"><style>html,body{margin:0;background:none}div{position:absolute;overflow:hidden}svg{display:block;width:100%;height:100%}</style>${boxes.join("")}`);
  // Chrome refuses windows narrower than 500 px: the sheet is wider than needed, then cut.
  execFileSync(chrome, [
    "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1", "--default-background-color=00000000",
    `--user-data-dir=${join(work, "profile")}`, `--window-size=${Math.max(width, 500)},${Math.max(top, 500)}`, `--screenshot=${sheet}`, `file://${page}`,
  ], { stdio: "ignore", timeout: 60_000 });
  return pictures.map(({ size }, index) => {
    const png = join(folder, `${index}.png`);
    execFileSync("magick", [sheet, "-crop", `${size}x${size}+0+${places[index]}`, "+repage", "-strip", "-define", "png:exclude-chunks=date,time", `PNG32:${png}`]);
    return png;
  });
}

function save(png, target, { opaque = false } = {}) {
  mkdirSync(dirname(join(root, target)), { recursive: true });
  if (opaque) execFileSync("magick", [png, "-alpha", "off", "-strip", "-define", "png:exclude-chunks=date,time", `PNG24:${join(root, target)}`]);
  else copyFileSync(png, join(root, target));
  console.log(target);
}

function ico(pngs, target) {
  execFileSync("magick", [...pngs, join(root, target)]);
  console.log(target);
}

function write(target, text) {
  mkdirSync(dirname(join(root, target)), { recursive: true });
  writeFileSync(join(root, target), text);
  console.log(target);
}

/** An Android vector drawable, also read by Compose. margin: what to cut on each side. */
function vectorDrawable(shapes, margin = 0) {
  const size = 108 - 2 * margin;
  const alpha = (opacity) => Math.round(opacity * 255).toString(16).padStart(2, "0").toUpperCase();
  const paths = shapes.map(({ path, color, opacity }) => `<path
    android:fillColor="#${alpha(opacity)}${color.slice(1)}"
    android:pathData="${path}" />`).join("\n");
  const content = margin === 0 ? paths : `<group
    android:translateX="-${margin}"
    android:translateY="-${margin}">
${paths.replace(/^/gm, "  ")}
</group>`;
  return `<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/icons/generate.mjs -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="${size}dp"
    android:height="${size}dp"
    android:viewportWidth="${size}"
    android:viewportHeight="${size}">
${content.replace(/^/gm, "  ")}
</vector>
`;
}

/** Android shows the icon of the splash screen at this size. */
function splashVector(content) {
  return `<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="288dp"
    android:height="288dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
${content.replace(/^/gm, "  ")}
</vector>`;
}

function splashPieces(colors) {
  return pieces(colors).map(({ path, color, direction }, index) => ({
    name: `piece${index}`,
    path: `<path
    android:fillColor="#FF${color.slice(1)}"
    android:pathData="${path}" />`,
    // it starts out of the circle, and turns a little on its way in
    start: { translateX: +(direction[0] * 54).toFixed(2), translateY: +(direction[1] * 54).toFixed(2), rotation: index % 2 ? 17 : -17 },
    delay: index * 32,
  }));
}

function splashIcon(colors) {
  const [ring, check] = symbol(colors).map(({ path, color }) => `<path
    android:fillColor="#FF${color.slice(1)}"
    android:pathData="${path}" />`);
  return `<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/icons/generate.mjs -->
${splashVector(`<group>
  <clip-path android:pathData="${iconCircle}" />
${splashPieces(colors).map(({ path }) => path).join("\n").replace(/^/gm, "  ")}
</group>
${ring}
${check}`)}
`;
}

/** The pieces of paper come together, the ring is drawn, then the check. Ends at 900 ms: `splash_duration` in the theme. */
function animatedSplashIcon(colors) {
  const all = splashPieces(colors);
  const line = (name, clip, path, color) => `<group>
  <clip-path android:pathData="${clip}" />
  <path
      android:name="${name}"
      android:pathData="${path}"
      android:strokeColor="#FF${color.slice(1)}"
      android:strokeWidth="${pen.thickness}"
      android:trimPathEnd="0" />
</group>`;
  const drawing = splashVector(`<group>
  <clip-path android:pathData="${iconCircle}" />
${all.map(({ name, path, start }) => `<group
    android:name="${name}"
    android:pivotX="${crossing[0]}"
    android:pivotY="${crossing[1]}"
    android:rotation="${start.rotation}"
    android:translateX="${start.translateX}"
    android:translateY="${start.translateY}">
${path.replace(/^/gm, "  ")}
</group>`).join("\n").replace(/^/gm, "  ")}
</group>
<group
    android:name="symbol"
    android:pivotX="54"
    android:pivotY="54">
${[line("ring", ringPath, ringLine, colors.ring), line("check", checkPath, checkLine, colors.check)].join("\n").replace(/^/gm, "  ")}
</group>`);

  const animator = ({ property, from, to, delay, duration, interpolator }) => `<objectAnimator
    android:duration="${duration}"
    android:interpolator="@android:interpolator/${interpolator}"
    android:propertyName="${property}"
    android:startOffset="${delay}"
    android:valueFrom="${from}"
    android:valueTo="${to}"
    android:valueType="floatType" />`;
  const target = (name, animators) => `<target android:name="${name}">
  <aapt:attr name="android:animation">
    <set>
${animators.map(animator).join("\n").replace(/^/gm, "      ")}
    </set>
  </aapt:attr>
</target>`;
  const draw = (delay, duration) => [{ property: "trimPathEnd", from: 0, to: 1, delay, duration, interpolator: "fast_out_slow_in" }];
  const targets = [
    ...all.map(({ name, start, delay }) => target(name, Object.entries(start)
      .map(([property, from]) => ({ property, from, to: 0, delay, duration: 272, interpolator: "decelerate_cubic" })))),
    target("ring", draw(340, 300)),
    target("check", draw(580, 200)),
    target("symbol", ["scaleX", "scaleY"].flatMap((property) => [
      { property, from: 1, to: 1.07, delay: 770, duration: 65, interpolator: "decelerate_quad" },
      { property, from: 1.07, to: 1, delay: 835, duration: 65, interpolator: "accelerate_quad" },
    ])),
  ];
  return `<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/icons/generate.mjs -->
<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt">
  <aapt:attr name="android:drawable">
${drawing.replace(' xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width', " android:width").replace(/^/gm, "    ")}
  </aapt:attr>
${targets.join("\n").replace(/^/gm, "  ")}
</animated-vector>
`;
}
