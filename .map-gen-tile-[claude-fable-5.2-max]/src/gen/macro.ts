import { Perlin, hash2i, rnd } from './noise';

/**
 * MACRO LAYER — the "country" scale.
 *
 * The plane is divided into region cells. Each cell deterministically owns one
 * hub settlement (city / town / village / hamlet) plus a few outlying hamlets.
 * Hubs of neighbouring cells are joined by curved highways / main roads, so the
 * national network is connected without ever generating the whole world: any
 * point only needs to look at the handful of cells around it.
 */

export const S = 28; // street lattice spacing (tiles)
export const CELL = S * 16; // region cell size (tiles)
export const BIN = 64; // spatial bin for road lookups (divides CELL)
export const SEA = -0.27;
export const RIVER_W = 0.0125;

export const ST = { HAMLET: 1, VILLAGE: 2, TOWN: 3, CITY: 4 } as const;
export const ST_NAMES = ['', 'Hamlet', 'Village', 'Town', 'City'];

export interface Sett {
  id: number;
  x: number;
  y: number;
  r: number;
  type: number;
  name: string;
  ni: number;
  nj: number;
  cx: number;
  cy: number;
  hub: boolean;
}

/** Road centre-line segment. cls: 0 highway, 1 main road, 2 lane, 3 avenue, 4 street. */
export interface Seg {
  ax: number;
  ay: number;
  dx: number;
  dy: number;
  il2: number;
  len: number;
  hw: number;
  cls: number;
  id: number;
  s0: number;
  cwA: number;
  cwB: number;
}

export interface Round {
  x: number;
  y: number;
  ri: number;
  ro: number;
}

export interface Bin {
  segs: Seg[];
  setts: Sett[];
  rounds: Round[];
}

interface Cell {
  hub: Sett | null;
  hamlets: Sett[];
  lanes: Road[];
}

export function mkSeg(
  ax: number,
  ay: number,
  bx: number,
  by: number,
  hw: number,
  cls: number,
  id: number,
  s0: number,
): Seg {
  const dx = bx - ax;
  const dy = by - ay;
  const l2 = dx * dx + dy * dy;
  return { ax, ay, dx, dy, il2: l2 > 0 ? 1 / l2 : 0, len: Math.sqrt(l2), hw, cls, id, s0, cwA: -1, cwB: -1 };
}

/** A polyline road: its segments plus a bounding box for quick rejection. */
export type Road = Seg[] & { bb: number[] };

function polyline(pts: number[], hw: number, cls: number, id: number): Road {
  const out = [] as unknown as Road;
  const bb = [1e12, 1e12, -1e12, -1e12];
  for (let i = 0; i < pts.length; i += 2) {
    bb[0] = Math.min(bb[0], pts[i]);
    bb[1] = Math.min(bb[1], pts[i + 1]);
    bb[2] = Math.max(bb[2], pts[i]);
    bb[3] = Math.max(bb[3], pts[i + 1]);
  }
  out.bb = bb;
  let s0 = 0;
  for (let i = 0; i + 3 < pts.length; i += 2) {
    const sg = mkSeg(pts[i], pts[i + 1], pts[i + 2], pts[i + 3], hw, cls, id, s0);
    s0 += sg.len;
    out.push(sg);
  }
  return out;
}

const CO = 32768;
const ckey = (cx: number, cy: number) => (cx + CO) * 65536 + (cy + CO);
const BO = 1 << 20;
const bkey = (bx: number, by: number) => (bx + BO) * 2097152 + (by + BO);

const PRE = ['Ash', 'Bel', 'Cor', 'Dun', 'El', 'Fen', 'Gar', 'Hol', 'Ives', 'Kel', 'Lor', 'Mar', 'Nor', 'Ox', 'Pen', 'Quar', 'Rav', 'Stan', 'Thorn', 'Ul', 'Ver', 'Wes', 'Yar', 'Brad', 'Clay', 'Wood', 'Mill', 'King', 'Red', 'Hart', 'Lang', 'Whit'];
const MID = ['', '', '', 'a', 'e', 'i', 'en', 'er', 'ing', 'ley', 'ings'];
const SUF = ['ton', 'ford', 'ham', 'bury', 'wick', 'mouth', 'field', 'stead', 'by', 'port', 'dale', 'chester', 'worth', 'bridge', 'haven', 'combe', 'well'];

