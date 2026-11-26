import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import { MapView, MAX_Z, MIN_Z } from './components/MapView';
import type { MapHandle, View } from './components/MapView';
import { World } from './gen/world';
import type { TileDesc } from './gen/world';
import { strSeed } from './gen/noise';
import { ST_NAMES } from './gen/macro';
import type { Sett } from './gen/macro';
import { TILES, LUT_RGB, css } from './gen/tiles';
import type { Group } from './gen/tiles';

const WORDS = ['meridian', 'harbor', 'cinder', 'willow', 'quartz', 'ember', 'fathom', 'juniper', 'larkspur', 'nimbus', 'orchard', 'pewter', 'saffron', 'thistle', 'umber', 'vesper', 'wren', 'yarrow', 'basalt', 'tallow'];
const GROUPS: Group[] = ['Roads', 'Buildings', 'Civic', 'Farmland', 'Terrain'];
const fmt = (n: number) => Math.round(n).toLocaleString('en-US');
const HOW: [string, string][] = [
  ['Terrain', 'Layered noise gives elevation, lakes, winding rivers and woodland at any coordinate.'],
  ['Settlements', 'Each 448-tile region cell owns one hub — city, town, village or hamlet — plus outlying hamlets, all hashed from the seed.'],
  ['Roads between places', 'Neighbouring hubs are joined by curved highways, main roads and lanes. A tile only consults the cells around it, so the network connects without ever building the world.'],
  ['Street web', 'One warped lattice of street nodes spans the planet. An edge becomes a street where both ends lie inside a settlement; hubs sit on lattice nodes, so highways always land on the web. Dead ends get turning circles, water gets bridges.'],
  ['Plots and buildings', 'Each block is parcelled into plots. A footprint is set back from pavements and plot lines, cut into L, U, courtyard, wedge or round forms, and its boundary tiles become walls.'],
];

function readHash() {
  const p = new URLSearchParams(window.location.hash.slice(1));
  const num = (k: string) => {
    const v = p.get(k);
    return v !== null && v !== '' && Number.isFinite(Number(v)) ? Number(v) : undefined;
  };
  return { s: p.get('s') || undefined, x: num('x'), y: num('y'), z: num('z') };
}

/** Nearest sizeable settlement to a point, preferring cities, then towns. */
function landmark(w: World, x: number, y: number): Sett | undefined {
  const list = w.m.settlementsNear(x, y, 3);
  return list.find((s) => s.type === 4) ?? list.find((s) => s.type === 3) ?? list[0];
}

function niceLength(v: number): number {
  const p = Math.pow(10, Math.floor(Math.log10(v)));
  const f = v / p;
  return (f < 1.5 ? 1 : f < 3.5 ? 2 : f < 7.5 ? 5 : 10) * p;
}

function Card({ children, className = '' }: { children: ReactNode; className?: string }) {
  return (
    <section className={`pointer-events-auto rounded-xl border border-white/10 bg-[#10161a]/95 text-[#ece9e0] shadow-xl shadow-black/40 backdrop-blur-md ${className}`}>
      {children}
    </section>
  );
}

const btn =
  'inline-flex h-9 items-center justify-center rounded-lg border border-white/10 bg-white/5 px-3 text-sm font-medium text-[#ece9e0] transition-colors hover:bg-white/12 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-[#f0b648] active:bg-white/20 disabled:cursor-not-allowed disabled:opacity-40';
const primary =
  'inline-flex h-9 items-center justify-center rounded-lg bg-[#f0b648] px-3 text-sm font-bold text-[#1a1407] transition-colors hover:bg-[#ffc95e] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#ffe2a0] active:bg-[#dba238]';
const field =
  'h-9 min-w-0 rounded-lg border border-white/12 bg-black/35 px-2.5 font-mono text-sm text-[#ece9e0] placeholder:text-[#7d8784] focus:border-[#f0b648] focus:outline-none';
const eyebrow = 'font-mono text-[10.5px] font-medium uppercase tracking-[0.16em] text-[#98a29f]';

