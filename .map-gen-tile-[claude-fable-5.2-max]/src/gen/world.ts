import { Macro, BIN, SEA, RIVER_W, ST_NAMES } from './macro';
import type { Seg, Sett } from './macro';
import { Streets, pip, polyDist, segDist, forestNoise, ZONE_NAMES } from './streets';
import type { Quad, Lot } from './streets';
import { hash2i } from './noise';
import { T, TILES } from './tiles';

/**
 * WORLD — resolves any tile coordinate to a tile, as a pure function of the seed.
 *
 * Caches exist only for speed; they can be dropped at any time and every tile
 * will come back identical.
 */

// Scratch state for the road scan (kept at module level to avoid per-tile allocation).
const R = {
  edge: 99, // signed distance to the nearest road edge of any kind
  cls: 9, // class of the most important road covering this tile (9 = none)
  d: 0, // distance to that road's centre line
  t: 0,
  seg: null as Seg | null,
  id: 0,
  multi: false, // covered by more than one distinct road => junction
  nCls: 9, // class of the road whose edge is nearest
};

function scan(segs: Seg[], x: number, y: number, minHW: number) {
  for (let i = 0; i < segs.length; i++) {
    const s = segs[i];
    const px = x - s.ax;
    const py = y - s.ay;
    let t = (px * s.dx + py * s.dy) * s.il2;
    t = t < 0 ? 0 : t > 1 ? 1 : t;
    const ex = px - t * s.dx;
    const ey = py - t * s.dy;
    const d = Math.sqrt(ex * ex + ey * ey);
    let hw = s.hw;
    if (minHW > 0) {
      // overview levels: fatten roads so they stay continuous between samples
      const mh = s.cls === 0 ? minHW * 1.25 : s.cls === 2 ? minHW * 0.7 : minHW * 0.92;
      if (hw < mh) hw = mh;
    }
    const e = d - hw;
    if (e < R.edge) {
      R.edge = e;
      R.nCls = s.cls;
    }
    if (e < 0) {
      if (R.id === 0) R.id = s.id;
      else if (R.id !== s.id) R.multi = true;
      if (s.cls < R.cls || (s.cls === R.cls && d < R.d)) {
        R.cls = s.cls;
        R.d = d;
        R.t = t;
        R.seg = s;
      }
    }
  }
}

/** 0 = open plot, 1 = building, 2 = courtyard. */
function footprint(L: Lot, x: number, y: number, dLot: number, dOut: number): number {
  if (L.shape < 0) return 0;
  const inner = Math.min(dLot - L.side, dOut - L.front);
  if (inner < 0 || dOut > L.front + L.depth) return 0;
  const rx = x - L.cx;
  const ry = y - L.cy;
  const u = (rx * L.ux + ry * L.uy) / L.hu;
  const v = (-rx * L.uy + ry * L.ux) / L.hv;
  switch (L.shape) {
    case 1: // L
      if (u * L.su > L.a && v * L.sv > L.b) return 0;
      break;
    case 2: // U
      if (Math.abs(u) < 0.4 && v * L.sv > L.b) return 0;
      break;
    case 3: // perimeter block with courtyard
      if (inner > L.ring) return 2;
      break;
    case 4: // chamfered corner
      if (u * L.su + v * L.sv > 0.95 + L.a) return 0;
      break;
    case 5: // round
      if (rx * rx + ry * ry > L.ring) return 0;
      break;
    case 6: // plus / T
      if (Math.abs(u) > 0.36 + L.a * 0.3 && Math.abs(v) > 0.36 + L.b * 0.3) return 0;
      break;
    case 7: // Z
      if ((u > 0.05 && v * L.sv > 0.22) || (u < -0.05 && v * L.sv < -0.22)) return 0;
      break;
  }
  return 1;
}

let oT = 0;
let oV = 0;
let oB = 0;
let oG = 0; // ground tile under a building, used if the footprint is pruned
let oGV = 0;
function put(t: number, v: number, b = 0) {
  oT = t;
  oV = v;
  oB = b;
}

const FIELD = [T.WHEAT, T.CROP, T.SOIL, T.PASTURE];
const ROAD_CLASS = ['Highway', 'Main road', 'Country lane', 'Avenue', 'Street'];

export interface TileDesc {
  x: number;
  y: number;
  tile: number;
  variant: number;
  name: string;
  group: string;
  notes: string[];
  sett: Sett | null;
  settDist: number;
}