const P = { x: 0, y: 0 };
const DX = [1, 0, 1, -1];
const DY = [0, 1, 1, 1];

export class Macro {
  readonly seed: number;
  readonly pE: Perlin;
  readonly pR: Perlin;
  readonly pW: Perlin;
  readonly pD: Perlin;
  readonly pF: Perlin;
  private cells = new Map<number, Cell>();
  private bins = new Map<number, Bin>();
  private roads = new Map<number, Road | null>();
  private lastBin: Bin | null = null;
  private lastBinKey = -1;

  constructor(seed: number) {
    this.seed = seed;
    this.pE = new Perlin(seed ^ 0x1111);
    this.pR = new Perlin(seed ^ 0x2222);
    this.pW = new Perlin(seed ^ 0x3333);
    this.pD = new Perlin(seed ^ 0x4444);
    this.pF = new Perlin(seed ^ 0x5555);
  }

  get cacheSize() {
    return this.bins.size;
  }

  clear() {
    this.cells.clear();
    this.bins.clear();
    this.roads.clear();
    this.lastBin = null;
    this.lastBinKey = -1;
  }

  // ---- terrain -------------------------------------------------------------

  elev(x: number, y: number): number {
    return this.pE.fbm(x / 1100, y / 1100, 4);
  }

  /** Distance-like value to the nearest river centre line (0 = centre). */
  river(x: number, y: number): number {
    return Math.abs(this.pR.n(x / 760, y / 760) + 0.28 * this.pR.n(x / 210 + 50, y / 210 + 50));
  }

  isSea(x: number, y: number): boolean {
    return this.elev(x, y) < SEA;
  }

  isLand(x: number, y: number): boolean {
    return this.elev(x, y) > SEA + 0.03 && this.river(x, y) > RIVER_W * 1.7;
  }

  // ---- warped street lattice ----------------------------------------------

  warpX(x: number, y: number): number {
    return 46 * this.pW.n(x / 420, y / 420) + 11 * this.pW.n(x / 120 + 300, y / 120 + 300);
  }

  warpY(x: number, y: number): number {
    return 46 * this.pW.n(x / 420 + 700, y / 420 + 700) + 11 * this.pW.n(x / 120 + 900, y / 120 + 900);
  }

  /** World position of street-lattice node (i, j). Arterial lines jitter less. */
  nodePos(i: number, j: number, out: { x: number; y: number }) {
    const bx = i * S;
    const by = j * S;
    const jx = (i & 3) === 0 ? 0.07 : 0.2;
    const jy = (j & 3) === 0 ? 0.07 : 0.2;
    out.x = bx + this.warpX(bx, by) + (rnd(this.seed ^ 0x51, i, j) - 0.5) * 2 * jx * S;
    out.y = by + this.warpY(bx, by) + (rnd(this.seed ^ 0x52, i, j) - 0.5) * 2 * jy * S;
  }

  // ---- settlements ----------------------------------------------------------

  private name(id: number): string {
    const a = PRE[id % PRE.length];
    const b = MID[(id >>> 8) % MID.length];
    const c = SUF[(id >>> 16) % SUF.length];
    return a + b + c;
  }

  private mkSett(ni: number, nj: number, x: number, y: number, r: number, type: number, cx: number, cy: number, hub: boolean): Sett {
    const id = hash2i(this.seed ^ 0xa5, ni, nj);
    return { id, x, y, r, type, name: this.name(id), ni, nj, cx, cy, hub };
  }