export default function App() {
  const boot = useMemo(() => {
    const h = readHash();
    const seed = h.s ?? 'atlas';
    const w = new World(strSeed(seed));
    let v: View;
    if (h.x !== undefined && h.y !== undefined) {
      v = { x: h.x, y: h.y, z: h.z ?? 3.2 };
    } else {
      const s = landmark(w, 0, 0);
      v = { x: s ? Math.round(s.x) : 0, y: s ? Math.round(s.y) : 0, z: 3.2 };
    }
    return { seed, v, wide: window.innerWidth >= 1024, mid: window.innerWidth >= 640 };
  }, []);

  const [seed, setSeed] = useState(boot.seed);
  const [seedText, setSeedText] = useState(boot.seed);
  const [view, setView] = useState<View>(boot.v);
  const [hover, setHover] = useState<TileDesc | null>(null);
  const [pending, setPending] = useState(0);
  const [grid, setGrid] = useState(true);
  const [labels, setLabels] = useState(true);
  const [legendOpen, setLegendOpen] = useState(boot.wide);
  const [placesOpen, setPlacesOpen] = useState(boot.mid);
  const [gx, setGx] = useState('');
  const [gy, setGy] = useState('');
  const [copied, setCopied] = useState(false);
  const [about, setAbout] = useState(false);
  const map = useRef<MapHandle>(null);
  const firstWorld = useRef(true);

  const world = useMemo(() => new World(strSeed(seed)), [seed]);

  // A new seed is a new world: fly to its nearest city so there is something to look at.
  useEffect(() => {
    if (firstWorld.current) {
      firstWorld.current = false;
      return;
    }
    const s = landmark(world, 0, 0);
    map.current?.goTo(s ? Math.round(s.x) : 0, s ? Math.round(s.y) : 0, 3.2);
  }, [world]);

  // Expose the pure lookup for anyone who wants to poke at it from the console.
  useEffect(() => {
    const api = {
      seed,
      tileAt: (x: number, y: number) => world.tileAt(Math.floor(x), Math.floor(y)),
      describe: (x: number, y: number) => world.describe(Math.floor(x), Math.floor(y)),
    };
    (window as unknown as { cadastre: typeof api }).cadastre = api;
  }, [world, seed]);

  // Keep a shareable link in the address bar: same link => same tiles, always.
  useEffect(() => {
    const t = window.setTimeout(() => {
      const h = `#s=${encodeURIComponent(seed)}&x=${Math.round(view.x)}&y=${Math.round(view.y)}&z=${view.z.toFixed(2)}`;
      window.history.replaceState(null, '', h);
    }, 250);
    return () => window.clearTimeout(t);
  }, [seed, view]);

  const bx = Math.round(view.x / 96);
  const by = Math.round(view.y / 96);
  const places = useMemo(
    () => world.m.settlementsNear(bx * 96, by * 96, 2).slice(0, 7),
    [world, bx, by],
  );

  const applySeed = (e: FormEvent) => {
    e.preventDefault();
    const s = seedText.trim() || 'atlas';
    setSeedText(s);
    setSeed(s);
  };
  const randomSeed = () => {
    const s = `${WORDS[Math.floor(Math.random() * WORDS.length)]}-${Math.floor(Math.random() * 900 + 100)}`;
    setSeedText(s);
    setSeed(s);
  };
  const go = (e: FormEvent) => {
    e.preventDefault();
    const x = Number(gx);
    const y = Number(gy);
    if (gx.trim() === '' || gy.trim() === '' || !Number.isFinite(x) || !Number.isFinite(y)) return;
    map.current?.goTo(Math.round(x), Math.round(y), Math.max(view.z, 3));
  };
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(window.location.href);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1400);
    } catch {
      setCopied(false);
    }
  };
  // Panels share limited screen edge; opening one closes whichever it would collide with.
  const narrow = () => window.innerWidth < 640;
  const toggleAbout = () => {
    const n = !about;
    setAbout(n);
    if (n) {
      setPlacesOpen(false);
      if (narrow()) setLegendOpen(false);
    }
  };
  const togglePlaces = () => {
    const n = !placesOpen;
    setPlacesOpen(n);
    if (n) {
      setAbout(false);
      if (narrow()) setLegendOpen(false);
    }
  };
  const toggleLegend = () => {
    const n = !legendOpen;
    setLegendOpen(n);
    if (n && narrow()) {
      setAbout(false);
      setPlacesOpen(false);
    }
  };
  const onView = useCallback((v: View) => setView(v), []);
  const onHover = useCallback((d: TileDesc | null) => setHover(d), []);
  const onBusy = useCallback((n: number) => setPending(n), []);

  const barTiles = niceLength(110 / view.z);
  const swatch = hover ? css(LUT_RGB[hover.tile * 8 + hover.variant]) : 'transparent';

  return (
    <div className="relative h-full w-full overflow-hidden bg-[#12171a] font-sans text-[#ece9e0]">
      <MapView ref={map} world={world} initial={boot.v} grid={grid} labels={labels} onView={onView} onHover={onHover} onBusy={onBusy} />

      {/* ── top row: identity + seed · legend ── */}
      <div className="pointer-events-none absolute inset-x-2.5 top-2.5 flex flex-col items-stretch gap-2.5 sm:inset-x-3 sm:top-3 sm:flex-row sm:items-start sm:justify-between">
        <Card className="w-full p-3 sm:w-[21rem]">
          <div className="flex items-baseline justify-between gap-3">
            <h1 className="text-lg font-bold leading-none tracking-tight">
              Cadastre<span className="text-[#f0b648]">.</span>
            </h1>
            <p className={eyebrow}>infinite procedural atlas</p>
          </div>
          <form onSubmit={applySeed} className="mt-3 flex gap-2">
            <label className="sr-only" htmlFor="seed">World seed</label>
            <input id="seed" className={`${field} flex-1`} value={seedText} onChange={(e) => setSeedText(e.target.value)} spellCheck={false} autoComplete="off" placeholder="seed" />
            <button type="submit" className={primary}>Generate</button>
            <button type="button" onClick={randomSeed} className={btn} aria-label="Random seed" title="Random seed">
              <svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <path d="M1.5 4.5h2.2c1.3 0 2.4.7 3 1.8l1.6 3.4c.6 1.1 1.7 1.8 3 1.8h3.2M12.5 9.5l2 2-2 2M1.5 11.5h2.2c.9 0 1.7-.3 2.3-.9M14.5 4.5h-3.200c-.9 0-1.700.3-2.300.9M12.500 2.500l2 2-2 2" />
              </svg>
            </button>
          </form>
          <p className="mt-2.5 hidden text-[12.5px] leading-snug text-[#a9b2af] sm:block">
            Nothing is stored. Every tile is computed as a pure function of{' '}
            <code className="rounded bg-white/8 px-1 py-px font-mono text-[11.5px] text-[#ece9e0]">(seed, x, y)</code> — roads, plots and walls included.
          </p>
          <button
            onClick={toggleAbout}
            aria-expanded={about}
            className="mt-2 flex w-full items-center justify-between rounded-md py-1 text-left text-[12.5px] font-medium text-[#f0b648] hover:text-[#ffd27a] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#f0b648]"
          >
            How the world is resolved
            <span className="font-mono text-xs" aria-hidden="true">{about ? '−' : '+'}</span>
          </button>
          {about && (
            <div className="thin-scroll mt-1 max-h-[38vh] overflow-y-auto pr-1 text-[12.5px] leading-snug text-[#c9cec9]">
              <ol className="space-y-1.5">
                {HOW.map(([t, d], i) => (
                  <li key={t} className="flex gap-2">
                    <span className="mt-px font-mono text-[11px] text-[#f0b648]">{i + 1}</span>
                    <span>
                      <strong className="font-bold text-[#ece9e0]">{t}.</strong> {d}
                    </span>
                  </li>
                ))}
              </ol>
              <p className="mt-2 border-t border-white/10 pt-2 text-[#a9b2af]">
                Drag to pan, scroll or pinch to zoom, WASD / arrows to move. In the console, try{' '}
                <code className="rounded bg-white/8 px-1 py-px font-mono text-[11.5px] text-[#ece9e0]">cadastre.describe(x, y)</code>.
              </p>
            </div>
          )}
        </Card>

        {legendOpen && (
          <Card className="w-full sm:w-64">
            <div className="flex items-center justify-between px-3 pt-2.5">
              <h2 className={eyebrow}>Tile legend</h2>
              <button onClick={() => setLegendOpen(false)} className="rounded px-1.5 py-0.5 font-mono text-xs text-[#a9b2af] hover:bg-white/10 hover:text-white focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#f0b648]" aria-label="Hide legend">
                hide
              </button>
            </div>
            <div className="thin-scroll max-h-[34vh] overflow-y-auto px-3 pb-3 pt-1 sm:max-h-[calc(100vh-13rem)]">
              {GROUPS.map((g) => (
                <div key={g} className="mt-2">
                  <h3 className="text-[12px] font-bold text-[#f0b648]">{g}</h3>
                  <ul className="mt-1 grid grid-cols-2 gap-x-3 gap-y-1 sm:grid-cols-1">
                    {TILES.filter((t) => t.group === g && t.legend).map((t) => (
                      <li key={t.id} className="flex items-center gap-2 text-[12.5px] leading-tight text-[#d9d6cd]">
                        <span className="h-3.5 w-3.5 shrink-0 rounded-[3px] ring-1 ring-white/25" style={{ background: css(LUT_RGB[t.id * 8]) }} />
                        <span className="truncate">{t.name}</span>
                      </li>
                    ))}
                  </ul>
                </div>
              ))}
            </div>
          </Card>
        )}
      </div>

      {/* ── bottom row: places + inspector · controls ── */}
      <div className="pointer-events-none absolute inset-x-2.5 bottom-2.5 flex flex-col-reverse items-stretch gap-2.5 sm:inset-x-3 sm:bottom-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="flex w-full flex-col gap-2.5 sm:w-[21rem]">
          {placesOpen && (
            <Card className="p-3">
              <div className="flex items-center justify-between">
                <h2 className={eyebrow}>Nearby settlements</h2>
                <button onClick={() => setPlacesOpen(false)} className="rounded px-1.5 py-0.5 font-mono text-xs text-[#a9b2af] hover:bg-white/10 hover:text-white focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#f0b648]" aria-label="Hide settlements">
                  hide
                </button>
              </div>
              <ul className="thin-scroll mt-1.5 max-h-[22vh] overflow-y-auto sm:max-h-[32vh]">
                {places.map((s) => (
                  <li key={s.id}>
                    <button
                      onClick={() => map.current?.goTo(Math.round(s.x), Math.round(s.y), s.type === 4 ? 2.6 : s.type === 3 ? 3.6 : 5)}
                      className="flex w-full items-center justify-between gap-2 rounded-md px-1.5 py-1 text-left text-[13px] hover:bg-white/8 focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#f0b648]"
                    >
                      <span className="truncate font-medium">{s.name}</span>
                      <span className="shrink-0 font-mono text-[11px] text-[#a9b2af]">
                        <span className={s.type >= 3 ? 'text-[#f0b648]' : ''}>{ST_NAMES[s.type]}</span> · {fmt(Math.hypot(s.x - view.x, s.y - view.y))}t
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
              <form onSubmit={go} className="mt-2 flex gap-2 border-t border-white/10 pt-2.5">
                <label className="sr-only" htmlFor="gx">Go to x</label>
                <input id="gx" className={`${field} w-0 flex-1`} inputMode="numeric" placeholder="x" value={gx} onChange={(e) => setGx(e.target.value)} />
                <label className="sr-only" htmlFor="gy">Go to y</label>
                <input id="gy" className={`${field} w-0 flex-1`} inputMode="numeric" placeholder="y" value={gy} onChange={(e) => setGy(e.target.value)} />
                <button type="submit" className={btn}>Go to</button>
              </form>
            </Card>
          )}

          <Card className="p-3" >
            <div className="flex items-center justify-between gap-2">
              <h2 className={eyebrow}>tile = f(seed, x, y)</h2>
              <p className="font-mono text-[11px] text-[#a9b2af]">{hover ? `id ${hover.tile}` : 'hover the map'}</p>
            </div>
            <div className="mt-2 flex min-h-[3.25rem] items-center gap-3">
              <span className="h-11 w-11 shrink-0 rounded-lg ring-1 ring-white/25" style={{ background: swatch }} aria-hidden="true" />
              <div className="min-w-0 flex-1">
                <p className="truncate text-[15px] font-bold leading-tight">{hover ? hover.name : '—'}</p>
                <p className="mt-0.5 font-mono text-[12.5px] text-[#d9d6cd]">
                  {hover ? (
                    <>
                      x <span className="text-[#f0b648]">{fmt(hover.x)}</span> · y <span className="text-[#f0b648]">{fmt(hover.y)}</span>
                    </>
                  ) : (
                    <>centre {fmt(view.x)}, {fmt(view.y)}</>
                  )}
                </p>
              </div>
            </div>
            <p className="mt-1.5 min-h-[2.1rem] text-[12.5px] leading-snug text-[#a9b2af]">
              {hover ? (
                <>
                  {[hover.group, ...hover.notes].join(' · ')}
                  {hover.sett && (
                    <>
                      <br />
                      <span className="text-[#d9d6cd]">{hover.sett.name}</span> ({ST_NAMES[hover.sett.type].toLowerCase()}), {fmt(hover.settDist)} tiles from its centre
                    </>
                  )}
                </>
              ) : (
                'Point at any tile to see exactly what the generator resolves there.'
              )}
            </p>
          </Card>
        </div>

        <div className="flex flex-col items-stretch gap-2 sm:items-end">
          <div className="pointer-events-none hidden items-end gap-2 self-end sm:flex" aria-hidden="true">
            <span className="rounded bg-[#10161a]/90 px-1.5 py-0.5 font-mono text-[11px] text-[#ece9e0]">{fmt(barTiles)} tiles</span>
            <span className="mb-1 block h-2 rounded-sm border-x-2 border-b-2 border-[#10161a] bg-[#ece9e0]/90" style={{ width: Math.max(8, barTiles * view.z) }} />
          </div>
          <Card className="flex flex-wrap items-center gap-1.5 p-1.5">
            <button className={`${btn} w-9 px-0 text-lg`} onClick={() => map.current?.zoomBy(1 / 1.6)} disabled={view.z <= MIN_Z * 1.01} aria-label="Zoom out">−</button>
            <span className="w-[4.6rem] text-center font-mono text-[12px] text-[#d9d6cd]" title="Pixels per tile">
              {view.z >= 1 ? view.z.toFixed(1) : view.z.toFixed(2)} px/t
              <span className={`ml-1 inline-block h-1.5 w-1.5 rounded-full align-middle ${pending > 0 ? 'animate-pulse bg-[#f0b648]' : 'bg-[#5fbf7a]'}`} title={pending > 0 ? `Generating ${pending} chunks` : 'Up to date'} />
            </span>
            <button className={`${btn} w-9 px-0 text-lg`} onClick={() => map.current?.zoomBy(1.6)} disabled={view.z >= MAX_Z * 0.99} aria-label="Zoom in">+</button>
            <span className="mx-0.5 h-6 w-px bg-white/12" aria-hidden="true" />
            <button className={`${btn} ${grid ? 'border-[#f0b648]/70 text-[#f0b648]' : ''}`} onClick={() => setGrid((v) => !v)} aria-pressed={grid} title="Tile grid (visible when zoomed in)">Grid</button>
            <button className={`${btn} ${labels ? 'border-[#f0b648]/70 text-[#f0b648]' : ''}`} onClick={() => setLabels((v) => !v)} aria-pressed={labels}>Names</button>
            <button className={`${btn} ${placesOpen ? 'border-[#f0b648]/70 text-[#f0b648]' : ''}`} onClick={togglePlaces} aria-pressed={placesOpen}>Places</button>
            <button className={`${btn} ${legendOpen ? 'border-[#f0b648]/70 text-[#f0b648]' : ''}`} onClick={toggleLegend} aria-pressed={legendOpen}>Legend</button>
            <button className={btn} onClick={copy} title="Copy a link to this exact seed and location">{copied ? 'Copied' : 'Link'}</button>
          </Card>
        </div>
      </div>
    </div>
  );
}
