import { Macro, S, mkSeg } from './macro';
import type { Seg } from './macro';
import { hash2i, rnd } from './noise';

/**
 * STREET LAYER — the "city / town" scale.
 *
 * A single warped, jittered lattice of street nodes covers the whole world.
 * A lattice edge becomes a real street only where both ends sit inside a
 * settlement's density field, so towns grow organic street webs that share one
 * global topology — neighbouring towns, highways and lanes all meet at lattice
 * nodes and therefore always connect.
 *
 * Each lattice quad is a city block, subdivided into plots ("lots") that carry
 * a recipe for a building footprint hugging the plot.
 */

export interface NodeI {
  i: number;
  j: number;
  x: number;
  y: number;
  dens: number;
  land: boolean;
  solid: number;
  deg: number;
}

export interface Lot {
  poly: number[];
  id: number;
  zone: number;
  shape: number; // -1 vacant, 0 plain, 1 L, 2 U, 3 courtyard ring, 4 chamfer, 5 round, 6 plus, 7 Z
  side: number;
  front: number;
  depth: number;
  cx: number;
  cy: number;
  ux: number;
  uy: number;
  hu: number;
  hv: number;
  a: number;
  b: number;
  su: number;
  sv: number;
  ring: number;
  col: number;
}

export interface LocalCtx {
  segs: Seg[];
  bulbs: number[];
}

export interface Quad {
  i: number;
  j: number;
  poly: number[];
  x0: number;
  y0: number;
  x1: number;
  y1: number;
  cx: number;
  cy: number;
  dens: number;
  kind: number; // 0 rural, 1 built, 2 park, 3 plaza, 4 car park
  zone: number; // 0 suburb, 1 inner, 2 centre, 3 industrial
  st: number[]; // street class on each of the 4 sides (-1 = none)
  hedge: number;
  crop: number; // -1 wild, 0..3 crop type
  ux: number;
  uy: number;
  h: number;
  lots: Lot[];
  ctx: LocalCtx | null;
  cvx: boolean; // convex and correctly wound
  safe: number; // -1 unknown, 1 if the whole 3x3 neighbourhood is convex
}

export const ZONE_NAMES = ['Suburb', 'Inner district', 'Centre', 'Industrial'];

export function segDist(ax: number, ay: number, bx: number, by: number, x: number, y: number): number {
  const dx = bx - ax;
  const dy = by - ay;
  const l2 = dx * dx + dy * dy;
  let t = l2 > 0 ? ((x - ax) * dx + (y - ay) * dy) / l2 : 0;
  t = t < 0 ? 0 : t > 1 ? 1 : t;
  const ex = x - ax - t * dx;
  const ey = y - ay - t * dy;
  return Math.sqrt(ex * ex + ey * ey);
}

/** Even-odd point-in-polygon on a flat [x0,y0,x1,y1,...] array. */
export function pip(p: number[], x: number, y: number): boolean {
  let c = false;
  const n = p.length;
  for (let a = 0, b = n - 2; a < n; b = a, a += 2) {
    const ya = p[a + 1];
    const yb = p[b + 1];
    if (ya > y !== yb > y && x < ((p[b] - p[a]) * (y - ya)) / (yb - ya) + p[a]) c = !c;
  }
  return c;
}

export function polyDist(p: number[], x: number, y: number): number {
  let m = 1e9;
  const n = p.length;
  for (let a = 0, b = n - 2; a < n; b = a, a += 2) {
    const d = segDist(p[b], p[b + 1], p[a], p[a + 1], x, y);
    if (d < m) m = d;
  }
  return m;
}

export function forestNoise(m: Macro, x: number, y: number): number {
  return m.pF.n(x / 140, y / 140) + 0.35 * m.pF.n(x / 37 + 11, y / 37 + 11);
}