export class World {
  readonly seed: number;
  readonly m: Macro;
  readonly st: Streets;
  private sT = new Uint8Array(0);
  private sV = new Uint8Array(0);
  private sG = new Uint8Array(0);
  private sGV = new Uint8Array(0);
  private sE = new Uint8Array(0);
  private sB = new Uint32Array(0);

  constructor(seed: number) {
    this.seed = seed >>> 0;
    this.m = new Macro(this.seed);
    this.st = new Streets(this.m);
  }

  /** Drop caches if they grow large. Safe at any time: results never change. */
  trim() {
    if (this.st.cacheSize > 350000 || this.m.cacheSize > 60000) {
      this.st.clear();
      this.m.clear();
    }
  }

  /** Evaluate one sample point. `step` > 1 is used for zoomed-out overviews. */
  private ev(x: number, y: number, step: number): void {
    const m = this.m;
    const bin = m.bin(Math.floor(x / BIN), Math.floor(y / BIN));
    const e = m.elev(x, y);
    const rv = m.river(x, y);
    const water = e < SEA || rv < RIVER_W;
    const dens = m.density(x, y, bin.setts);
    const minHW = step > 1 ? step * 0.6 : 0;
    const h = hash2i(this.seed ^ 0x91, x, y);

    R.edge = 99;
    R.cls = 9;
    R.seg = null;
    R.id = 0;
    R.multi = false;
    R.nCls = 9;

    // 1. Inter-settlement roads (highways, main roads, lanes) and hub roundabouts.
    if (bin.segs.length) scan(bin.segs, x, y, minHW);
    if (step < 8) {
      for (let i = 0; i < bin.rounds.length; i++) {
        const r = bin.rounds[i];
        const d = Math.hypot(x - r.x, y - r.y);
        if (d < r.ri) {
          put(T.ISLAND, h & 3);
          return;
        }
        const ee = d - r.ro;
        if (ee < R.edge) {
          R.edge = ee;
          R.nCls = 1;
        }
        if (ee < 0) {
          R.multi = true;
          if (R.cls > 1) {
            R.cls = 1;
            R.seg = null;
          }
        }
      }
    }

    // 2. Local street web of the containing block.
    let q: Quad | null = null;
    if (step < 8 && (!water || dens > -0.3)) {
      q = this.st.locate(x, y);
      if (q) {
        const c = this.st.ctx(q);
        if (c.segs.length) scan(c.segs, x, y, minHW);
        const br = minHW > 3.1 ? minHW : 3.1;
        for (let i = 0; i < c.bulbs.length; i += 2) {
          const ee = Math.hypot(x - c.bulbs[i], y - c.bulbs[i + 1]) - br;
          if (ee < R.edge) {
            R.edge = ee;
            R.nCls = 4;
          }
          if (ee < 0 && R.cls > 4) {
            R.cls = 4;
            R.seg = null;
          }
        }
      }
    }

    const urban = dens > 0.04;

    // 3. Carriageway. (Country lanes are too small to show at country scale.)
    if (R.cls < 9 && !(R.cls === 2 && step >= 16)) {
      if (water) {
        put(T.BRIDGE, 0);
        return;
      }
      const sg = R.seg as Seg | null;
      const mark = step === 1 && !R.multi && sg !== null;
      const dash = mark && (Math.floor((sg.s0 + R.t * sg.len) / 2) & 1) === 0;
      const tex = (h & 7) === 0 ? 1 : 0;
      switch (R.cls) {
        case 0:
          if (mark && R.d < 0.6) put(T.MEDIAN, urban ? 5 : 0);
          else if (dash && Math.abs(R.d - 2.1) < 0.5) put(T.HIGHWAY_LINE, 0);
          else put(T.HIGHWAY, tex);
          return;
        case 1:
          if (dash && R.d < 0.5) put(T.ROAD_LINE, 0);
          else put(T.MAIN_ROAD, step >= 16 ? 7 : tex);
          return;
        case 2:
          put(urban ? T.STREET : T.LANE, h & 3);
          return;
        default: {
          if (mark) {
            const s = R.t * sg.len;
            const r = sg.len - s;
            if ((sg.cwA >= 0 && s >= sg.cwA && s < sg.cwA + 1.1) || (sg.cwB >= 0 && r >= sg.cwB && r < sg.cwB + 1.1)) {
              put(T.CROSSWALK, Math.floor(R.d * 1.4 + 0.5) & 1);
              return;
            }
          }
          if (R.cls === 3 && dash && R.d < 0.5) put(T.ROAD_LINE, 0);
          else put(R.cls === 3 ? T.AVENUE : T.STREET, tex);
          return;
        }
      }
    }

    // 4. Roadside: pavement in town, gravel shoulder in the country, parapet over water.
    if (step < 4) {
      const paved = urban || R.nCls >= 3;
      const band = paved ? 1.3 : R.nCls === 0 ? 1.0 : R.nCls === 1 ? 0.7 : -1;
      if (R.edge < band) {
        if (water) put(T.BRIDGE_RAIL, 0);
        else put(paved ? T.PAVEMENT : T.SHOULDER, (h & 15) === 0 ? 1 : 0);
        return;
      }
    }

    // 5. Water.
    if (water) {
      if (e >= SEA) put(T.RIVER, h & 1);
      else if (e < SEA - 0.1) put(T.DEEP, h & 1);
      else if (e < SEA - 0.025) put(T.WATER, h & 1);
      else put(T.SHALLOW, h & 1);
      return;
    }
    if (e < SEA + 0.007) {
      put(T.SAND, h & 3);
      return;
    }

    // 6. Zoomed-out overview: summarise instead of resolving blocks.
    if (step >= 8) {
      if (dens > 0.1) {
        put(T.URBAN, dens > 0.55 ? 5 : h & 3);
        return;
      }
      this.wild(x, y, e, dens, null, h, step);
      return;
    }

    // 7. Urban block interior: plots, buildings, parks, plazas, car parks.
    if (q && q.kind > 0) {
      const dOut = R.edge - 1.3; // distance behind the back of the pavement
      if (q.kind === 1) {
        if (dOut <= 13) {
          this.plot(q, x, y, dOut, h);
          return;
        }
      } else {
        this.civic(q, x, y, h);
        return;
      }
    }

    // 8. Countryside.
    this.wild(x, y, e, dens, q, h, 0);
  }