  cell(cx: number, cy: number): Cell {
    const k = ckey(cx, cy);
    let c = this.cells.get(k);
    if (c) return c;
    const sd = this.seed;
    c = { hub: null, hamlets: [], lanes: [] };
    this.cells.set(k, c);

    const tr = rnd(sd ^ 0xa2, cx, cy);
    const type = tr < 0.07 ? ST.CITY : tr < 0.3 ? ST.TOWN : tr < 0.72 ? ST.VILLAGE : ST.HAMLET;
    const rr = rnd(sd ^ 0xa3, cx, cy);
    const r = type === ST.CITY ? 160 + 60 * rr : type === ST.TOWN ? 85 + 30 * rr : type === ST.VILLAGE ? 48 + 16 * rr : 32 + 8 * rr;

    // Hub: try a few candidate sites, snap each to a street-lattice node, take the first on dry land.
    for (let t = 0; t < 6 && !c.hub; t++) {
      const px = (cx + 0.18 + 0.64 * rnd(sd ^ (0xb0 + t), cx, cy)) * CELL;
      const py = (cy + 0.18 + 0.64 * rnd(sd ^ (0xc0 + t), cx, cy)) * CELL;
      const ni = Math.round(px / S);
      const nj = Math.round(py / S);
      this.nodePos(ni, nj, P);
      if (this.isLand(P.x, P.y)) c.hub = this.mkSett(ni, nj, P.x, P.y, r, type, cx, cy, true);
    }
    const hub = c.hub;
    if (!hub) return c;

    // Outlying hamlets, each tied to the hub by a winding country lane.
    const n = Math.floor(rnd(sd ^ 0xa6, cx, cy) * 3);
    for (let h = 0; h < n; h++) {
      const px = (cx + 0.08 + 0.84 * rnd(sd ^ (0xd0 + h), cx, cy)) * CELL;
      const py = (cy + 0.08 + 0.84 * rnd(sd ^ (0xd8 + h), cx, cy)) * CELL;
      const ni = Math.round(px / S);
      const nj = Math.round(py / S);
      this.nodePos(ni, nj, P);
      const hx = P.x;
      const hy = P.y;
      if (!this.isLand(hx, hy)) continue;
      const dx = hub.x - hx;
      const dy = hub.y - hy;
      const L = Math.hypot(dx, dy);
      if (L < hub.r + 70) continue;
      const off = (rnd(sd ^ (0xe8 + h), cx, cy) - 0.5) * 0.4 * L;
      const mx = (hx + hub.x) / 2 - (dy / L) * off;
      const my = (hy + hub.y) / 2 + (dx / L) * off;
      const N = Math.max(6, Math.round(L / 20));
      const pts: number[] = [];
      let wet = false;
      for (let i = 0; i <= N && !wet; i++) {
        const t = i / N;
        const a = (1 - t) * (1 - t);
        const b = 2 * t * (1 - t);
        const d = t * t;
        const qx = a * hx + b * mx + d * hub.x;
        const qy = a * hy + b * my + d * hub.y;
        if (this.isSea(qx, qy)) wet = true;
        pts.push(qx, qy);
      }
      if (wet) continue;
      const hr = 30 + 10 * rnd(sd ^ (0xf0 + h), cx, cy);
      c.hamlets.push(this.mkSett(ni, nj, hx, hy, hr, ST.HAMLET, cx, cy, false));
      c.lanes.push(polyline(pts, 1.1, 2, -(k * 8 + 3 + h)));
    }
    return c;
  }

  /** Settlement (if any) whose centre is exactly lattice node (i, j). */
  settAtNode(i: number, j: number): Sett | null {
    const c = this.cell(Math.floor(i / 16), Math.floor(j / 16));
    if (c.hub && c.hub.ni === i && c.hub.nj === j) return c.hub;
    for (const h of c.hamlets) if (h.ni === i && h.nj === j) return h;
    return null;
  }

  /** Number of macro roads (highways + lanes) terminating at a settlement. */
  arms(s: Sett): number {
    if (!s.hub) return 1;
    return this.hubDeg(s.cx, s.cy) + this.cell(s.cx, s.cy).lanes.length;
  }

  // ---- inter-settlement roads ----------------------------------------------