const OFF = 1 << 20;
const nkey = (i: number, j: number) => (i + OFF) * 2097152 + (j + OFF);
const P = { x: 0, y: 0 };
const DI = [0, 1, -1, 0, 0, 1, -1, 1, -1];
const DJ = [0, 0, 0, 1, -1, 1, 1, -1, -1];
const lerp = (a: number, b: number, t: number) => a + (b - a) * t;
const cross = (a: NodeI, b: NodeI, c: NodeI) => (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);

export class Streets {
  private m: Macro;
  private nodes = new Map<number, NodeI>();
  private baseC = new Map<number, number>();
  private edgeC = new Map<number, number>();
  private segC = new Map<number, Seg>();
  private quads = new Map<number, Quad>();
  private diagC = new Map<number, number>();
  private diagS = new Map<number, Seg>();
  private last: Quad | null = null;

  constructor(m: Macro) {
    this.m = m;
  }

  get cacheSize() {
    return this.nodes.size;
  }

  clear() {
    this.nodes.clear();
    this.baseC.clear();
    this.edgeC.clear();
    this.segC.clear();
    this.quads.clear();
    this.diagC.clear();
    this.diagS.clear();
    this.last = null;
  }

  node(i: number, j: number): NodeI {
    const k = nkey(i, j);
    let n = this.nodes.get(k);
    if (n) return n;
    this.m.nodePos(i, j, P);
    const x = P.x;
    const y = P.y;
    const dens = this.m.densityAt(x, y);
    const land = dens > -0.5 ? this.m.isLand(x, y) : false;
    n = { i, j, x, y, dens, land, solid: -1, deg: -1 };
    this.nodes.set(k, n);
    return n;
  }

  /** Raw edge flags before pruning: 1 = viable, 2 = removal candidate, 4 = arterial. */
  private base(i: number, j: number, dir: number): number {
    const k = nkey(i, j) * 2 + dir;
    const c = this.baseC.get(k);
    if (c !== undefined) return c;
    let f = 0;
    const a = this.node(i, j);
    const b = dir === 0 ? this.node(i + 1, j) : this.node(i, j + 1);
    const md = Math.min(a.dens, b.dens);
    if (a.land && b.land && md > 0.08) {
      let wet = false;
      for (let q = 1; q <= 3 && !wet; q++) {
        const t = q / 4;
        if (this.m.isSea(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)) wet = true;
      }
      if (!wet) {
        const art = dir === 0 ? (j & 3) === 0 : (i & 3) === 0;
        f = 1 | (art ? 4 : 0);
        if (!art) {
          const p = 0.46 - 0.4 * Math.max(0, Math.min(1, (md - 0.1) / 0.5));
          if (rnd(this.m.seed ^ 0xd1, i * 2 + dir, j) < p) f |= 2;
        }
      }
    }
    this.baseC.set(k, f);
    return f;
  }

  /** Count of incident edges that can never be pruned. */
  private solid(n: NodeI): number {
    if (n.solid < 0) {
      let c = 0;
      if ((this.base(n.i, n.j, 0) & 3) === 1) c++;
      if ((this.base(n.i, n.j, 1) & 3) === 1) c++;
      if ((this.base(n.i - 1, n.j, 0) & 3) === 1) c++;
      if ((this.base(n.i, n.j - 1, 1) & 3) === 1) c++;
      n.solid = c;
    }
    return n.solid;
  }

  /**
   * Final street class of lattice edge from (i,j) heading east (dir 0) or
   * south (dir 1): -1 none, 3 avenue, 4 street. A candidate edge is only
   * dropped when both of its ends keep at least two other guaranteed streets,
   * so pruning can never strand a junction.
   */
  edge(i: number, j: number, dir: number): number {
    const k = nkey(i, j) * 2 + dir;
    const c = this.edgeC.get(k);
    if (c !== undefined) return c;
    const f = this.base(i, j, dir);
    let r = -1;
    if (f & 1) {
      if (f & 2) {
        const a = this.node(i, j);
        const b = dir === 0 ? this.node(i + 1, j) : this.node(i, j + 1);
        if (!(this.solid(a) >= 2 && this.solid(b) >= 2)) r = 4;
      } else {
        r = f & 4 ? 3 : 4;
      }
    }
    this.edgeC.set(k, r);
    return r;
  }

