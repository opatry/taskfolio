// The background pattern: a sheet of folded paper, whose facets catch the light or stay in the shade.
// It is drawn from a fixed seed, so the same call always gives the same picture.

const LIGHT = "#81FFDE";
const SHADE = "#012626";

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

/**
 * SVG triangles covering width x height.
 * size: average side of a facet. seed: another number gives another arrangement.
 */
export function folds({ width, height, size, seed }) {
  const random = randomFrom(seed);
  const columns = Math.ceil(width / size) + 2;
  const rows = Math.ceil(height / size) + 2;
  // The creases meet on a grid, each crossing being pushed away at random. It starts one cell before the picture.
  const place = (index) => (index - 1 + (random() - 0.5) * 0.75) * size;
  const crossings = Array.from({ length: columns + 1 }, (_, i) => Array.from({ length: rows + 1 }, (_, j) => [place(i), place(j)]));

  const facet = (...corners) => {
    const tone = random();
    const lit = tone < 0.5;
    const opacity = lit ? tone * 0.36 : (tone - 0.5) * 0.6;
    const outline = corners.map(([x, y]) => `${x.toFixed(1)} ${y.toFixed(1)}`).join("L");
    return `<path fill="${lit ? LIGHT : SHADE}" fill-opacity="${opacity.toFixed(3)}" d="M${outline}z"/>`;
  };

  const facets = [];
  for (let i = 0; i < columns; i++) {
    for (let j = 0; j < rows; j++) {
      const [a, b, c, d] = [crossings[i][j], crossings[i + 1][j], crossings[i + 1][j + 1], crossings[i][j + 1]];
      // Each cell is folded along one of its two diagonals.
      if (random() < 0.5) facets.push(facet(a, b, c), facet(a, c, d));
      else facets.push(facet(a, b, d), facet(b, c, d));
    }
  }
  return facets.join("");
}