  /** Road from hub(cx, cy) to its E (0), S (1), SE (2) or SW (3) neighbour, or null. */
  road(cx: number, cy: number, dir: number): Road | null {
    const k = ckey(cx, cy) * 4 + dir;
    let r = this.roads.get(k);
    if (r !== undefined) return r;
    r = this.buildRoad(cx, cy, dir, k);
    this.roads.set(k, r);
    return r;
  }

  private buildRoad(cx: number, cy: number, dir: number, k: number): Road | null {
    const sd = this.seed;
    const a = this.cell(cx, cy).hub;
    const b = this.cell(cx + DX[dir], cy + DY[dir]).hub;
    if (!a || !b) return null;
    // Bigger places attract more links; hamlets get few.
    const lo = Math.min(a.type, b.type);
    const hi = Math.max(a.type, b.type);
    let ok: boolean;
    if (dir < 2) {
      ok = rnd(sd ^ 0xe1, cx * 4 + dir, cy) < (lo >= ST.TOWN ? 0.64 : lo === ST.VILLAGE ? 0.46 : 0.3);
      if (!ok) {
        // Every hub nominates one preferred direction so no settlement is left unconnected.
        const pa = hash2i(sd ^ 0xe2, a.cx, a.cy) & 3;
        const pb = hash2i(sd ^ 0xe2, b.cx, b.cy) & 3;
        ok = pa === dir || pb === dir + 2;
      }
    } else if (dir === 2) {
      // each 2x2 block of cells may own one diagonal, never both (so diagonals do not cross)
      ok = lo >= ST.VILLAGE && rnd(sd ^ 0xe5, cx, cy) < 0.24;
    } else {
      const v = rnd(sd ^ 0xe5, cx - 1, cy);
      ok = lo >= ST.VILLAGE && v >= 0.24 && v < 0.48;
    }
    if (!ok) return null;

    const dx = b.x - a.x;
    const dy = b.y - a.y;
    const L = Math.hypot(dx, dy);
    const nx = -dy / L;
    const ny = dx / L;
    const o1 = (rnd(sd ^ 0xe3, cx * 4 + dir, cy) - 0.5) * 0.5 * L;
    const o2 = (rnd(sd ^ 0xe4, cx * 4 + dir, cy) - 0.5) * 0.5 * L;
    const c1x = a.x + dx * 0.33 + nx * o1;
    const c1y = a.y + dy * 0.33 + ny * o1;
    const c2x = a.x + dx * 0.67 + nx * o2;
    const c2y = a.y + dy * 0.67 + ny * o2;
    const N = 28;
    const pts: number[] = [];
    let wet = 0;
    for (let i = 0; i <= N; i++) {
      const t = i / N;
      const u = 1 - t;
      let px = u * u * u * a.x + 3 * u * u * t * c1x + 3 * u * t * t * c2x + t * t * t * b.x;
      let py = u * u * u * a.y + 3 * u * u * t * c1y + 3 * u * t * t * c2y + t * t * t * b.y;
      // gentle wander so long roads are not perfectly smooth curves
      const w = 16 * Math.sin(Math.PI * t) * this.pW.n(px / 95 + 500, py / 95 + 500);
      px += nx * w;
      py += ny * w;
      if (this.isSea(px, py)) wet++;
      pts.push(px, py);
    }
    if (wet > N * 0.3) return null;
    // Highways join towns and cities (and a city to its satellite villages); everything else is a main road.
    const big = lo >= ST.TOWN || (hi === ST.CITY && lo >= ST.VILLAGE);
    return polyline(pts, big ? 3.6 : 2.2, big ? 0 : 1, -(k * 8 + 1));
  }

  hubDeg(cx: number, cy: number): number {
    return (
      (this.road(cx, cy, 0) ? 1 : 0) +
      (this.road(cx, cy, 1) ? 1 : 0) +
      (this.road(cx - 1, cy, 0) ? 1 : 0) +
      (this.road(cx, cy - 1, 1) ? 1 : 0) +
      (this.road(cx, cy, 2) ? 1 : 0) +
      (this.road(cx, cy, 3) ? 1 : 0) +
      (this.road(cx - 1, cy - 1, 2) ? 1 : 0) +
      (this.road(cx + 1, cy - 1, 3) ? 1 : 0)
    );
  }