  deg(n: NodeI): number {
    if (n.deg < 0) {
      n.deg =
        (this.edge(n.i, n.j, 0) >= 0 ? 1 : 0) +
        (this.edge(n.i, n.j, 1) >= 0 ? 1 : 0) +
        (this.edge(n.i - 1, n.j, 0) >= 0 ? 1 : 0) +
        (this.edge(n.i, n.j - 1, 1) >= 0 ? 1 : 0) +
        (this.diag(n.i, n.j) === 1 ? 1 : 0) +
        (this.diag(n.i - 1, n.j - 1) === 1 ? 1 : 0) +
        (this.diag(n.i - 1, n.j) === 2 ? 1 : 0) +
        (this.diag(n.i, n.j - 1) === 2 ? 1 : 0);
    }
    return n.deg;
  }

  /**
   * Some blocks are cut corner-to-corner by a diagonal street, which breaks up
   * the lattice feel and produces wedge-shaped plots. 0 none, 1 NW-SE, 2 NE-SW.
   * It only exists when all four corners are established street nodes, so it
   * always joins the web at both ends.
   */
  diag(i: number, j: number): number {
    const k = nkey(i, j);
    const c = this.diagC.get(k);
    if (c !== undefined) return c;
    let r = 0;
    const hs = hash2i(this.m.seed ^ 0xd7, i, j);
    if (hs % 100 < 14) {
      const n0 = this.node(i, j);
      const n1 = this.node(i + 1, j);
      const n2 = this.node(i + 1, j + 1);
      const n3 = this.node(i, j + 1);
      if (n0.land && n1.land && n2.land && n3.land && Math.min(n0.dens, n1.dens, n2.dens, n3.dens) > 0.1 &&
        !this.m.isSea((n0.x + n2.x) / 2, (n0.y + n2.y) / 2)) {
        r = (hs >>> 8) & 1 ? 1 : 2;
      }
    }
    this.diagC.set(k, r);
    return r;
  }

  private diagSeg(i: number, j: number, d: number): Seg {
    const k = nkey(i, j);
    let s = this.diagS.get(k);
    if (s) return s;
    const a = d === 1 ? this.node(i, j) : this.node(i + 1, j);
    const b = d === 1 ? this.node(i + 1, j + 1) : this.node(i, j + 1);
    s = mkSeg(a.x, a.y, b.x, b.y, 1.5, 4, k + 0.5, 0);
    s.cwA = 5.2;
    s.cwB = 5.2;
    this.diagS.set(k, s);
    return s;
  }

  private seg(i: number, j: number, dir: number, cls: number): Seg {
    const k = nkey(i, j) * 2 + dir;
    let s = this.segC.get(k);
    if (s) return s;
    const a = this.node(i, j);
    const b = dir === 0 ? this.node(i + 1, j) : this.node(i, j + 1);
    s = mkSeg(a.x, a.y, b.x, b.y, cls === 3 ? 2.2 : 1.5, cls, k + 1, 0);
    // crosswalks appear where a street enters a real junction
    if (this.deg(a) >= 3 || this.m.settAtNode(a.i, a.j)) s.cwA = 3.6;
    if (this.deg(b) >= 3 || this.m.settAtNode(b.i, b.j)) s.cwB = 3.6;
    this.segC.set(k, s);
    return s;
  }