  private plot(q: Quad, x: number, y: number, dOut: number, h: number) {
    let L: Lot | null = null;
    for (let i = 0; i < q.lots.length; i++) {
      if (pip(q.lots[i].poly, x, y)) {
        L = q.lots[i];
        break;
      }
    }
    if (!L) L = q.lots[0];
    // what the open ground of this plot looks like here
    let gt: number;
    let gv = L.col & 3;
    if (L.zone === 0 || (L.zone === 1 && (L.col & 1) === 0)) {
      if (h % 100 < 5 && dOut > 1) {
        gt = T.TREE;
        gv = h & 1;
      } else gt = T.PLOT_LAWN;
    } else if (L.zone === 3) gt = T.PLOT_YARD;
    else gt = T.PLOT_PAVED;

    const f = footprint(L, x, y, polyDist(L.poly, x, y), dOut);
    if (f === 1) {
      put(T.FLOOR, L.zone === 3 ? 6 + (L.col & 1) : L.col, L.id);
      oG = gt;
      oGV = gv;
    } else if (f === 2) {
      put(T.COURTYARD, (h & 31) === 0 ? 5 : L.col & 3);
    } else {
      put(gt, gv);
    }
  }

  private civic(q: Quad, x: number, y: number, h: number) {
    const p = q.poly;
    const dc = Math.hypot(x - q.cx, y - q.cy);
    if (q.kind === 2) {
      const pond = (q.h & 0x100) !== 0;
      if (pond && dc < 3.7) put(T.POND, h & 1);
      else if (pond && dc < 4.9) put(T.PATH, 0);
      else if (segDist(p[0], p[1], p[4], p[5], x, y) < 0.75 || segDist(p[2], p[3], p[6], p[7], x, y) < 0.75) put(T.PATH, 0);
      else if (h % 100 < 16) put(T.TREE, h & 1);
      else put(T.PARK, h & 3);
    } else if (q.kind === 3) {
      if (dc < 1.7) put(T.FOUNTAIN, 0);
      else if (dc > 4 && ((x % 5) + 5) % 5 === 0 && ((y % 5) + 5) % 5 === 0) put(T.TREE, 0);
      else put(T.PLAZA, (x + y) & 1 ? 0 : 3);
    } else {
      const u = (x - q.cx) * q.ux + (y - q.cy) * q.uy;
      const v = -(x - q.cx) * q.uy + (y - q.cy) * q.ux;
      const row = ((Math.floor(v) % 6) + 6) % 6;
      if (row === 2 || row === 5 || (Math.floor(u) & 1) !== 0) put(T.PARKING, (h & 7) === 0 ? 1 : 0);
      else put(T.PARKING_LINE, 0);
    }
  }

