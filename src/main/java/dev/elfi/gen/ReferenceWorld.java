package dev.elfi.gen;

import java.util.List;

public final class ReferenceWorld {
    public final int seed;
    public final Macro m;
    public final Streets st;

    private int[] sT = new int[0];
    private int[] sV = new int[0];
    private int[] sG = new int[0];
    private int[] sGV = new int[0];
    private int[] sE = new int[0];
    private int[] sB = new int[0];

    private final Scan R = new Scan();
    private Streets.Quad lastQuad;
    private boolean lastSafe;
    private int oT;
    private int oV;
    private int oB;
    private int oG;
    private int oGV;

    public ReferenceWorld(int seed) {
        this(seed, new Macro(seed), null);
    }

    public ReferenceWorld(int seed, Macro m, Streets st) {
        this.seed = seed;
        this.m = m;
        this.st = st != null ? st : new Streets(m);
    }

    public void trim() {
        if (st.cacheSize() > 350000 || m.cacheSize() > 60000) {
            st.clear();
            m.clear();
        }
    }

    public Tile tileAt(double x, double y) {
        int[] t = new int[1];
        int[] v = new int[1];
        sample(x, y, 1, 1, t, v);
        return new Tile(t[0], v[0]);
    }

    private Streets.Quad locate(double x, double y) {
        Streets.Quad last = lastQuad;
        if (last != null && x >= last.x0 && x <= last.x1 && y >= last.y0 && y <= last.y1
                && Streets.pip(last.poly, x, y)) {
            if (lastSafe) {
                return last;
            }
            boolean safe = true;
            for (int dj = -1; dj <= 1 && safe; dj++) {
                for (int di = -1; di <= 1 && safe; di++) {
                    safe = st.quad(last.i + di, last.j + dj).cvx;
                }
            }
            if (safe) {
                lastSafe = true;
                return last;
            }
        }
        lastQuad = st.locate(x, y);
        lastSafe = false;
        return lastQuad;
    }

    public RoadHit roadAt(double x, double y) {
        Macro.Bin bin = m.bin((int) Math.floor(x / Macro.BIN), (int) Math.floor(y / Macro.BIN));
        R.edge = 99;
        R.cls = 9;
        R.seg = null;
        R.d = 0;
        R.t = 0;
        R.id = 0;
        R.multi = false;
        R.nCls = 9;
        R.nearSeg = null;
        R.nearT = 0;
        R.nearD = 0;

        if (!bin.segs.isEmpty()) {
            scan(bin.segs, x, y, 0);
        }
        for (Macro.Round r : bin.rounds) {
            double d = Math.hypot(x - r.x, y - r.y);
            if (d < r.ri) {
                return new RoadHit(9, null, 0, d, 1, null, 0, 0, false, null, null);
            }
            double ee = d - r.ro;
            if (ee < R.edge) {
                R.edge = ee;
                R.nCls = 1;
                R.nearSeg = null;
            }
            if (ee < 0) {
                R.multi = true;
                if (R.cls > 1) {
                    R.cls = 1;
                    R.seg = null;
                }
            }
        }

        Streets.Quad q = locate(x, y);
        if (q != null) {
            Streets.LocalCtx c = st.ctx(q);
            if (!c.segs.isEmpty()) {
                scan(c.segs, x, y, 0);
            }
            for (int i = 0; i < c.bulbs.length; i += 2) {
                double ee = Math.hypot(x - c.bulbs[i], y - c.bulbs[i + 1]) - 3.1;
                if (ee < R.edge) {
                    R.edge = ee;
                    R.nCls = 4;
                    R.nearSeg = null;
                }
                if (ee < 0 && R.cls > 4) {
                    R.cls = 4;
                    R.seg = null;
                }
            }
        }
        Streets.Lot lot = null;
        if (q != null && q.kind == 1) {
            for (Streets.Lot candidate : q.lots) {
                if (Streets.pip(candidate.poly, x, y)) {
                    lot = candidate;
                    break;
                }
            }
            if (lot == null && !q.lots.isEmpty()) {
                lot = q.lots.get(0);
            }
        }
        return new RoadHit(R.cls, R.seg, R.t, R.edge, R.nCls, R.nearSeg, R.nearT, R.nearD, R.multi, q, lot);
    }