  /** Streets and cul-de-sac bulbs that can touch tiles inside this quad. */
  ctx(q: Quad): LocalCtx {
    if (q.ctx) return q.ctx;
    const segs: Seg[] = [];
    const bulbs: number[] = [];
    for (let j = q.j - 1; j <= q.j + 2; j++) {
      for (let i = q.i - 1; i <= q.i + 2; i++) {
        const n = this.node(i, j);
        if (i <= q.i + 1) {
          const c = this.edge(i, j, 0);
          if (c >= 0) segs.push(this.seg(i, j, 0, c));
        }
        if (j <= q.j + 1) {
          const c = this.edge(i, j, 1);
          if (c >= 0) segs.push(this.seg(i, j, 1, c));
        }
        // A node where exactly one road arrives is a dead end: give it a turning circle.
        const d = this.deg(n);
        if (d === 1 || (d === 0 && n.dens > 0.5)) {
          const s = this.m.settAtNode(i, j);
          if (d + (s ? this.m.arms(s) : 0) === 1) bulbs.push(n.x, n.y);
        }
      }
    }
    for (let j = q.j - 1; j <= q.j + 1; j++) {
      for (let i = q.i - 1; i <= q.i + 1; i++) {
        const d = this.diag(i, j);
        if (d) segs.push(this.diagSeg(i, j, d));
      }
    }
    q.ctx = { segs, bulbs };
    return q.ctx;
  }

  quad(i: number, j: number): Quad {
    const k = nkey(i, j);
    let q = this.quads.get(k);
    if (q) return q;
    const m = this.m;
    const n0 = this.node(i, j);
    const n1 = this.node(i + 1, j);
    const n2 = this.node(i + 1, j + 1);
    const n3 = this.node(i, j + 1);
    const poly = [n0.x, n0.y, n1.x, n1.y, n2.x, n2.y, n3.x, n3.y];
    const cx = (n0.x + n1.x + n2.x + n3.x) / 4;
    const cy = (n0.y + n1.y + n2.y + n3.y) / 4;
    const dens = m.densityAt(cx, cy);
    const st = [this.edge(i, j, 0), this.edge(i + 1, j, 1), this.edge(i, j + 1, 0), this.edge(i, j, 1)];
    const h = hash2i(m.seed ^ 0x71, i, j);
    let ux = n1.x - n0.x;
    let uy = n1.y - n0.y;
    const ul = Math.hypot(ux, uy) || 1;
    ux /= ul;
    uy /= ul;
    q = {
      i, j, poly,
      x0: Math.min(n0.x, n1.x, n2.x, n3.x),
      y0: Math.min(n0.y, n1.y, n2.y, n3.y),
      x1: Math.max(n0.x, n1.x, n2.x, n3.x),
      y1: Math.max(n0.y, n1.y, n2.y, n3.y),
      cx, cy, dens, kind: 0, zone: 0, st, hedge: 0, crop: -1, ux, uy, h, lots: [], ctx: null,
      cvx: cross(n0, n1, n2) > 0 && cross(n1, n2, n3) > 0 && cross(n2, n3, n0) > 0 && cross(n3, n0, n1) > 0,
      safe: -1,
    };
    this.quads.set(k, q);

    if (dens > 0.02) {
      const r1 = (h & 0xffff) / 65536;
      const nSt = (st[0] >= 0 ? 1 : 0) + (st[1] >= 0 ? 1 : 0) + (st[2] >= 0 ? 1 : 0) + (st[3] >= 0 ? 1 : 0);
      const ind = dens > 0.08 && dens < 0.5 && m.pF.n(cx / 150 + 400, cy / 150 + 400) > 0.3;
      q.zone = ind ? 3 : dens > 0.6 ? 2 : dens > 0.3 ? 1 : 0;
      q.kind = 1;
      if (nSt >= 3) {
        if (r1 < 0.07) q.kind = 2;
        else if (r1 < 0.1 && dens > 0.5) q.kind = 3;
        else if (r1 < 0.125 && q.zone >= 1) q.kind = 4;
      }
      if (q.kind === 1) q.lots = this.makeLots(q);
    } else {
      // Countryside: decide once per quad whether it is a field, and what grows there.
      const farm = m.pF.n(cx / 330 + 80, cy / 330 + 80);
      const wood = forestNoise(m, cx, cy);
      if (m.elev(cx, cy) < 0.42 && (dens > -0.9 || farm > 0.1) && !(wood > 0.2 && dens < -0.25)) {
        const c = (h >>> 4) % 100;
        q.crop = c < 30 ? 0 : c < 58 ? 1 : c < 74 ? 2 : 3;
        const es = [[i, j, 0], [i + 1, j, 1], [i, j + 1, 0], [i, j, 1]];
        for (let s = 0; s < 4; s++) {
          if (st[s] < 0 && hash2i(m.seed ^ 0x93, es[s][0] * 2 + es[s][2], es[s][1]) % 100 < 70) q.hedge |= 1 << s;
        }
      }
    }
    return q;
  }

