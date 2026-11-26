import * as fs from 'fs';
import * as path from 'path';
import { hash2i, rnd, Perlin } from './src/gen/noise';
import { World } from './src/gen/world';
import type { Sett } from './src/gen/macro';
import type { Quad, Lot } from './src/gen/streets';

const outDir = process.argv[2];
if (!outDir) {
  throw new Error('usage: golden-dump <outDir>');
}
fs.mkdirSync(outDir, { recursive: true });

const seeds = [0, 1, 123456789];
const lines = (name: string) => {
  const rows: string[] = [];
  return {
    add: (row: Array<string | number>) => rows.push(row.join('\t')),
    save: () => fs.writeFileSync(path.join(outDir, name), rows.join('\n') + '\n'),
  };
};

const prim = lines('primitives.tsv');
const primPts: Array<[number, number]> = [
  [0, 0], [1, 2], [-3, 5], [123, -456], [10000, 20000], [-5000, 7000], [7, 7], [-8, -9],
];
for (const seed of seeds) {
  const p = new Perlin(seed);
  for (const [x, y] of primPts) {
    prim.add([seed, x, y, hash2i(seed, x, y), rnd(seed, x, y), p.n(x / 37.1, y / 41.7), p.fbm(x / 523, y / 487, 4)]);
  }
}
prim.save();

const settlements = lines('settlements.tsv');
const macroRoads = lines('macro_roads.tsv');
const macroLanes = lines('macro_lanes.tsv');
const densities = lines('density.tsv');

for (const seed of seeds) {
  const w = new World(seed);
  for (let cy = -2; cy <= 2; cy++) {
    for (let cx = -2; cx <= 2; cx++) {
      const c = (w.m as any).cell(cx, cy);
      const all: Sett[] = [];
      if (c.hub) all.push(c.hub);
      all.push(...c.hamlets);
      for (const s of all) {
        settlements.add([
          seed, s.hub ? 'hub' : 'hamlet', cx, cy, s.id, s.x, s.y, s.r, s.type, s.name,
          s.ni, s.nj, s.cx, s.cy, s.hub ? 1 : 0,
        ]);
      }
      for (let dir = 0; dir < 4; dir++) {
        const road = w.m.road(cx, cy, dir);
        if (!road) continue;
        road.forEach((s, si) => {
          macroRoads.add([
            seed, cx, cy, dir, si, s.ax, s.ay, s.dx, s.dy, s.il2, s.len, s.hw, s.cls, s.id, s.s0,
          ]);
        });
      }
      (c.lanes as any[]).forEach((road, li) => {
        road.forEach((s: any, si: number) => {
          macroLanes.add([
            seed, cx, cy, li, si, s.ax, s.ay, s.dx, s.dy, s.il2, s.len, s.hw, s.cls, s.id, s.s0,
          ]);
        });
      });
    }
  }
  for (let y = -512; y <= 512; y += 64) {
    for (let x = -512; x <= 512; x += 64) {
      densities.add([seed, x, y, w.m.densityAt(x, y)]);
    }
  }
}
settlements.save();
macroRoads.save();
macroLanes.save();
densities.save();

const nodes = lines('streets_nodes.tsv');
const edges = lines('streets_edges.tsv');
const diags = lines('streets_diag.tsv');
const quads = lines('streets_quads.tsv');
const lots = lines('streets_lots.tsv');
const geo = (a: number[]) => a.join(';');

for (const seed of seeds) {
  const w = new World(seed);
  const near = w.m.settlementsNear(0, 0, 3);
  const center = near[0];
  const ci = center ? center.ni : 0;
  const cj = center ? center.nj : 0;
  const R = 20;
  for (let j = cj - R; j <= cj + R; j++) {
    for (let i = ci - R; i <= ci + R; i++) {
      const n = w.st.node(i, j);
      nodes.add([seed, i, j, n.x, n.y, n.dens, n.land ? 1 : 0, w.st.deg(n)]);
    }
  }
  for (let j = cj - R; j <= cj + R; j++) {
    for (let i = ci - R; i <= ci + R; i++) {
      edges.add([seed, i, j, 0, w.st.edge(i, j, 0)]);
      edges.add([seed, i, j, 1, w.st.edge(i, j, 1)]);
      diags.add([seed, i, j, w.st.diag(i, j)]);
    }
  }
  for (let j = cj - R; j <= cj + R; j++) {
    for (let i = ci - R; i <= ci + R; i++) {
      const q: Quad = w.st.quad(i, j);
      quads.add([
        seed, i, j, geo(q.poly), q.x0, q.y0, q.x1, q.y1, q.cx, q.cy, q.dens, q.kind, q.zone,
        q.st[0], q.st[1], q.st[2], q.st[3], q.hedge, q.crop, q.ux, q.uy, q.h, q.cvx ? 1 : 0, q.lots.length,
      ]);
      q.lots.forEach((lot: Lot, li: number) => {
        lots.add([
          seed, i, j, li, lot.id, lot.zone, lot.shape, lot.side, lot.front, lot.depth,
          lot.cx, lot.cy, lot.ux, lot.uy, lot.hu, lot.hv, lot.a, lot.b, lot.su, lot.sv,
          lot.ring, lot.col, geo(lot.poly),
        ]);
      });
    }
  }
}
nodes.save();
edges.save();
diags.save();
quads.save();
lots.save();

const tiles = lines('tiles.tsv');
for (const seed of seeds) {
  const w = new World(seed);
  for (let y = -504; y <= 504; y += 8) {
    for (let x = -504; x <= 504; x += 8) {
      const t = w.tileAt(x, y);
      tiles.add([seed, x, y, t.tile, t.variant]);
    }
  }
  const near = w.m.settlementsNear(0, 0, 3);
  const c = near[0];
  if (c) {
    const cx = Math.round(c.x);
    const cy = Math.round(c.y);
    for (let y = cy - 36; y <= cy + 36; y++) {
      for (let x = cx - 36; x <= cx + 36; x++) {
        const t = w.tileAt(x, y);
        tiles.add([seed, x, y, t.tile, t.variant]);
      }
    }
  }
}
tiles.save();
