#!/usr/bin/env node
// Adds Lucide icons to :lucide-icons, and sets the stroke width of all of them. See README.md.
//
//   node tools/lucide/icons.mjs add star party-popper    # from their name on https://lucide.dev/icons
//   node tools/lucide/icons.mjs stroke                   # apply the widths below to every icon
//   node tools/lucide/icons.mjs dots                     # list the icons with dots
import { readdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const STROKE_WIDTH = 1;
/** A dot is as large as its stroke: with the width of the lines, it is barely visible. */
const DOT_STROKE_WIDTH = 1.5;

const iconsDir = join(dirname(fileURLToPath(import.meta.url)), "../../lucide-icons/src/commonMain/kotlin");
const hostFile = join(iconsDir, "LucideIcons.kt");

const commands = { add, stroke, dots };
const [command, ...names] = process.argv.slice(2);
if (!commands[command]) throw new Error(`unknown command "${command ?? ""}", expected: ${Object.keys(commands).join(", ")}`);
await commands[command](names);

async function add(names) {
  if (names.length === 0) throw new Error("no icon to add, expected names such as: star");
  const { version } = await (await download("https://registry.npmjs.org/lucide-static/latest")).json();
  // All are downloaded first, not to stop halfway because of a wrong name.
  const icons = await Promise.all(names.map(async (name) => {
    if (!/^[a-z0-9-]+$/.test(name)) throw new Error(`"${name}" is not the name of an icon`);
    const svg = await (await download(`https://unpkg.com/lucide-static@${version}/icons/${name}.svg`)).text();
    return { property: name.replace(/(^|-)(\w)/g, (_, dash, letter) => letter.toUpperCase()), svg };
  }));
  for (const { property, svg } of icons) {
    writeFileSync(join(iconsDir, `${property}.kt`), kotlinFile(property, subpathsOfSvg(svg)));
    console.log(`LucideIcons.${property} (Lucide ${version})`);
  }
}

function stroke() {
  let count = 0;
  for (const { path, source, blocks } of iconFiles()) {
    let updated = source;
    for (const { text, isDot } of blocks) {
      updated = updated.replace(text, () => text.replace(/strokeLineWidth = [\d.]+f/, `strokeLineWidth = ${widthOf(isDot)}f`));
    }
    if (updated === source) continue;
    writeFileSync(path, updated);
    count++;
  }
  console.log(`${count} icon(s) updated: ${STROKE_WIDTH} for lines, ${DOT_STROKE_WIDTH} for dots`);
}

function dots() {
  for (const { name, blocks } of iconFiles()) {
    const count = blocks.filter(({ isDot }) => isDot).length;
    if (count > 0) console.log(`${name}: ${count}`);
  }
}

/** Every icon, with the text of each of its paths. Its drawing instructions are the last block of braces. */
function iconFiles() {
  return readdirSync(iconsDir).filter((file) => file.endsWith(".kt")).map((file) => join(iconsDir, file))
    .filter((path) => path !== hostFile)
    .map((path) => {
      const source = readFileSync(path, "utf8");
      const blocks = [...source.matchAll(/ path\(\n[^{]*\{\n([^}]*)\}/g)].map(([text, body]) => ({
        text,
        isDot: isDot(body.trim().split("\n").map(parseCall)),
      }));
      return { path, name: path.slice(iconsDir.length + 1, -3), source, blocks };
    });
}

function parseCall(line) {
  const [, method, args] = line.trim().match(/^(\w+)\((.*)\)$/) ?? [];
  if (!method) throw new Error(`not a drawing instruction: ${line}`);
  return {
    method,
    args: args.split(",").filter((arg) => arg.trim()).map((arg) => {
      const value = arg.split("=").pop().trim();
      return value === "true" || value === "false" ? value === "true" : Number.parseFloat(value);
    }),
  };
}

function widthOf(isDot) {
  return isDot ? DOT_STROKE_WIDTH : STROKE_WIDTH;
}

/**
 * Lucide draws a dot in two ways: a line too short to be seen (`M12 8h.01`), of which only the round caps show, or a
 * circle of radius 1 at most. A short line or a small arc isn't a dot, so its size isn't enough to tell.
 */
function isDot(calls) {
  const isCircle = calls.every(({ method }) => /^(moveTo|arcTo|arcToRelative|close)$/.test(method)) && sweeps(calls);
  if (isCircle) return calls.filter(({ method }) => method.startsWith("arcTo")).every(({ args: [rx, ry] }) => Math.max(rx, ry) <= 1);
  return walk(calls).every(([x, y], _, [[startX, startY]]) => Math.hypot(x - startX, y - startY) < 0.1);
}

/** The arcs come back to where they started. */
function sweeps(calls) {
  const points = walk(calls);
  const [startX, startY] = points[0];
  const [endX, endY] = points.at(-1);
  return points.length > 2 && Math.hypot(endX - startX, endY - startY) < 0.01;
}

/** The point reached by each instruction. */
function walk(calls) {
  let x = 0;
  let y = 0;
  const points = [];
  for (const { method, args } of calls) {
    if (method === "close") continue;
    const isRelative = method.endsWith("Relative");
    if (method.startsWith("horizontal")) x = isRelative ? x + args[0] : args[0];
    else if (method.startsWith("vertical")) y = isRelative ? y + args[0] : args[0];
    else {
      const [toX, toY] = args.slice(-2);
      x = isRelative ? x + toX : toX;
      y = isRelative ? y + toY : toY;
    }
    points.push([x, y]);
  }
  return points;
}

/** One entry for each separate stroke: a path of the SVG can hold several, and mix lines and dots. */
function subpathsOfSvg(svg) {
  const viewBox = attribute(svg.match(/<svg\b[^>]*>/)[0], "viewBox");
  if (viewBox !== "0 0 24 24") throw new Error(`unexpected viewBox "${viewBox}"`);
  const elements = [...svg.matchAll(/<(\w+)\b([^>]*?)\/?>/g)].filter(([, tag]) => tag !== "svg");
  return elements.flatMap(([element, tag]) => {
    const pathData = toPathData(tag, (name) => attribute(element, name));
    if (!pathData) throw new Error(`unsupported element: ${element}`);
    const isFilled = (attribute(element, "fill") ?? "none") !== "none";
    return parsePathData(pathData).map((calls) => ({ calls, isFilled }));
  });
}

function attribute(element, name) {
  return element.match(new RegExp(`\\s${name}="([^"]*)"`))?.[1];
}

function toPathData(tag, get) {
  const number = (name) => Number(get(name) ?? 0);
  switch (tag) {
    case "path":
      return get("d");
    case "line":
      return `M${number("x1")} ${number("y1")}L${number("x2")} ${number("y2")}`;
    case "polyline":
      return `M${get("points")}`;
    case "polygon":
      return `M${get("points")}z`;
    case "circle":
      return ellipse(number("cx"), number("cy"), number("r"), number("r"));
    case "ellipse":
      return ellipse(number("cx"), number("cy"), number("rx"), number("ry"));
    case "rect": {
      const [x, y, width, height] = ["x", "y", "width", "height"].map(number);
      const rx = Number(get("rx") ?? get("ry") ?? 0);
      const ry = Number(get("ry") ?? rx);
      if (rx === 0) return `M${x} ${y}h${width}v${height}h${-width}z`;
      const corner = (dx, dy) => `a${rx} ${ry} 0 0 1 ${dx} ${dy}`;
      return `M${x + rx} ${y}h${width - 2 * rx}${corner(rx, ry)}v${height - 2 * ry}${corner(-rx, ry)}`
        + `h${2 * rx - width}${corner(-rx, -ry)}v${2 * ry - height}${corner(rx, -ry)}z`;
    }
    default:
      return undefined;
  }
}

function ellipse(cx, cy, rx, ry) {
  return `M${cx + rx} ${cy}A${rx} ${ry} 0 0 1 ${cx - rx} ${cy}A${rx} ${ry} 0 0 1 ${cx + rx} ${cy}z`;
}

/** The calls of the Compose path builder, for each subpath. */
function parsePathData(pathData) {
  const methods = {
    M: ["moveTo", 2], L: ["lineTo", 2], H: ["horizontalLineTo", 1], V: ["verticalLineTo", 1], C: ["curveTo", 6],
    S: ["reflectiveCurveTo", 4], Q: ["quadTo", 4], T: ["reflectiveQuadTo", 2], A: ["arcTo", 7], Z: ["close", 0],
  };
  let index = 0;
  const read = (pattern) => {
    index += pathData.slice(index).match(/^[\s,]*/)[0].length;
    const [text] = pathData.slice(index).match(pattern) ?? [];
    if (text) index += text.length;
    return text;
  };
  const readArgument = (letter, position) => {
    // Flags of arcs can be stuck to what follows: "a2 2 0 012 2"
    const isFlag = letter === "A" && (position === 3 || position === 4);
    const text = read(isFlag ? /^[01]/ : /^[-+]?(\d+\.?\d*|\.\d+)(e[-+]?\d+)?/i);
    if (!text) throw new Error(`can't read "${pathData}" at ${index}`);
    return isFlag ? text === "1" : Number(text);
  };

  const subpaths = [];
  let start = [0, 0];
  let letter;
  while (read(/^$/) === undefined) {
    const next = read(/^[a-z]/i);
    if (next) letter = next;
    // Coordinates that follow the ones of a move are lines.
    else if (/m/i.test(letter)) letter = letter === "m" ? "l" : "L";
    const [method, arity] = methods[letter?.toUpperCase()] ?? [];
    if (!method || (!next && arity === 0)) throw new Error(`can't read "${pathData}" at ${index}`);
    const isRelative = letter !== letter.toUpperCase();
    const args = Array.from({ length: arity }, (_, position) => readArgument(letter.toUpperCase(), position));

    if (method === "moveTo") {
      // Always absolute: each subpath gets a path of its own, with nothing before to be relative to.
      const calls = subpaths.at(-1);
      const [x, y] = !isRelative || !calls ? [0, 0] : isClosed(calls) ? start : walk(calls).at(-1);
      start = [round(x + args[0]), round(y + args[1])];
      subpaths.push([{ method, args: start }]);
      continue;
    }
    if (subpaths.length === 0) throw new Error(`"${pathData}" doesn't start with a move`);
    if (isClosed(subpaths.at(-1))) subpaths.push([{ method: "moveTo", args: start }]);
    subpaths.at(-1).push({ method: isRelative && method !== "close" ? `${method}Relative` : method, args });
  }
  return subpaths;
}

function isClosed(calls) {
  return calls.at(-1).method === "close";
}

function round(value) {
  return Number(value.toFixed(4));
}

function kotlinFile(property, subpaths) {
  const host = readFileSync(hostFile, "utf8");
  const license = host.slice(0, host.indexOf("*/") + 2);
  return `${license}

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

public val LucideIcons.${property}: ImageVector
    get() {
        if (_${property} != null) {
            return _${property}!!
        }
        _${property} = ImageVector.Builder(
            name = "${property}",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
${subpaths.map(kotlinPath).join("\n")}
        }.build()
        return _${property}!!
    }

private var _${property}: ImageVector? = null
`;
}

function kotlinPath({ calls, isFilled }) {
  return `            path(
                fill = ${isFilled ? "SolidColor(Color(0xFF000000))" : "null"},
                fillAlpha = 1.0f,
                stroke = SolidColor(Color(0xFF000000)),
                strokeAlpha = 1.0f,
                strokeLineWidth = ${widthOf(isDot(calls))}f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                strokeLineMiter = 1.0f,
                pathFillType = PathFillType.NonZero
            ) {
${calls.map((call) => `                ${kotlinCall(call)}`).join("\n")}
            }`;
}

function kotlinCall({ method, args }) {
  const flags = { 3: "isMoreThanHalf", 4: "isPositiveArc" };
  return `${method}(${args.map((arg, position) => (typeof arg === "boolean" ? `${flags[position]} = ${arg}` : `${round(arg)}f`)).join(", ")})`;
}

async function download(url) {
  const response = await fetch(url);
  if (!response.ok) throw new Error(`${url}: ${response.status}`);
  return response;
}