  private wild(x: number, y: number, e: number, dens: number, q: Quad | null, h: number, ov: number) {
    const m = this.m;
    if (e > 0.5) {
      put(T.ROCK, h & 3);
      return;
    }
    const wood = forestNoise(m, x, y);
    if (ov) {
      // coarse stand-in for the field patchwork
      const farm = m.pF.n(x / 330 + 80, y / 330 + 80);
      if (e < 0.42 && (dens > -0.9 || farm > 0.1) && !(wood > 0.2 && dens < -0.25)) {
        if (ov >= 16) put(T.PASTURE, h & 1 ? 5 : 3);
        else put(FIELD[hash2i(this.seed ^ 0x94, Math.floor(x / 56), Math.floor(y / 56)) & 3], 0);
        return;
      }
      if (wood > 0.22 && dens < -0.02) put(T.FOREST, h & 3);
      else put(m.pD.n(x / 45 + 200, y / 45 + 200) > 0.12 ? T.MEADOW : T.GRASS, h & 3);
      return;
    } else if (q && q.crop >= 0) {
      if (q.hedge) {
        const p = q.poly;
        for (let s = 0; s < 4; s++) {
          if (q.hedge & (1 << s)) {
            const a = s * 2;
            const b = ((s + 1) & 3) * 2;
            if (segDist(p[a], p[a + 1], p[b], p[b + 1], x, y) < 0.6) {
              put(T.HEDGE, h & 3);
              return;
            }
          }
        }
      }
      if (q.crop === 3) {
        if (h % 211 === 0) put(T.TREE, 0);
        else put(T.PASTURE, h & 3);
      } else {
        const row = Math.floor(-(x - q.cx) * q.uy + (y - q.cy) * q.ux) & 1;
        put(FIELD[q.crop], row ? 1 : 0);
      }
      return;
    }
    if (wood > 0.22 && dens < -0.02) {
      put((h & 255) < 196 ? T.FOREST : T.UNDERGROWTH, h & 3);
    } else if (wood > 0.08 && (h & 255) < (wood - 0.08) * 1100) {
      put(T.FOREST, h & 3);
    } else if ((h & 1023) < 9) {
      put(T.FOREST, 0);
    } else {
      put(m.pD.n(x / 45 + 200, y / 45 + 200) > 0.12 ? T.MEADOW : T.GRASS, h & 3);
    }
  }

