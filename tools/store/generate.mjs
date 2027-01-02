#!/usr/bin/env node
// Draws the pictures of the Google Play listing, in every language of captions.json.
//
//   node tools/store/generate.mjs                # everything
//   node tools/store/generate.mjs graphic        # only some steps: graphic, screenshots, overview
//
// The screenshots need the screens saved by capture.sh. Requires Google Chrome (override with CHROME=) and ImageMagick.
import { execFile, execFileSync } from "node:child_process";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { promisify } from "node:util";
import { palettes, svgPaths, symbol } from "../icons/drawing.mjs";
import { folds } from "./folds.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, "../..");
const build = join(here, "build");
const listing = join(root, "fastlane/metadata/android");
const chrome = process.env.CHROME ?? "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome";
const captions = JSON.parse(readFileSync(join(here, "captions.json"), "utf8"));
// Play falls back to the default language for graphics, and the feature graphic holds no translatable text.
const defaultImages = join(listing, "en-US/images");
const run = promisify(execFile);
const WIDTH = 1080;
const HEIGHT = 1920; // Play refuses screenshots longer than 2:1

const steps = { graphic, screenshots, overview };
const wanted = process.argv.slice(2);
for (const step of wanted) if (!steps[step]) throw new Error(`unknown step "${step}", expected: ${Object.keys(steps).join(", ")}`);

mkdirSync(build, { recursive: true });
for (const [name, start] of Object.entries(steps)) if (wanted.length === 0 || wanted.includes(name)) await start();

async function graphic() {
  const pattern = folds({ width: 1024, height: 500, size: 300, seed: 11 });
  await render("feature-graphic", { FOLDS: pattern, ICON: svgPaths(symbol(palettes.main)) }, 1024, 500, join(defaultImages, "featureGraphic.png"));
}

/** One wide scene per language: each screenshot is the next 1080 px of it. */
async function screenshots() {
  for (const [locale, texts] of Object.entries(captions)) {
    const screens = Object.keys(texts);
    const raw = join(build, "raw", locale);
    const missing = screens.filter((screen) => !existsSync(join(raw, `${screen}.png`)));
    if (missing.length > 0) throw new Error(`no ${locale} capture of ${missing.join(", ")}: run tools/store/capture.sh`);

    const width = WIDTH * screens.length;
    const pattern = folds({ width, height: HEIGHT, size: 860, seed: 15 });
    const phones = screens.map((screen, index) => {
      const image = join(raw, `${screen}.png`);
      const [red, green, blue] = topColor(image);
      const ink = red + green + blue > 300 ? "#171D1B" : "#DEE4E0";
      return `<section class="${screen} ${index % 2 ? "hanging" : "standing"}" style="left:${index * WIDTH}px">
<h1><span>${escape(texts[screen]).replaceAll("\n", "<br>")}</span></h1>
<div class="phone"><div class="screen" style="background:rgb(${red},${green},${blue});color:${ink}"><div class="clock">9:41</div><img src="file://${image}" alt=""></div></div>
</section>`;
    });

    const target = join(listing, locale, "images/phoneScreenshots");
    mkdirSync(target, { recursive: true });
    for (const old of readdirSync(target)) if (old.endsWith(".png")) rmSync(join(target, old));
    await Promise.all(screens.map((screen, index) => {
      const values = { LANG: locale.slice(0, 2), SHIFT: index * WIDTH, WIDTH: width, FOLDS: pattern, PHONES: phones.join("\n") };
      return render("screenshots", values, WIDTH, HEIGHT, join(target, `${index + 1}_${screen}.png`));
    }));
  }
}

/** The app draws behind the status bar: the bar drawn above a capture takes the colour of its first pixel. */
function topColor(image) {
  const pixel = execFileSync("magick", [image, "-crop", "1x1+4+0", "-depth", "8", "rgb:-"]);
  return [...pixel.subarray(0, 3)];
}

/** Fills a template, then photographs it at an exact size, without alpha (refused by Play) nor timestamps. */
async function render(template, values, width, height, target) {
  const html = readFileSync(join(here, `templates/${template}.html`), "utf8")
    .replace(/__([A-Z]+)__/g, (whole, key) => ({ FONTS: `file://${here}/fonts`, ...values })[key] ?? whole);
  // Renders run side by side: each one has its own folder and its own Chrome profile.
  const work = mkdtempSync(join(tmpdir(), "taskfolio-store-"));
  try {
    const page = join(work, "page.html");
    const png = join(work, "shot.png");
    writeFileSync(page, html);
    await run(
      chrome,
      [
        "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1", "--allow-file-access-from-files",
        `--user-data-dir=${join(work, "profile")}`, "--virtual-time-budget=3000", `--window-size=${width},${height}`,
        `--screenshot=${png}`, `file://${page}`,
      ],
      { timeout: 60_000 },
    );
    if (!existsSync(png)) throw new Error(`Chrome rendered nothing for ${target}`);
    await run("magick", [png, "-alpha", "off", "-strip", "-define", "png:exclude-chunks=date,time", `PNG24:${target}`]);
    const { stdout: size } = await run("magick", ["identify", "-format", "%wx%h", target]);
    if (size !== `${width}x${height}`) throw new Error(`${target} is ${size}, expected ${width}x${height}`);
    console.log(target.slice(root.length + 1));
  } finally {
    rmSync(work, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 });
  }
}

/** One page with the listing of every language as it would be uploaded, to review before publishing. */
function overview() {
  const section = (locale) => {
    const read = (name) => escape(readFileSync(join(listing, locale, `${name}.txt`), "utf8").trim());
    const shotsDir = join(listing, locale, "images/phoneScreenshots");
    const shots = existsSync(shotsDir) ? readdirSync(shotsDir).filter((name) => name.endsWith(".png")).sort() : [];
    return `<section lang="${locale.slice(0, 2)}"><h2>${locale}</h2>
<div class="head"><img src="file://${defaultImages}/icon.png" alt=""><div><h1>${read("title")}</h1><p>${read("short_description")}</p></div></div>
<div class="shots"><img src="file://${defaultImages}/featureGraphic.png" alt="">${shots.map((name) => `<img src="file://${shotsDir}/${name}" alt="">`).join("")}</div>
<p class="full">${read("full_description")}</p></section>`;
  };
  const page = join(build, "overview.html");
  writeFileSync(page, `<!doctype html><html lang="en"><meta charset="utf-8"><title>Taskfolio store listing</title>
<style>body{margin:0;padding:32px;font:15px/1.5 system-ui,sans-serif;color:#171D1B;background:#fff}
section{margin-bottom:64px}.head{display:flex;gap:16px;align-items:center;margin:20px 0}.head img{width:80px;border-radius:18px}
h1{margin:0;font-size:24px}.head p{margin:4px 0 0}.shots{display:flex;gap:12px;overflow-x:auto}.shots img{height:420px;border-radius:12px}
.full{white-space:pre-line;max-width:70ch}</style>
${Object.keys(captions).map(section).join("\n")}</html>\n`);
  console.log(page.slice(root.length + 1));
}

function escape(text) {
  return text.replace(/&/g, "&amp;").replace(/</g, "&lt;");
}
