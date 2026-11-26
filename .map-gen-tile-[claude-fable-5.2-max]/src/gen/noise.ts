// Deterministic primitives. Everything in the world is derived from these,
// so the same (seed, x, y) always produces the same answer.

/** 32-bit integer hash of (seed, x, y). */
export function hash2i(seed: number, x: number, y: number): number {
  let h = seed | 0;
  h = Math.imul(h ^ (x | 0), 0x9e3779b1);
  h ^= h >>> 15;
  h = Math.imul(h ^ (y | 0), 0x85ebca6b);
  h ^= h >>> 13;
  h = Math.imul(h, 0xc2b2ae35);
  h ^= h >>> 16;
  return h >>> 0;
}

/** Uniform float in [0, 1) from (seed, x, y). */
export function rnd(seed: number, x: number, y: number): number {
  return hash2i(seed, x, y) / 4294967296;
}

/** FNV-1a string hash, used to turn a text seed into a number. */
export function strSeed(str: string): number {
  let h = 2166136261;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return h >>> 0;
}

const GX = [1, -1, 1, -1, 1, -1, 0, 0];
const GY = [1, 1, -1, -1, 0, 0, 1, -1];

/** Classic 2D gradient noise with a seeded permutation table. */
export class Perlin {
  private p = new Uint8Array(512);

  constructor(seed: number) {
    const t = new Uint8Array(256);
    for (let i = 0; i < 256; i++) t[i] = i;
    let s = seed >>> 0;
    for (let i = 255; i > 0; i--) {
      s = (Math.imul(s, 1664525) + 1013904223) >>> 0;
      const j = (s >>> 8) % (i + 1);
      const tmp = t[i];
      t[i] = t[j];
      t[j] = tmp;
    }
    for (let i = 0; i < 512; i++) this.p[i] = t[i & 255];
  }

  /** Roughly in [-1, 1]. */
  n(x: number, y: number): number {
    const xf = Math.floor(x);
    const yf = Math.floor(y);
    const X = xf & 255;
    const Y = yf & 255;
    const fx = x - xf;
    const fy = y - yf;
    const u = fx * fx * fx * (fx * (fx * 6 - 15) + 10);
    const v = fy * fy * fy * (fy * (fy * 6 - 15) + 10);
    const p = this.p;
    const a = p[p[X] + Y] & 7;
    const b = p[p[X + 1] + Y] & 7;
    const c = p[p[X] + Y + 1] & 7;
    const d = p[p[X + 1] + Y + 1] & 7;
    const n00 = GX[a] * fx + GY[a] * fy;
    const n10 = GX[b] * (fx - 1) + GY[b] * fy;
    const n01 = GX[c] * fx + GY[c] * (fy - 1);
    const n11 = GX[d] * (fx - 1) + GY[d] * (fy - 1);
    const nx0 = n00 + u * (n10 - n00);
    const nx1 = n01 + u * (n11 - n01);
    return nx0 + v * (nx1 - nx0);
  }

  fbm(x: number, y: number, oct: number): number {
    let a = 1;
    let f = 1;
    let s = 0;
    let norm = 0;
    for (let i = 0; i < oct; i++) {
      s += a * this.n(x * f + i * 37.13, y * f + i * 91.71);
      norm += a;
      a *= 0.5;
      f *= 2;
    }
    return s / norm;
  }
}