  /**
   * "Ladder" parcelling: the block is cut into one or two rows parallel to the
   * sides that have the most street frontage, then each row is sliced into
   * plots — so every plot touches a street, like a real cadastral map.
   */
  private makeLots(q: Quad): Lot[] {
    const sd = this.m.seed;
    const p = q.poly;
    const st = q.st;
    const h = q.h;
    const o = (st[0] >= 0 ? 1 : 0) + (st[2] >= 0 ? 1 : 0) - (st[1] >= 0 ? 1 : 0) - (st[3] >= 0 ? 1 : 0);
    const rot = o < 0 || (o === 0 && ((h >>> 16) & 1) === 1);
    const id = rot ? [1, 2, 3, 0] : [0, 1, 2, 3];
    const ax = p[id[0] * 2], ay = p[id[0] * 2 + 1];
    const bx = p[id[1] * 2], by = p[id[1] * 2 + 1];
    const cx = p[id[2] * 2], cy = p[id[2] * 2 + 1];
    const dx = p[id[3] * 2], dy = p[id[3] * 2 + 1];
    const z = q.zone;
    const r1 = ((h >>> 8) & 255) / 256;
    const r2 = ((h >>> 20) & 255) / 256;
    let mid: boolean;
    let n: number;
    if (z === 0) { mid = true; n = r1 < 0.7 ? 3 : 2; }
    else if (z === 1) { mid = true; n = r1 < 0.5 ? 3 : 2; }
    else if (z === 2) { mid = r1 < 0.5; n = r2 < 0.55 ? 2 : 1; }
    else { mid = false; n = r2 < 0.5 ? 2 : 1; }
    const f = 0.5 + (r2 - 0.5) * 0.14;
    const m1x = lerp(ax, dx, f), m1y = lerp(ay, dy, f);
    const m2x = lerp(bx, cx, f), m2y = lerp(by, cy, f);
    const rows = mid
      ? [[ax, ay, bx, by, m2x, m2y, m1x, m1y], [m1x, m1y, m2x, m2y, cx, cy, dx, dy]]
      : [[ax, ay, bx, by, cx, cy, dx, dy]];
    const lots: Lot[] = [];
    let li = 0;
    for (const w of rows) {
      let t0 = 0;
      for (let k = 0; k < n; k++) {
        const t1 = k === n - 1 ? 1 : (k + 1) / n + ((rnd(sd ^ 0x73, q.i * 8 + li, q.j) - 0.5) * 0.16) / n;
        const poly = [
          lerp(w[0], w[2], t0), lerp(w[1], w[3], t0),
          lerp(w[0], w[2], t1), lerp(w[1], w[3], t1),
          lerp(w[6], w[4], t1), lerp(w[7], w[5], t1),
          lerp(w[6], w[4], t0), lerp(w[7], w[5], t0),
        ];
        lots.push(this.mkLot(q, poly, li++, w[2] - w[0], w[3] - w[1]));
        t0 = t1;
      }
    }
    return lots;
  }