  // ---- spatial bins ---------------------------------------------------------

  /** Everything macro-scale that can influence tiles inside a 64x64 bin. */
  bin(bx: number, by: number): Bin {
    const k = bkey(bx, by);
    if (k === this.lastBinKey && this.lastBin) return this.lastBin;
    let b = this.bins.get(k);
    if (!b) {
      b = this.buildBin(bx, by);
      this.bins.set(k, b);
    }
    this.lastBin = b;
    this.lastBinKey = k;
    return b;
  }

  private buildBin(bx: number, by: number): Bin {
    const M = 28;
    const x0 = bx * BIN - M;
    const y0 = by * BIN - M;
    const x1 = (bx + 1) * BIN + M;
    const y1 = (by + 1) * BIN + M;
    const ccx = Math.floor((bx * BIN) / CELL);
    const ccy = Math.floor((by * BIN) / CELL);
    const mx = (bx + 0.5) * BIN;
    const my = (by + 0.5) * BIN;
    const b: Bin = { segs: [], setts: [], rounds: [] };
    const add = (list: Road) => {
      const bb = list.bb;
      if (bb[2] < x0 || bb[0] > x1 || bb[3] < y0 || bb[1] > y1) return;
      for (const s of list) {
        const ex = s.ax + s.dx;
        const ey = s.ay + s.dy;
        if (Math.max(s.ax, ex) >= x0 && Math.min(s.ax, ex) <= x1 && Math.max(s.ay, ey) >= y0 && Math.min(s.ay, ey) <= y1) b.segs.push(s);
      }
    };
    const consider = (s: Sett) => {
      if (Math.hypot(mx - s.x, my - s.y) < s.r * 2.2 + 70) b.setts.push(s);
    };
    for (let cy = ccy - 2; cy <= ccy + 2; cy++) {
      for (let cx = ccx - 2; cx <= ccx + 2; cx++) {
        const c = this.cell(cx, cy);
        for (let dir = 0; dir < 4; dir++) {
          const r = this.road(cx, cy, dir);
          if (r) add(r);
        }
        if (Math.abs(cx - ccx) <= 1 && Math.abs(cy - ccy) <= 1) for (const l of c.lanes) add(l);
        if (c.hub) {
          consider(c.hub);
          if (Math.abs(c.hub.x - mx) < BIN && Math.abs(c.hub.y - my) < BIN && this.hubDeg(cx, cy) >= 3) {
            b.rounds.push({ x: c.hub.x, y: c.hub.y, ri: 3.3, ro: 7.6 });
          }
        }
        for (const h of c.hamlets) consider(h);
      }
    }
    return b;
  }

  /** Urban density: ~1 at a settlement centre, 0 at its ragged edge, negative outside. */
  density(x: number, y: number, setts: Sett[]): number {
    let m = -9;
    for (let i = 0; i < setts.length; i++) {
      const s = setts[i];
      const dx = x - s.x;
      const dy = y - s.y;
      const v = 1 - Math.sqrt(dx * dx + dy * dy) / s.r;
      if (v > m) m = v;
    }
    if (m < -3) return m;
    return m + 0.2 * this.pD.n(x / 75, y / 75);
  }

  densityAt(x: number, y: number): number {
    return this.density(x, y, this.bin(Math.floor(x / BIN), Math.floor(y / BIN)).setts);
  }

  /** Settlements within `range` cells of a point, nearest first. */
  settlementsNear(x: number, y: number, range: number): Sett[] {
    const ccx = Math.floor(x / CELL);
    const ccy = Math.floor(y / CELL);
    const out: Sett[] = [];
    for (let cy = ccy - range; cy <= ccy + range; cy++) {
      for (let cx = ccx - range; cx <= ccx + range; cx++) {
        const c = this.cell(cx, cy);
        if (c.hub) out.push(c.hub);
        for (const h of c.hamlets) out.push(h);
      }
    }
    out.sort((p, q) => Math.hypot(p.x - x, p.y - y) - Math.hypot(q.x - x, q.y - y));
    return out;
  }
}