  /**
   * Fill an n x n grid of samples starting at (x0, y0) with spacing `step`.
   * At full detail a building tile becomes WALL when any of its 8 neighbours
   * is not part of the same building — that is the building outline.
   */
  sample(x0: number, y0: number, step: number, n: number, outT: Uint8Array, outV: Uint8Array) {
    if (step > 2) {
      for (let j = 0, k = 0; j < n; j++) {
        for (let i = 0; i < n; i++, k++) {
          this.ev(x0 + i * step, y0 + j * step, step);
          outT[k] = oT;
          outV[k] = oV;
        }
      }
      return;
    }
    // Margin of 3: one ring for wall detection plus two for the thickness filter.
    const M = 3;
    const w = n + 2 * M;
    if (this.sT.length < w * w) {
      this.sT = new Uint8Array(w * w);
      this.sV = new Uint8Array(w * w);
      this.sG = new Uint8Array(w * w);
      this.sGV = new Uint8Array(w * w);
      this.sE = new Uint8Array(w * w);
      this.sB = new Uint32Array(w * w);
    }
    const sT = this.sT;
    const sV = this.sV;
    const sG = this.sG;
    const sGV = this.sGV;
    const sE = this.sE;
    const sB = this.sB;
    for (let j = 0, k = 0; j < w; j++) {
      for (let i = 0; i < w; i++, k++) {
        this.ev(x0 + (i - M) * step, y0 + (j - M) * step, step);
        sT[k] = oT;
        sV[k] = oV;
        sB[k] = oB;
        sE[k] = 0;
        if (oB) {
          sG[k] = oG;
          sGV[k] = oGV;
        }
      }
    }
    // Thickness filter (morphological opening with a 3x3 element): a building
    // tile survives only if it belongs to some 3x3 block lying wholly inside the
    // same building. This removes slivers so every building can hold a
    // wall - floor - wall cross-section.
    for (let j = 1; j < w - 1; j++) {
      for (let i = 1; i < w - 1; i++) {
        const k = j * w + i;
        const b = sB[k];
        if (
          b !== 0 &&
          sB[k - 1] === b && sB[k + 1] === b && sB[k - w] === b && sB[k + w] === b &&
          sB[k - w - 1] === b && sB[k - w + 1] === b && sB[k + w - 1] === b && sB[k + w + 1] === b
        ) sE[k] = 1;
      }
    }
    for (let j = 2; j < w - 2; j++) {
      for (let i = 2; i < w - 2; i++) {
        const k = j * w + i;
        const b = sB[k];
        if (b === 0 || sE[k]) continue;
        // cores are never pruned, so reading neighbours while clearing in place is safe
        if (
          (sE[k - 1] && sB[k - 1] === b) || (sE[k + 1] && sB[k + 1] === b) ||
          (sE[k - w] && sB[k - w] === b) || (sE[k + w] && sB[k + w] === b) ||
          (sE[k - w - 1] && sB[k - w - 1] === b) || (sE[k - w + 1] && sB[k - w + 1] === b) ||
          (sE[k + w - 1] && sB[k + w - 1] === b) || (sE[k + w + 1] && sB[k + w + 1] === b)
        ) continue;
        sB[k] = 0;
        sT[k] = sG[k];
        sV[k] = sGV[k];
      }
    }
    // Outline: any building tile touching something that is not the same building is a wall.
    for (let j = 0, o = 0; j < n; j++) {
      for (let i = 0; i < n; i++, o++) {
        const k = (j + M) * w + i + M;
        let t = sT[k];
        if (t === T.FLOOR) {
          const b = sB[k];
          if (
            sB[k - 1] !== b || sB[k + 1] !== b || sB[k - w] !== b || sB[k + w] !== b ||
            sB[k - w - 1] !== b || sB[k - w + 1] !== b || sB[k + w - 1] !== b || sB[k + w + 1] !== b
          ) t = T.WALL;
        }
        outT[o] = t;
        outV[o] = sV[k];
      }
    }
  }

  /** The tile at exactly (x, y). Pure: depends only on the seed and the coordinates. */
  tileAt(x: number, y: number): { tile: number; variant: number } {
    const t = new Uint8Array(1);
    const v = new Uint8Array(1);
    this.sample(x, y, 1, 1, t, v);
    return { tile: t[0], variant: v[0] };
  }

  /** Human-readable account of what a tile is and why. */
  describe(x: number, y: number): TileDesc {
    const { tile, variant } = this.tileAt(x, y);
    const info = TILES[tile];
    const notes: string[] = [];
    const m = this.m;
    const bin = m.bin(Math.floor(x / BIN), Math.floor(y / BIN));
    let sett: Sett | null = null;
    let best = 1e9;
    for (const s of bin.setts) {
      const d = Math.hypot(x - s.x, y - s.y);
      if (d < s.r * 1.25 && d / s.r < best) {
        best = d / s.r;
        sett = s;
      }
    }
    this.ev(x, y, 1);
    const cls = R.cls < 9 ? R.cls : R.edge < 1.3 ? R.nCls : 9;
    if (info.group === 'Roads' && cls < 9) notes.push(ROAD_CLASS[cls]);
    const q = this.st.locate(x, y);
    if (q) {
      if (info.group === 'Buildings' || info.group === 'Civic') {
        if (q.kind === 1) notes.push(`${ZONE_NAMES[q.zone]} block`);
        else if (q.kind === 2) notes.push('Public park');
        else if (q.kind === 3) notes.push('Town square');
        else if (q.kind === 4) notes.push('Car park');
      }
      notes.push(`Block ${q.i},${q.j}`);
    }
    if (oB) notes.push(`Building #${(oB >>> 8).toString(16).toUpperCase().padStart(6, '0')}`);
    return {
      x, y, tile, variant, name: info.name, group: info.group, notes, sett,
      settDist: sett ? Math.round(Math.hypot(x - sett.x, y - sett.y)) : 0,
    };
  }

  settlementLabel(s: Sett): string {
    return `${s.name} · ${ST_NAMES[s.type]}`;
  }
}
