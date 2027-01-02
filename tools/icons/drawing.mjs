// The app icon: a check going through a ring, on folded paper. Every icon file is made from these shapes.
//
// The large icon is drawn like an Android adaptive icon: 108 x 108, of which launchers show the middle 72 at most.

const CENTER = 54;
const DIAGONAL = Math.SQRT1_2;
const round = (value) => +value.toFixed(2);
const outline = (points) => `M${points.map((point) => point.map(round).join(",")).join("L")}Z`;

/** Colours of the released app, and of debug builds, a separate app on the device. `tile` and `mark`: small icons. */
export const palettes = {
  main: { ring: "#81FFDE", check: "#E2FFF7", paper: "#045249", light: "#81FFDE", shade: "#000000", tile: "#023232", mark: "#81FFDE" },
  dev: { ring: "#04594C", check: "#012B2B", paper: "#81FFDE", light: "#FFFFFF", shade: "#023232", tile: "#81FFDE", mark: "#012B2B" },
};

/** A check with square ends. (x, y): middle of its corner. short, long: its arms. thickness: of both. */
function check({ x, y, short, long, thickness }) {
  const half = thickness / 2 * DIAGONAL;
  const [left, right] = [short * DIAGONAL, long * DIAGONAL];
  return outline([
    [x, y + 2 * half], [x - left - half, y - left + half], [x - left + half, y - left - half],
    [x, y - 2 * half], [x + right - half, y - right - half], [x + right + half, y - right + half],
  ]);
}

/** A ring in the middle of the icon, open where the long arm of the check goes through, `gap` away from it. */
function ring({ radius, thickness, gap }, mark) {
  const along = (mark.x - CENTER + mark.y - CENTER) * DIAGONAL; // distance between the long arm and the centre
  const end = (r, side) => {
    const across = along + side * (mark.thickness / 2 + gap);
    const forward = Math.sqrt(r * r - across * across);
    return [CENTER + (across + forward) * DIAGONAL, CENTER + (across - forward) * DIAGONAL].map(round).join(",");
  };
  const [outer, inner] = [round(radius + thickness / 2), round(radius - thickness / 2)];
  return `M${end(outer, 1)}A${outer},${outer} 0,1,1 ${end(outer, -1)}L${end(inner, -1)}A${inner},${inner} 0,1,0 ${end(inner, 1)}Z`;
}

const mark = { x: 51.49, y: 60.84, short: 12.08, long: 33.29, thickness: 6.16 };
export const checkPath = check(mark);
export const ringPath = ring({ radius: 19.95, thickness: 6.16, gap: 3.08 }, mark);

/** The same shapes as lines to draw progressively, wider than them: to clip with the shapes above. */
export const pen = { thickness: 9 };
export const checkLine = `M${[
  [mark.x - mark.short * DIAGONAL, mark.y - mark.short * DIAGONAL],
  [mark.x, mark.y],
  [mark.x + mark.long * DIAGONAL, mark.y - mark.long * DIAGONAL],
].map((point) => point.map(round).join(",")).join("L")}`;
export const ringLine = (() => {
  // clockwise, from one side of the gap to the other, starting and ending inside it
  const at = (degrees) => [Math.cos, Math.sin].map((f) => round(CENTER + 19.95 * f(degrees * Math.PI / 180))).join(",");
  return `M${at(-32)}A19.95,19.95 0,1,1 ${at(-46)}`;
})();

/** For 32 px and less: the check alone, on a 16 x 16 tile. */
export const smallCheckPath = check({ x: 6.6, y: 11.3, short: 4.1, long: 8.6, thickness: 2.7 });

// The creases of the paper, around the point where they meet.
const facets = [
  { tone: "light", opacity: 0.1, points: [[45.36, 50.4], [0, 37.24], [0, 0], [71.3, 0]] },
  { tone: "shade", opacity: 0.16, points: [[45.36, 50.4], [71.3, 0], [108, 0], [108, 43.32]] },
  { tone: "light", opacity: 0.17, points: [[45.36, 50.4], [108, 43.32], [108, 108], [74.69, 108]] },
  { tone: "light", opacity: 0.05, points: [[45.36, 50.4], [74.69, 108], [26.51, 108]] },
  { tone: "shade", opacity: 0.1, points: [[45.36, 50.4], [26.51, 108], [0, 108], [0, 37.24]] },
];

/** Mixes a facet with the paper behind it. */
const blend = (behind, over, opacity) => `#${[1, 3, 5].map((at) => {
  const [a, b] = [behind, over].map((color) => parseInt(color.slice(at, at + 2), 16));
  return Math.round(a + (b - a) * opacity).toString(16).padStart(2, "0").toUpperCase();
}).join("")}`;

/** What a round launcher icon shows, and the splash screen too: 192 dp wide, out of an icon of 288 dp. */
export const iconCircle = "M54,18A36,36 0,1,1 54,90A36,36 0,1,1 54,18Z";

/** Where the creases meet. */
export const crossing = facets[0].points[0];

/** The facets as opaque pieces, to move one by one: { path, color, direction }. They go past the icon, which has to be clipped. */
export const pieces = (colors) => facets.map(({ tone, opacity, points }) => {
  const unit = ([x, y]) => [x, y].map((value) => value / Math.hypot(x, y));
  const [from, to] = [points[1], points.at(-1)].map(([x, y]) => unit([x - crossing[0], y - crossing[1]]));
  const far = ([x, y]) => [crossing[0] + 200 * x, crossing[1] + 200 * y];
  return {
    path: outline([crossing, far(from), far(to)]),
    color: blend(colors.paper, colors[tone], opacity),
    direction: unit([from[0] + to[0], from[1] + to[1]]),
  };
});

/** The shapes of a part of the icon: { path, color, opacity }. */
export const paper = (colors) => [
  { path: "M0,0H108V108H0Z", color: colors.paper, opacity: 1 },
  ...facets.map(({ tone, opacity, points }) => ({ path: outline(points), color: colors[tone], opacity })),
];
export const symbol = (colors) => [
  { path: ringPath, color: colors.ring, opacity: 1 },
  { path: checkPath, color: colors.check, opacity: 1 },
];

export const svgPaths = (shapes) => shapes
  .map(({ path, color, opacity }) => `<path fill="${color}"${opacity < 1 ? ` fill-opacity="${opacity}"` : ""} d="${path}"/>`)
  .join("");
