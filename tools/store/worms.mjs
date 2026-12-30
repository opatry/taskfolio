// The background pattern: worms scattered at random, that never touch each other.
// It is drawn from a fixed seed, so the same call always gives the same picture.

const STEP = 5;
const TAU = Math.PI * 2;

/** A small seeded random generator (mulberry32). */
function randomFrom(seed) {
  let a = seed;
  return () => {
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** A curve through the middle of each segment, bent by the points themselves. */
function smooth(points) {
  const kept = points.filter((_, index) => index % 3 === 0 || index === points.length - 1);
  const at = ([x, y]) => `${x.toFixed(1)} ${y.toFixed(1)}`;
  const middles = kept.slice(1, -1).map((p, i) => `Q${at(p)} ${at([(p[0] + kept[i + 2][0]) / 2, (p[1] + kept[i + 2][1]) / 2])}`);
  return `M${at(kept[0])}${middles.join("")}L${at(kept.at(-1))}`;
}

/**
 * SVG path data covering width x height.
 * gap: distance between the middles of two worms. seed: another number gives another arrangement.
 */
export function worms({ width, height, gap, seed }) {
  const random = randomFrom(seed);
  const cells = new Map();
  const cellOf = (x, y) => `${Math.floor(x / gap)},${Math.floor(y / gap)}`;
  const put = (points) => {
    for (const p of points) {
      const key = cellOf(...p);
      if (!cells.has(key)) cells.set(key, []);
      cells.get(key).push(p);
    }
  };
  const isFree = (x, y) => {
    for (let dx = -1; dx <= 1; dx++)
      for (let dy = -1; dy <= 1; dy++)
        for (const [px, py] of cells.get(cellOf(x + dx * gap, y + dy * gap)) ?? []) if (Math.hypot(px - x, py - y) < gap * 0.96) return false;
    return true;
  };
  const paths = [];

  // A few straight worms lie just past the right edge, so that the others turn before it.
  const edge = Math.ceil(width / gap) * gap;
  for (let y = gap / 2; y < height + gap; y += gap) {
    let x = edge + random() * gap * 4;
    while (x < width + gap) {
      const length = gap * (2 + random() * 5);
      paths.push(`M${x.toFixed(1)} ${y.toFixed(1)}h.01M${(x + gap).toFixed(1)} ${y.toFixed(1)}h${length.toFixed(1)}`);
      for (let at = x; at <= x + gap + length; at += STEP) put([[at, y]]);
      x += length + gap * 2;
    }
  }

  // Worms grow from random places until they meet another one.
  const tries = Math.round((width * height) / (gap * gap) * 26);
  for (let i = 0; i < tries; i++) {
    let x = random() * (width + 2 * gap) - gap;
    let y = random() * (height + 2 * gap) - gap;
    if (!isFree(x, y)) continue;

    let heading = (random() - 0.5) * TAU;
    if (random() < 0.5) heading += Math.PI;
    const points = [[x, y]];
    const target = gap * (2 + random() * 5);
    let bend = 0;
    let left = 0;
    for (let length = 0; length < target; length += STEP) {
      if (left <= 0) {
        // the next arc: its side, how tight it is, and how long it lasts
        bend = (random() < 0.5 ? -1 : 1) * (0.45 + random() * 0.55) * (1.7 / gap);
        left = gap * (0.8 + random() * 1.4);
      }
      left -= STEP;
      heading += bend * STEP;
      x += Math.cos(heading) * STEP;
      y += Math.sin(heading) * STEP;
      const old = points.slice(0, -Math.ceil((gap * 1.6) / STEP));
      if (!isFree(x, y) || old.some(([px, py]) => Math.hypot(px - x, py - y) < gap * 0.96)) break;
      points.push([x, y]);
    }
    if (points.length * STEP < gap * 1.1) continue;
    put(points);
    paths.push(smooth(points));
  }
  return paths.join("");
}