  private mkLot(q: Quad, poly: number[], li: number, ux: number, uy: number): Lot {
    const hl = hash2i(this.m.seed ^ 0x72, q.i * 16 + li, q.j);
    const ra = (hl & 255) / 256;
    const rb = ((hl >>> 8) & 255) / 256;
    const rc = ((hl >>> 16) & 255) / 256;
    const rd = ((hl >>> 24) & 255) / 256;
    const ul = Math.hypot(ux, uy) || 1;
    ux /= ul;
    uy /= ul;
    const cx = (poly[0] + poly[2] + poly[4] + poly[6]) / 4;
    const cy = (poly[1] + poly[3] + poly[5] + poly[7]) / 4;
    let hu = 0;
    let hv = 0;
    for (let k = 0; k < 8; k += 2) {
      const rx = poly[k] - cx;
      const ry = poly[k + 1] - cy;
      hu = Math.max(hu, Math.abs(rx * ux + ry * uy));
      hv = Math.max(hv, Math.abs(-rx * uy + ry * ux));
    }
    const z = q.zone;
    const sz = Math.min(hu, hv);
    let side: number;
    let front: number;
    let depth: number;
    let shape: number;
    if (z === 0) {
      side = 0.9 + ra * 0.6; front = 1.5 + rb * 1.5; depth = 6 + rc * 3;
      shape = rd < 0.05 ? -1 : rd < 0.42 ? 0 : rd < 0.72 ? 1 : rd < 0.82 ? 6 : rd < 0.92 ? 7 : 4;
    } else if (z === 1) {
      side = ra < 0.5 ? 0 : 0.6; front = rb < 0.6 ? 0 : 1; depth = 9 + rc * 3;
      shape = rd < 0.03 ? -1 : rd < 0.45 ? 0 : rd < 0.65 ? 1 : rd < 0.8 ? 2 : rd < 0.92 ? 3 : 4;
    } else if (z === 2) {
      side = 0; front = rb < 0.75 ? 0 : 0.6; depth = 99;
      shape = rd < 0.3 ? 3 : rd < 0.52 ? 0 : rd < 0.68 ? 1 : rd < 0.8 ? 2 : rd < 0.9 ? 4 : rd < 0.95 ? 5 : 6;
    } else {
      side = 1.5; front = 2 + rb; depth = 99;
      shape = rd < 0.04 ? -1 : rd < 0.55 ? 0 : rd < 0.75 ? 1 : rd < 0.85 ? 7 : rd < 0.92 ? 5 : 2;
    }
    if (shape === 3 && sz < 8.5) shape = 0;
    if (shape > 0 && sz - side < 3) shape = 0;
    const ring = shape === 3 ? 3.2 + ra * 1.6 : shape === 5 ? (sz * 0.82) * (sz * 0.82) : 0;
    return {
      poly, id: (hl | 1) >>> 0, zone: z, shape, side, front, depth, cx, cy, ux, uy, hu, hv,
      a: -0.15 + 0.45 * ra, b: -0.15 + 0.45 * rc,
      su: hl & 0x10 ? 1 : -1, sv: hl & 0x20 ? 1 : -1,
      ring, col: (hl >>> 6) % 6,
    };
  }

  /** The lattice quad (city block / field) containing a world point. */
  locate(x: number, y: number): Quad | null {
    // Fast path: reuse the previous answer, but only where the lattice is provably
    // fold-free so the result can never depend on evaluation order.
    const l = this.last;
    if (l && l.safe !== 0 && x >= l.x0 && x <= l.x1 && y >= l.y0 && y <= l.y1 && pip(l.poly, x, y)) {
      if (l.safe < 0) {
        let ok = true;
        for (let k = 0; k < 9 && ok; k++) ok = this.quad(l.i + DI[k], l.j + DJ[k]).cvx;
        l.safe = ok ? 1 : 0;
      }
      if (l.safe === 1) return l;
    }
    const i0 = Math.floor((x - this.m.warpX(x, y)) / S);
    const j0 = Math.floor((y - this.m.warpY(x, y)) / S);
    for (let k = 0; k < 9; k++) {
      const q = this.quad(i0 + DI[k], j0 + DJ[k]);
      if (x >= q.x0 && x <= q.x1 && y >= q.y0 && y <= q.y1 && pip(q.poly, x, y)) return (this.last = q);
    }
    for (let dj = -2; dj <= 2; dj++) {
      for (let di = -2; di <= 2; di++) {
        if (Math.abs(di) < 2 && Math.abs(dj) < 2) continue;
        const q = this.quad(i0 + di, j0 + dj);
        if (pip(q.poly, x, y)) return (this.last = q);
      }
    }
    return null;
  }
}