    private void ev(double x, double y, int step) {
        Macro m = this.m;
        Macro.Bin bin = m.bin((int) Math.floor(x / Macro.BIN), (int) Math.floor(y / Macro.BIN));
        double e = m.elev(x, y);
        double rv = m.river(x, y);
        boolean water = e < Macro.SEA || rv < Macro.RIVER_W;
        double dens = m.density(x, y, bin.setts);
        double minHW = step > 1 ? step * 0.6 : 0;
        int h = Hash.hash2i(seed ^ 0x91, (int) x, (int) y);

        R.edge = 99;
        R.cls = 9;
        R.seg = null;
        R.id = 0;
        R.multi = false;
        R.nCls = 9;
        R.nearSeg = null;
        R.nearT = 0;
        R.nearD = 0;

        if (!bin.segs.isEmpty()) {
            scan(bin.segs, x, y, minHW);
        }
        if (step < 8) {
            for (Macro.Round r : bin.rounds) {
                double d = Math.hypot(x - r.x, y - r.y);
                if (d < r.ri) {
                    put(Tiles.ISLAND, h & 3);
                    return;
                }
                double ee = d - r.ro;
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

        Streets.Quad q = null;
        if (step < 8 && (!water || dens > -0.3)) {
            q = locate(x, y);
            if (q != null) {
                Streets.LocalCtx c = st.ctx(q);
                if (!c.segs.isEmpty()) {
                    scan(c.segs, x, y, minHW);
                }
                double br = minHW > 3.1 ? minHW : 3.1;
                for (int i = 0; i < c.bulbs.length; i += 2) {
                    double ee = Math.hypot(x - c.bulbs[i], y - c.bulbs[i + 1]) - br;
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

        boolean urban = dens > 0.04;

        if (R.cls < 9 && !(R.cls == 2 && step >= 16)) {
            if (water) {
                put(Tiles.BRIDGE, 0);
                return;
            }
            Macro.Seg sg = R.seg;
            boolean mark = step == 1 && !R.multi && sg != null;
            boolean dash = mark && ((int) Math.floor((sg.s0 + R.t * sg.len) / 2) & 1) == 0;
            int tex = (h & 7) == 0 ? 1 : 0;
            switch (R.cls) {
                case 0:
                    if (mark && R.d < 0.6) {
                        put(Tiles.MEDIAN, urban ? 5 : 0);
                    } else if (dash && Math.abs(R.d - 2.1) < 0.5) {
                        put(Tiles.HIGHWAY_LINE, 0);
                    } else {
                        put(Tiles.HIGHWAY, tex);
                    }
                    return;
                case 1:
                    if (dash && R.d < 0.5) {
                        put(Tiles.ROAD_LINE, 0);
                    } else {
                        put(Tiles.MAIN_ROAD, step >= 16 ? 7 : tex);
                    }
                    return;
                case 2:
                    put(urban ? Tiles.STREET : Tiles.LANE, h & 3);
                    return;
                default:
                    if (mark) {
                        double s = R.t * sg.len;
                        double r = sg.len - s;
                        if ((sg.cwA >= 0 && s >= sg.cwA && s < sg.cwA + 1.1)
                                || (sg.cwB >= 0 && r >= sg.cwB && r < sg.cwB + 1.1)) {
                            put(Tiles.CROSSWALK, (int) Math.floor(R.d * 1.4 + 0.5) & 1);
                            return;
                        }
                    }
                    if (R.cls == 3 && dash && R.d < 0.5) {
                        put(Tiles.ROAD_LINE, 0);
                    } else {
                        put(R.cls == 3 ? Tiles.AVENUE : Tiles.STREET, tex);
                    }
                    return;
            }
        }

        if (step < 4) {
            boolean paved = urban || R.nCls >= 3;
            double band = paved ? 1.3 : R.nCls == 0 ? 1.0 : R.nCls == 1 ? 0.7 : -1;
            if (R.edge < band) {
                if (water) {
                    put(Tiles.BRIDGE_RAIL, 0);
                } else {
                    put(paved ? Tiles.PAVEMENT : Tiles.SHOULDER, (h & 15) == 0 ? 1 : 0);
                }
                return;
            }
        }

        if (water) {
            if (e >= Macro.SEA) {
                put(Tiles.RIVER, h & 1);
            } else if (e < Macro.SEA - 0.1) {
                put(Tiles.DEEP, h & 1);
            } else if (e < Macro.SEA - 0.025) {
                put(Tiles.WATER, h & 1);
            } else {
                put(Tiles.SHALLOW, h & 1);
            }
            return;
        }
        if (e < Macro.SEA + 0.007) {
            put(Tiles.SAND, h & 3);
            return;
        }

        if (step >= 8) {
            if (dens > 0.1) {
                put(Tiles.URBAN, dens > 0.55 ? 5 : h & 3);
                return;
            }
            wild(x, y, e, dens, null, h, step);
            return;
        }

        if (q != null && q.kind > 0) {
            double dOut = R.edge - 1.3;
            if (q.kind == 1) {
                if (dOut <= 13) {
                    plot(q, x, y, dOut, h);
                    return;
                }
            } else {
                civic(q, x, y, h);
                return;
            }
        }

        wild(x, y, e, dens, q, h, 0);
    }

    private void scan(List<Macro.Seg> segs, double x, double y, double minHW) {
        for (Macro.Seg s : segs) {
            double px = x - s.ax;
            double py = y - s.ay;
            double t = (px * s.dx + py * s.dy) * s.il2;
            t = t < 0 ? 0 : t > 1 ? 1 : t;
            double ex = px - t * s.dx;
            double ey = py - t * s.dy;
            double d = Math.sqrt(ex * ex + ey * ey);
            double hw = s.hw;
            if (minHW > 0) {
                double mh = s.cls == 0 ? minHW * 1.25 : s.cls == 2 ? minHW * 0.7 : minHW * 0.92;
                if (hw < mh) {
                    hw = mh;
                }
            }
            double e = d - hw;
            if (e < R.edge) {
                R.edge = e;
                R.nCls = s.cls;
                R.nearSeg = s;
                R.nearT = t;
                R.nearD = d;
            }
            if (e < 0) {
                if (R.id == 0) {
                    R.id = s.id;
                } else if (R.id != s.id) {
                    R.multi = true;
                }
                if (s.cls < R.cls || (s.cls == R.cls && d < R.d)) {
                    R.cls = s.cls;
                    R.d = d;
                    R.t = t;
                    R.seg = s;
                }
            }
        }
    }

    private static int footprint(Streets.Lot L, double x, double y, double dLot, double dOut) {
        if (L.shape < 0) {
            return 0;
        }
        double inner = Math.min(dLot - L.side, dOut - L.front);
        if (inner < 0 || dOut > L.front + L.depth) {
            return 0;
        }
        double rx = x - L.cx;
        double ry = y - L.cy;
        double u = (rx * L.ux + ry * L.uy) / L.hu;
        double v = (-rx * L.uy + ry * L.ux) / L.hv;
        switch (L.shape) {
            case 1:
                if (u * L.su > L.a && v * L.sv > L.b) {
                    return 0;
                }
                break;
            case 2:
                if (Math.abs(u) < 0.4 && v * L.sv > L.b) {
                    return 0;
                }
                break;
            case 3:
                if (inner > L.ring) {
                    return 2;
                }
                break;
            case 4:
                if (u * L.su + v * L.sv > 0.95 + L.a) {
                    return 0;
                }
                break;
            case 5:
                if (rx * rx + ry * ry > L.ring) {
                    return 0;
                }
                break;
            case 6:
                if (Math.abs(u) > 0.36 + L.a * 0.3 && Math.abs(v) > 0.36 + L.b * 0.3) {
                    return 0;
                }
                break;
            case 7:
                if ((u > 0.05 && v * L.sv > 0.22) || (u < -0.05 && v * L.sv < -0.22)) {
                    return 0;
                }
                break;
            default:
                break;
        }
        return 1;
    }

    private void put(int t, int v) {
        put(t, v, 0);
    }

    private void put(int t, int v, int b) {
        oT = t;
        oV = v;
        oB = b;
    }

    private void plot(Streets.Quad q, double x, double y, double dOut, int h) {
        Streets.Lot L = null;
        for (Streets.Lot lot : q.lots) {
            if (Streets.pip(lot.poly, x, y)) {
                L = lot;
                break;
            }
        }
        if (L == null) {
            L = q.lots.get(0);
        }
        int gt;
        int gv = L.col & 3;
        if (L.zone == 0 || (L.zone == 1 && (L.col & 1) == 0)) {
            if (Hash.umod(h, 100) < 5 && dOut > 1) {
                gt = Tiles.TREE;
                gv = h & 1;
            } else {
                gt = Tiles.PLOT_LAWN;
            }
        } else if (L.zone == 3) {
            gt = Tiles.PLOT_YARD;
        } else {
            gt = Tiles.PLOT_PAVED;
        }

        int f = footprint(L, x, y, Streets.polyDist(L.poly, x, y), dOut);
        if (f == 1) {
            put(Tiles.FLOOR, L.zone == 3 ? 6 + (L.col & 1) : L.col, L.id);
            oG = gt;
            oGV = gv;
        } else if (f == 2) {
            put(Tiles.COURTYARD, (h & 31) == 0 ? 5 : L.col & 3);
        } else {
            put(gt, gv);
        }
    }

    private void civic(Streets.Quad q, double x, double y, int h) {
        double[] p = q.poly;
        double dc = Math.hypot(x - q.cx, y - q.cy);
        if (q.kind == 2) {
            boolean pond = (q.h & 0x100) != 0;
            if (pond && dc < 3.7) {
                put(Tiles.POND, h & 1);
            } else if (pond && dc < 4.9) {
                put(Tiles.PATH, 0);
            } else if (Streets.segDist(p[0], p[1], p[4], p[5], x, y) < 0.75
                    || Streets.segDist(p[2], p[3], p[6], p[7], x, y) < 0.75) {
                put(Tiles.PATH, 0);
            } else if (Hash.umod(h, 100) < 16) {
                put(Tiles.TREE, h & 1);
            } else {
                put(Tiles.PARK, h & 3);
            }
        } else if (q.kind == 3) {
            if (dc < 1.7) {
                put(Tiles.FOUNTAIN, 0);
            } else if (dc > 4 && ((int) x % 5 + 5) % 5 == 0 && ((int) y % 5 + 5) % 5 == 0) {
                put(Tiles.TREE, 0);
            } else {
                put(Tiles.PLAZA, (((int) x + (int) y) & 1) != 0 ? 0 : 3);
            }
        } else {
            double u = (x - q.cx) * q.ux + (y - q.cy) * q.uy;
            double v = -(x - q.cx) * q.uy + (y - q.cy) * q.ux;
            int row = (((int) Math.floor(v) % 6) + 6) % 6;
            if (row == 2 || row == 5 || ((int) Math.floor(u) & 1) != 0) {
                put(Tiles.PARKING, (h & 7) == 0 ? 1 : 0);
            } else {
                put(Tiles.PARKING_LINE, 0);
            }
        }
    }

    private void wild(double x, double y, double e, double dens, Streets.Quad q, int h, int ov) {
        Macro m = this.m;
        if (e > 0.5) {
            put(Tiles.ROCK, h & 3);
            return;
        }
        double wood = Streets.forestNoise(m, x, y);
        if (ov != 0) {
            double farm = m.pF.n(x / 330 + 80, y / 330 + 80);
            if (e < 0.42 && (dens > -0.9 || farm > 0.1) && !(wood > 0.2 && dens < -0.25)) {
                if (ov >= 16) {
                    put(Tiles.PASTURE, (h & 1) != 0 ? 5 : 3);
                } else {
                    put(Tiles.FIELD[Hash.hash2i(seed ^ 0x94, (int) Math.floor(x / 56), (int) Math.floor(y / 56)) & 3], 0);
                }
                return;
            }
            if (wood > 0.22 && dens < -0.02) {
                put(Tiles.FOREST, h & 3);
            } else {
                put(m.pD.n(x / 45 + 200, y / 45 + 200) > 0.12 ? Tiles.MEADOW : Tiles.GRASS, h & 3);
            }
            return;
        } else if (q != null && q.crop >= 0) {
            if (q.hedge != 0) {
                double[] p = q.poly;
                for (int s = 0; s < 4; s++) {
                    if ((q.hedge & (1 << s)) != 0) {
                        int a = s * 2;
                        int b = ((s + 1) & 3) * 2;
                        if (Streets.segDist(p[a], p[a + 1], p[b], p[b + 1], x, y) < 0.6) {
                            put(Tiles.HEDGE, h & 3);
                            return;
                        }
                    }
                }
            }
            if (q.crop == 3) {
                if (Hash.umod(h, 211) == 0) {
                    put(Tiles.TREE, 0);
                } else {
                    put(Tiles.PASTURE, h & 3);
                }
            } else {
                int row = (int) Math.floor(-(x - q.cx) * q.uy + (y - q.cy) * q.ux) & 1;
                put(Tiles.FIELD[q.crop], row != 0 ? 1 : 0);
            }
            return;
        }
        if (wood > 0.22 && dens < -0.02) {
            put((h & 255) < 196 ? Tiles.FOREST : Tiles.UNDERGROWTH, h & 3);
        } else if (wood > 0.08 && (h & 255) < (wood - 0.08) * 1100) {
            put(Tiles.FOREST, h & 3);
        } else if ((h & 1023) < 9) {
            put(Tiles.FOREST, 0);
        } else {
            put(m.pD.n(x / 45 + 200, y / 45 + 200) > 0.12 ? Tiles.MEADOW : Tiles.GRASS, h & 3);
        }
    }

    public void sampleFlat(double x0, double y0, int n, int[] outT, int[] outV) {
        for (int j = 0, k = 0; j < n; j++) {
            for (int i = 0; i < n; i++, k++) {
                ev(x0 + i, y0 + j, 1);
                outT[k] = oT;
                outV[k] = oV;
            }
        }
    }

    public void sample(double x0, double y0, int step, int n, int[] outT, int[] outV) {
        if (step > 2) {
            for (int j = 0, k = 0; j < n; j++) {
                for (int i = 0; i < n; i++, k++) {
                    ev(x0 + i * step, y0 + j * step, step);
                    outT[k] = oT;
                    outV[k] = oV;
                }
            }
            return;
        }
        int margin = 3;
        int w = n + 2 * margin;
        if (sT.length < w * w) {
            sT = new int[w * w];
            sV = new int[w * w];
            sG = new int[w * w];
            sGV = new int[w * w];
            sE = new int[w * w];
            sB = new int[w * w];
        }
        int[] sT = this.sT;
        int[] sV = this.sV;
        int[] sG = this.sG;
        int[] sGV = this.sGV;
        int[] sE = this.sE;
        int[] sB = this.sB;
        for (int j = 0, k = 0; j < w; j++) {
            for (int i = 0; i < w; i++, k++) {
                ev(x0 + (i - margin) * step, y0 + (j - margin) * step, step);
                sT[k] = oT;
                sV[k] = oV;
                sB[k] = oB;
                sE[k] = 0;
                if (oB != 0) {
                    sG[k] = oG;
                    sGV[k] = oGV;
                }
            }
        }
        for (int j = 1; j < w - 1; j++) {
            for (int i = 1; i < w - 1; i++) {
                int k = j * w + i;
                int b = sB[k];
                if (b != 0
                        && sB[k - 1] == b && sB[k + 1] == b && sB[k - w] == b && sB[k + w] == b
                        && sB[k - w - 1] == b && sB[k - w + 1] == b && sB[k + w - 1] == b && sB[k + w + 1] == b) {
                    sE[k] = 1;
                }
            }
        }
        for (int j = 2; j < w - 2; j++) {
            for (int i = 2; i < w - 2; i++) {
                int k = j * w + i;
                int b = sB[k];
                if (b == 0 || sE[k] != 0) {
                    continue;
                }
                if ((sE[k - 1] != 0 && sB[k - 1] == b) || (sE[k + 1] != 0 && sB[k + 1] == b)
                        || (sE[k - w] != 0 && sB[k - w] == b) || (sE[k + w] != 0 && sB[k + w] == b)
                        || (sE[k - w - 1] != 0 && sB[k - w - 1] == b) || (sE[k - w + 1] != 0 && sB[k - w + 1] == b)
                        || (sE[k + w - 1] != 0 && sB[k + w - 1] == b) || (sE[k + w + 1] != 0 && sB[k + w + 1] == b)) {
                    continue;
                }
                sB[k] = 0;
                sT[k] = sG[k];
                sV[k] = sGV[k];
            }
        }
        for (int j = 0, o = 0; j < n; j++) {
            for (int i = 0; i < n; i++, o++) {
                int k = (j + margin) * w + i + margin;
                int t = sT[k];
                if (t == Tiles.FLOOR) {
                    int b = sB[k];
                    if (sB[k - 1] != b || sB[k + 1] != b || sB[k - w] != b || sB[k + w] != b
                            || sB[k - w - 1] != b || sB[k - w + 1] != b || sB[k + w - 1] != b || sB[k + w + 1] != b) {
                        t = Tiles.WALL;
                    }
                }
                outT[o] = t;
                outV[o] = sV[k];
            }
        }
    }

    public record Tile(int tile, int variant) {
    }

    public record RoadHit(int cls, Macro.Seg seg, double t, double edge, int nearCls, Macro.Seg nearSeg,
                          double nearT, double nearD, boolean multi, Streets.Quad quad, Streets.Lot lot) {
        public Macro.Seg bestSeg() {
            return seg != null ? seg : nearSeg;
        }

        public double bestT() {
            return seg != null ? t : nearT;
        }
    }

    private static final class Scan {
        double edge;
        int cls;
        double d;
        double t;
        Macro.Seg seg;
        double id;
        boolean multi;
        int nCls;
        Macro.Seg nearSeg;
        double nearT;
        double nearD;
    }
}
