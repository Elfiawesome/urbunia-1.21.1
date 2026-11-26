import { forwardRef, useEffect, useImperativeHandle, useRef } from 'react';
import type { World, TileDesc } from '../gen/world';
import { LUT } from '../gen/tiles';
import { CELL } from '../gen/macro';
import type { Sett } from '../gen/macro';

export interface View {
  x: number;
  y: number;
  z: number; // CSS pixels per tile
}

export interface MapHandle {
  goTo(x: number, y: number, z?: number): void;
  zoomBy(f: number): void;
}

interface Props {
  world: World;
  initial: View;
  grid: boolean;
  labels: boolean;
  onView(v: View): void;
  onHover(d: TileDesc | null): void;
  onBusy(pending: number): void;
}

export const MIN_Z = 0.06;
export const MAX_Z = 48;
const N = 64; // samples per chunk side
const clampZ = (z: number) => Math.max(MIN_Z, Math.min(MAX_Z, z));

/** Sample spacing (in tiles) for a zoom level: keeps each sample >= 1.5 px. */
function stepFor(z: number): number {
  let s = 1;
  while (s < 32 && z * s < 1.5) s *= 2;
  return s;
}

interface Job {
  key: string;
  step: number;
  cx: number;
  cy: number;
  d: number;
}

export const MapView = forwardRef<MapHandle, Props>(function MapView(
  { world, initial, grid, labels, onView, onHover, onBusy },
  ref,
) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const view = useRef<View>({ ...initial });
  const opts = useRef({ grid, labels });
  const cbs = useRef({ onView, onHover, onBusy });
  const markDirty = useRef<() => void>(() => {});

  useEffect(() => {
    cbs.current = { onView, onHover, onBusy };
  });

  useEffect(() => {
    opts.current = { grid, labels };
    markDirty.current();
  }, [grid, labels]);

  useImperativeHandle(
    ref,
    () => ({
      goTo(x, y, z) {
        view.current.x = x;
        view.current.y = y;
        if (z) view.current.z = clampZ(z);
        markDirty.current();
      },
      zoomBy(f) {
        view.current.z = clampZ(view.current.z * f);
        markDirty.current();
      },
    }),
    [],
  );

  useEffect(() => {
    const canvas = canvasRef.current!;
    const ctx = canvas.getContext('2d', { alpha: false })!;
    const cache = new Map<string, HTMLCanvasElement>();
    const bufT = new Uint8Array(N * N);
    const bufV = new Uint8Array(N * N);
    let queue: Job[] = [];
    let dirty = true;
    let raf = 0;
    let dpr = 1;
    let hoverPx: { x: number; y: number } | null = null;
    let hoverTile: { x: number; y: number } | null = null;
    let hoverDirty = false;
    let lastView = '';
    let lastPending = -1;
    let frames = 0;

    markDirty.current = () => {
      dirty = true;
    };

    const build = (step: number, cx: number, cy: number): HTMLCanvasElement => {
      world.sample(cx * N * step, cy * N * step, step, N, bufT, bufV);
      const cv = document.createElement('canvas');
      cv.width = N;
      cv.height = N;
      const c2 = cv.getContext('2d')!;
      const img = c2.createImageData(N, N);
      const px = new Uint32Array(img.data.buffer);
      for (let k = 0; k < N * N; k++) px[k] = LUT[bufT[k] * 8 + bufV[k]];
      c2.putImageData(img, 0, 0);
      return cv;
    };

    const resize = () => {
      dpr = Math.min(window.devicePixelRatio || 1, 2);
      const r = canvas.getBoundingClientRect();
      const w = Math.max(1, Math.round(r.width * dpr));
      const h = Math.max(1, Math.round(r.height * dpr));
      if (canvas.width !== w || canvas.height !== h) {
        canvas.width = w;
        canvas.height = h;
      }
      dirty = true;
    };

    const boxes: number[] = [];
    const label = (s: Sett, sx: number, sy: number) => {
      const size = (s.type === 4 ? 15 : s.type === 3 ? 13 : s.type === 2 ? 11.5 : 10.5) * dpr;
      const text = s.type === 4 ? s.name.toUpperCase() : s.name;
      ctx.font = `${s.type >= 3 ? 700 : 500} ${size}px "Space Grotesk", system-ui, sans-serif`;
      const tw = ctx.measureText(text).width / 2 + 5 * dpr;
      const x0 = sx - tw;
      const x1 = sx + tw;
      const y0 = sy - size - 3 * dpr;
      const y1 = sy + 3 * dpr;
      for (let k = 0; k < boxes.length; k += 4) {
        if (x0 < boxes[k + 2] && x1 > boxes[k] && y0 < boxes[k + 3] && y1 > boxes[k + 1]) return; // would overlap
      }
      boxes.push(x0, y0, x1, y1);
      ctx.lineWidth = 3.5 * dpr;
      ctx.strokeStyle = 'rgba(14,18,20,0.88)';
      ctx.fillStyle = s.type >= 3 ? '#fff4d6' : '#f1efe8';
      ctx.strokeText(text, sx, sy);
      ctx.fillText(text, sx, sy);
    };

    const draw = () => {
      const v = view.current;
      const W = canvas.width;
      const H = canvas.height;
      const z = v.z * dpr;
      const left = v.x - W / 2 / z;
      const top = v.y - H / 2 / z;
      const step = stepFor(v.z);
      ctx.imageSmoothingEnabled = false;
      ctx.fillStyle = '#1a2124';
      ctx.fillRect(0, 0, W, H);
      queue = [];

      // Draw coarse cached levels first as placeholders, then the target level on top.
      for (let s = 32; s >= step; s >>= 1) {
        const span = N * s;
        const c0x = Math.floor(left / span);
        const c1x = Math.floor((left + W / z) / span);
        const c0y = Math.floor(top / span);
        const c1y = Math.floor((top + H / z) / span);
        for (let cy = c0y; cy <= c1y; cy++) {
          for (let cx = c0x; cx <= c1x; cx++) {
            const key = s + '|' + cx + '|' + cy;
            const c = cache.get(key);
            if (!c) {
              if (s === step) {
                const mx = (cx + 0.5) * span - v.x;
                const my = (cy + 0.5) * span - v.y;
                queue.push({ key, step: s, cx, cy, d: mx * mx + my * my });
              }
              continue;
            }
            if (s === step) {
              cache.delete(key); // refresh LRU position
              cache.set(key, c);
            }
            const x0 = Math.round((cx * span - left) * z);
            const y0 = Math.round((cy * span - top) * z);
            const x1 = Math.round(((cx + 1) * span - left) * z);
            const y1 = Math.round(((cy + 1) * span - top) * z);
            ctx.drawImage(c, x0, y0, x1 - x0, y1 - y0);
          }
        }
      }
      queue.sort((a, b) => b.d - a.d); // nearest last => pop() first

      if (opts.current.grid && z >= 9) {
        ctx.strokeStyle = z >= 18 ? 'rgba(10,14,16,0.2)' : 'rgba(10,14,16,0.12)';
        ctx.lineWidth = 1;
        ctx.beginPath();
        for (let x = Math.ceil(left); x <= left + W / z; x++) {
          const sx = Math.round((x - left) * z) + 0.5;
          ctx.moveTo(sx, 0);
          ctx.lineTo(sx, H);
        }
        for (let y = Math.ceil(top); y <= top + H / z; y++) {
          const sy = Math.round((y - top) * z) + 0.5;
          ctx.moveTo(0, sy);
          ctx.lineTo(W, sy);
        }
        ctx.stroke();
      }

      if (hoverTile && z >= 3) {
        const x0 = Math.round((hoverTile.x - left) * z);
        const y0 = Math.round((hoverTile.y - top) * z);
        const sz = Math.max(3, Math.round(z));
        ctx.lineWidth = Math.max(1.5, dpr * 1.5);
        ctx.strokeStyle = 'rgba(15,18,20,0.9)';
        ctx.strokeRect(x0 - 1.5, y0 - 1.5, sz + 3, sz + 3);
        ctx.strokeStyle = '#ffd166';
        ctx.strokeRect(x0 - 0.5, y0 - 0.5, sz + 1, sz + 1);
      }

      if (opts.current.labels) {
        const minType = v.z < 0.1 ? 4 : v.z < 0.3 ? 3 : v.z < 0.9 ? 2 : 1;
        ctx.textAlign = 'center';
        ctx.textBaseline = 'bottom';
        ctx.lineJoin = 'round';
        const c0x = Math.floor(left / CELL) - 1;
        const c1x = Math.floor((left + W / z) / CELL) + 1;
        const c0y = Math.floor(top / CELL) - 1;
        const c1y = Math.floor((top + H / z) / CELL) + 1;
        const cand: Sett[] = [];
        for (let cy = c0y; cy <= c1y; cy++) {
          for (let cx = c0x; cx <= c1x; cx++) {
            const c = world.m.cell(cx, cy);
            if (c.hub && c.hub.type >= minType) cand.push(c.hub);
            if (minType === 1) for (const hm of c.hamlets) cand.push(hm);
          }
        }
        cand.sort((p, q) => q.type - p.type || p.id - q.id);
        boxes.length = 0;
        for (const st of cand) {
          const sx = (st.x - left) * z;
          const sy = (st.y - top) * z - (st.type >= 2 ? 10 : 8) * dpr;
          if (sx > -120 && sx < W + 120 && sy > -10 && sy < H + 40) label(st, sx, sy);
        }
      }
    };

    const tick = () => {
      raf = requestAnimationFrame(tick);
      frames++;
      if (hoverDirty) {
        hoverDirty = false;
        if (hoverPx) {
          const v = view.current;
          const r = canvas.getBoundingClientRect();
          const tx = Math.floor(v.x + (hoverPx.x - r.width / 2) / v.z);
          const ty = Math.floor(v.y + (hoverPx.y - r.height / 2) / v.z);
          if (!hoverTile || hoverTile.x !== tx || hoverTile.y !== ty) {
            hoverTile = { x: tx, y: ty };
            cbs.current.onHover(world.describe(tx, ty));
            dirty = true;
          }
        } else if (hoverTile) {
          hoverTile = null;
          cbs.current.onHover(null);
          dirty = true;
        }
      }
      if (!dirty && queue.length === 0) return;

      const t0 = performance.now();
      let made = 0;
      while (queue.length && performance.now() - t0 < 9) {
        const j = queue.pop()!;
        if (!cache.has(j.key)) {
          cache.set(j.key, build(j.step, j.cx, j.cy));
          made++;
        }
      }
      if (cache.size > 1500) {
        let drop = cache.size - 1250;
        for (const k of cache.keys()) {
          if (drop-- <= 0) break;
          cache.delete(k);
        }
      }
      if ((frames & 63) === 0) world.trim();

      if (dirty || made) {
        dirty = false;
        draw();
        const v = view.current;
        const sig = v.x.toFixed(2) + ',' + v.y.toFixed(2) + ',' + v.z.toFixed(4);
        if (sig !== lastView) {
          lastView = sig;
          cbs.current.onView({ ...v });
        }
      }
      if (queue.length !== lastPending) {
        lastPending = queue.length;
        cbs.current.onBusy(lastPending);
      }
    };

    // ---- input ---------------------------------------------------------------
    const pts = new Map<number, { x: number; y: number }>();
    let pinch = 0;
    const local = (e: PointerEvent | WheelEvent) => {
      const r = canvas.getBoundingClientRect();
      return { x: e.clientX - r.left, y: e.clientY - r.top, w: r.width, h: r.height };
    };
    const zoomAt = (px: number, py: number, w: number, h: number, f: number) => {
      const v = view.current;
      const nz = clampZ(v.z * f);
      const wx = v.x + (px - w / 2) / v.z;
      const wy = v.y + (py - h / 2) / v.z;
      v.z = nz;
      v.x = wx - (px - w / 2) / nz;
      v.y = wy - (py - h / 2) / nz;
      dirty = true;
      hoverDirty = true;
    };
    const down = (e: PointerEvent) => {
      canvas.setPointerCapture(e.pointerId);
      pts.set(e.pointerId, { x: e.clientX, y: e.clientY });
      if (pts.size === 2) {
        const [a, b] = [...pts.values()];
        pinch = Math.hypot(a.x - b.x, a.y - b.y);
      }
      canvas.style.cursor = 'grabbing';
    };
    const move = (e: PointerEvent) => {
      const p = pts.get(e.pointerId);
      const l = local(e);
      if (p) {
        const v = view.current;
        if (pts.size === 1) {
          v.x -= (e.clientX - p.x) / v.z;
          v.y -= (e.clientY - p.y) / v.z;
          dirty = true;
        }
        p.x = e.clientX;
        p.y = e.clientY;
        if (pts.size === 2) {
          const [a, b] = [...pts.values()];
          const d = Math.hypot(a.x - b.x, a.y - b.y);
          const r = canvas.getBoundingClientRect();
          if (pinch > 0 && d > 0) zoomAt((a.x + b.x) / 2 - r.left, (a.y + b.y) / 2 - r.top, r.width, r.height, d / pinch);
          pinch = d;
        }
      }
      hoverPx = { x: l.x, y: l.y };
      hoverDirty = true;
    };
    const up = (e: PointerEvent) => {
      pts.delete(e.pointerId);
      pinch = 0;
      if (pts.size === 0) canvas.style.cursor = 'crosshair';
    };
    const leave = (e: PointerEvent) => {
      // keep the last inspected tile on touch devices, where there is no hover
      if (pts.size === 0 && e.pointerType === 'mouse') {
        hoverPx = null;
        hoverDirty = true;
      }
    };
    const wheel = (e: WheelEvent) => {
      e.preventDefault();
      const l = local(e);
      const dy = e.deltaMode === 1 ? e.deltaY * 32 : e.deltaY;
      zoomAt(l.x, l.y, l.w, l.h, Math.exp(-dy * 0.0016));
    };
    const key = (e: KeyboardEvent) => {
      const t = e.target as HTMLElement | null;
      if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA')) return;
      const v = view.current;
      const pan = 90 / v.z;
      const k = e.key.toLowerCase();
      if (k === 'arrowleft' || k === 'a') v.x -= pan;
      else if (k === 'arrowright' || k === 'd') v.x += pan;
      else if (k === 'arrowup' || k === 'w') v.y -= pan;
      else if (k === 'arrowdown' || k === 's') v.y += pan;
      else if (k === '+' || k === '=') v.z = clampZ(v.z * 1.4);
      else if (k === '-' || k === '_') v.z = clampZ(v.z / 1.4);
      else return;
      e.preventDefault();
      dirty = true;
    };

    canvas.addEventListener('pointerdown', down);
    canvas.addEventListener('pointermove', move);
    canvas.addEventListener('pointerup', up);
    canvas.addEventListener('pointercancel', up);
    canvas.addEventListener('pointerleave', leave);
    canvas.addEventListener('wheel', wheel, { passive: false });
    window.addEventListener('keydown', key);
    const ro = new ResizeObserver(resize);
    ro.observe(canvas);
    resize();
    raf = requestAnimationFrame(tick);

    return () => {
      cancelAnimationFrame(raf);
      ro.disconnect();
      canvas.removeEventListener('pointerdown', down);
      canvas.removeEventListener('pointermove', move);
      canvas.removeEventListener('pointerup', up);
      canvas.removeEventListener('pointercancel', up);
      canvas.removeEventListener('pointerleave', leave);
      canvas.removeEventListener('wheel', wheel);
      window.removeEventListener('keydown', key);
      markDirty.current = () => {};
    };
  }, [world]);

  return (
    <canvas
      ref={canvasRef}
      className="absolute inset-0 h-full w-full touch-none select-none"
      style={{ cursor: 'crosshair' }}
      aria-label="Procedurally generated tile map. Drag to pan, scroll to zoom."
    />
  );
});
