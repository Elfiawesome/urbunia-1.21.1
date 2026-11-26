package dev.elfi.gen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class Macro {
    public static final int S = 28;
    public static final int CELL = S * 16;
    public static final int BIN = 64;
    public static final double SEA = -0.27;
    public static final double RIVER_W = 0.0125;

    public static final int ST_HAMLET = 1;
    public static final int ST_VILLAGE = 2;
    public static final int ST_TOWN = 3;
    public static final int ST_CITY = 4;
    private static final String[] PRE = {
        "Ash", "Bel", "Cor", "Dun", "El", "Fen", "Gar", "Hol", "Ives", "Kel", "Lor", "Mar", "Nor", "Ox",
        "Pen", "Quar", "Rav", "Stan", "Thorn", "Ul", "Ver", "Wes", "Yar", "Brad", "Clay", "Wood", "Mill",
        "King", "Red", "Hart", "Lang", "Whit"
    };
    private static final String[] MID = {"", "", "", "a", "e", "i", "en", "er", "ing", "ley", "ings"};
    private static final String[] SUF = {
        "ton", "ford", "ham", "bury", "wick", "mouth", "field", "stead", "by", "port", "dale", "chester",
        "worth", "bridge", "haven", "combe", "well"
    };

    private static final int[] DX = {1, 0, 1, -1};
    private static final int[] DY = {0, 1, 1, 1};
    private static final Road NO_ROAD = new Road(List.of(), new double[]{0, 0, 0, 0});

    public final int seed;
    public final Perlin pW;
    public final Perlin pD;
    public final Perlin pF;

    private final Terrain terrain;
    private final ConcurrentHashMap<Long, Cell> cells = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Bin> bins = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Road> roads = new ConcurrentHashMap<>();

    public Macro(int seed) {
        this(seed, new ReferenceTerrain(seed));
    }

    public Macro(int seed, Terrain terrain) {
        this.seed = seed;
        this.terrain = terrain;
        this.pW = new Perlin(seed ^ 0x3333);
        this.pD = new Perlin(seed ^ 0x4444);
        this.pF = new Perlin(seed ^ 0x5555);
    }

    public double elev(double x, double y) {
        return terrain.elev(x, y);
    }

    public double river(double x, double y) {
        return terrain.river(x, y);
    }

    public boolean isSea(double x, double y) {
        return terrain.isSea(x, y);
    }

    public boolean isLand(double x, double y) {
        return terrain.isLand(x, y);
    }

    public double continentalness(double x, double z) {
        return terrain.continentalness(x, z);
    }

    public double erosion(double x, double z) {
        return terrain.erosion(x, z);
    }

    public double weirdness(double x, double z) {
        return terrain.weirdness(x, z);
    }

    public double warpX(double x, double y) {
        return 46 * pW.n(x / 420, y / 420) + 11 * pW.n(x / 120 + 300, y / 120 + 300);
    }

    public double warpY(double x, double y) {
        return 46 * pW.n(x / 420 + 700, y / 420 + 700) + 11 * pW.n(x / 120 + 900, y / 120 + 900);
    }

    public void nodePos(int i, int j, double[] out) {
        double bx = i * S;
        double by = j * S;
        double jx = (i & 3) == 0 ? 0.07 : 0.2;
        double jy = (j & 3) == 0 ? 0.07 : 0.2;
        out[0] = bx + warpX(bx, by) + (Hash.rnd(seed ^ 0x51, i, j) - 0.5) * 2 * jx * S;
        out[1] = by + warpY(bx, by) + (Hash.rnd(seed ^ 0x52, i, j) - 0.5) * 2 * jy * S;
    }

    private String name(int id) {
        String a = PRE[Hash.umod(id, PRE.length)];
        String b = MID[(id >>> 8) % MID.length];
        String c = SUF[(id >>> 16) % SUF.length];
        return a + b + c;
    }

    private Sett mkSett(int ni, int nj, double x, double y, double r, int type, int cx, int cy, boolean hub) {
        int id = Hash.hash2i(seed ^ 0xa5, ni, nj);
        return new Sett(id, x, y, r, type, name(id), ni, nj, cx, cy, hub);
    }

    public Cell cell(int cx, int cy) {
        long k = ckey(cx, cy);
        Cell cached = cells.get(k);
        if (cached != null) {
            return cached;
        }
        Cell c = new Cell();
        int sd = seed;

        double centerX = (cx + 0.5) * CELL;
        double centerZ = (cy + 0.5) * CELL;
        double continental = terrain.continentalness(centerX, centerZ);
        double erosion = terrain.erosion(centerX, centerZ);
        double weirdness = terrain.weirdness(centerX, centerZ);
        double suitability = clamp(1.0 + 0.25 * continental - 0.2 * erosion + 0.1 * weirdness, 0.5, 1.5);
        double tr = Math.min(1.0, Hash.rnd(sd ^ 0xa2, cx, cy) / suitability);
        int type = tr < 0.07 ? ST_CITY : tr < 0.3 ? ST_TOWN : tr < 0.72 ? ST_VILLAGE : ST_HAMLET;
        double rr = Hash.rnd(sd ^ 0xa3, cx, cy);
        double baseRadius = type == ST_CITY ? 160 + 60 * rr
                : type == ST_TOWN ? 85 + 30 * rr
                : type == ST_VILLAGE ? 48 + 16 * rr
                : 32 + 8 * rr;
        double size = clamp(1.0 + 0.1 * continental - 0.1 * erosion, 0.75, 1.25);
        double r = baseRadius * size;

        for (int t = 0; t < 6 && c.hub == null; t++) {
            double px = (cx + 0.18 + 0.64 * Hash.rnd(sd ^ (0xb0 + t), cx, cy)) * CELL;
            double py = (cy + 0.18 + 0.64 * Hash.rnd(sd ^ (0xc0 + t), cx, cy)) * CELL;
            int ni = (int) Math.round(px / S);
            int nj = (int) Math.round(py / S);
            double[] p = new double[2];
            nodePos(ni, nj, p);
            if (isLand(p[0], p[1])) {
                c.hub = mkSett(ni, nj, p[0], p[1], r, type, cx, cy, true);
            }
        }
        Sett hub = c.hub;
        if (hub == null) {
            cells.putIfAbsent(k, c);
            return c;
        }

        int n = (int) Math.floor(Hash.rnd(sd ^ 0xa6, cx, cy) * 3);
        for (int h = 0; h < n; h++) {
            double px = (cx + 0.08 + 0.84 * Hash.rnd(sd ^ (0xd0 + h), cx, cy)) * CELL;
            double py = (cy + 0.08 + 0.84 * Hash.rnd(sd ^ (0xd8 + h), cx, cy)) * CELL;
            int ni = (int) Math.round(px / S);
            int nj = (int) Math.round(py / S);
            double[] p = new double[2];
            nodePos(ni, nj, p);
            double hx = p[0];
            double hy = p[1];
            if (!isLand(hx, hy)) {
                continue;
            }
            double dx = hub.x - hx;
            double dy = hub.y - hy;
            double len = Math.hypot(dx, dy);
            if (len < hub.r + 70) {
                continue;
            }
            double off = (Hash.rnd(sd ^ (0xe8 + h), cx, cy) - 0.5) * 0.4 * len;
            double mx = (hx + hub.x) / 2 - (dy / len) * off;
            double my = (hy + hub.y) / 2 + (dx / len) * off;
            int samples = Math.max(6, (int) Math.round(len / 20));
            double[] pts = new double[(samples + 1) * 2];
            boolean wet = false;
            for (int i = 0; i <= samples && !wet; i++) {
                double t = (double) i / samples;
                double a = (1 - t) * (1 - t);
                double b = 2 * t * (1 - t);
                double d = t * t;
                double qx = a * hx + b * mx + d * hub.x;
                double qy = a * hy + b * my + d * hub.y;
                if (isSea(qx, qy)) {
                    wet = true;
                }
                pts[i * 2] = qx;
                pts[i * 2 + 1] = qy;
            }
            if (wet) {
                continue;
            }
            double hr = 30 + 10 * Hash.rnd(sd ^ (0xf0 + h), cx, cy);
            c.hamlets.add(mkSett(ni, nj, hx, hy, hr, ST_HAMLET, cx, cy, false));
            c.lanes.add(polyline(pts, 1.1, 2, -(refCkey(cx, cy) * 8 + 3 + h)));
        }
        cells.putIfAbsent(k, c);
        return c;
    }

    public Sett settAtNode(int i, int j) {
        Cell c = cell(Math.floorDiv(i, 16), Math.floorDiv(j, 16));
        if (c.hub != null && c.hub.ni == i && c.hub.nj == j) {
            return c.hub;
        }
        for (Sett h : c.hamlets) {
            if (h.ni == i && h.nj == j) {
                return h;
            }
        }
        return null;
    }

    public int arms(Sett s) {
        if (!s.hub) {
            return 1;
        }
        return hubDeg(s.cx, s.cy) + cell(s.cx, s.cy).lanes.size();
    }

    public Road road(int cx, int cy, int dir) {
        long k = ckey(cx, cy) * 4 + dir;
        Road r = roads.get(k);
        if (r != null) {
            return r == NO_ROAD ? null : r;
        }
        r = buildRoad(cx, cy, dir);
        Road stored = r == null ? NO_ROAD : r;
        Road prev = roads.putIfAbsent(k, stored);
        stored = prev == null ? stored : prev;
        return stored == NO_ROAD ? null : stored;
    }

    private Road buildRoad(int cx, int cy, int dir) {
        int sd = seed;
        Sett a = cell(cx, cy).hub;
        Sett b = cell(cx + DX[dir], cy + DY[dir]).hub;
        if (a == null || b == null) {
            return null;
        }
        int lo = Math.min(a.type, b.type);
        int hi = Math.max(a.type, b.type);
        boolean ok;
        if (dir < 2) {
            ok = Hash.rnd(sd ^ 0xe1, cx * 4 + dir, cy) < (lo >= ST_TOWN ? 0.64 : lo == ST_VILLAGE ? 0.46 : 0.3);
            if (!ok) {
                int pa = Hash.hash2i(sd ^ 0xe2, a.cx, a.cy) & 3;
                int pb = Hash.hash2i(sd ^ 0xe2, b.cx, b.cy) & 3;
                ok = pa == dir || pb == dir + 2;
            }
        } else if (dir == 2) {
            ok = lo >= ST_VILLAGE && Hash.rnd(sd ^ 0xe5, cx, cy) < 0.24;
        } else {
            double v = Hash.rnd(sd ^ 0xe5, cx - 1, cy);
            ok = lo >= ST_VILLAGE && v >= 0.24 && v < 0.48;
        }
        if (!ok) {
            return null;
        }

        double dx = b.x - a.x;
        double dy = b.y - a.y;
        double len = Math.hypot(dx, dy);
        if (len <= 0) {
            return null;
        }
        double nx = -dy / len;
        double ny = dx / len;
        double o1 = (Hash.rnd(sd ^ 0xe3, cx * 4 + dir, cy) - 0.5) * 0.5 * len;
        double o2 = (Hash.rnd(sd ^ 0xe4, cx * 4 + dir, cy) - 0.5) * 0.5 * len;
        double c1x = a.x + dx * 0.33 + nx * o1;
        double c1y = a.y + dy * 0.33 + ny * o1;
        double c2x = a.x + dx * 0.67 + nx * o2;
        double c2y = a.y + dy * 0.67 + ny * o2;
        int n = 28;
        double[] pts = new double[(n + 1) * 2];
        int wet = 0;
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            double u = 1 - t;
            double px = u * u * u * a.x + 3 * u * u * t * c1x + 3 * u * t * t * c2x + t * t * t * b.x;
            double py = u * u * u * a.y + 3 * u * u * t * c1y + 3 * u * t * t * c2y + t * t * t * b.y;
            double w = 16 * Math.sin(Math.PI * t) * pW.n(px / 95 + 500, py / 95 + 500);
            px += nx * w;
            py += ny * w;
            if (isSea(px, py)) {
                wet++;
            }
            pts[i * 2] = px;
            pts[i * 2 + 1] = py;
        }
        if (wet > n * 0.3) {
            return null;
        }
        boolean big = lo >= ST_TOWN || (hi == ST_CITY && lo >= ST_VILLAGE);
        double refK = refCkey(cx, cy) * 4 + dir;
        return polyline(pts, big ? 3.6 : 2.2, big ? 0 : 1, -(refK * 8 + 1));
    }

    public int hubDeg(int cx, int cy) {
        return (road(cx, cy, 0) != null ? 1 : 0)
                + (road(cx, cy, 1) != null ? 1 : 0)
                + (road(cx - 1, cy, 0) != null ? 1 : 0)
                + (road(cx, cy - 1, 1) != null ? 1 : 0)
                + (road(cx, cy, 2) != null ? 1 : 0)
                + (road(cx, cy, 3) != null ? 1 : 0)
                + (road(cx - 1, cy - 1, 2) != null ? 1 : 0)
                + (road(cx + 1, cy - 1, 3) != null ? 1 : 0);
    }

    public Bin bin(int bx, int by) {
        long k = bkey(bx, by);
        return bins.computeIfAbsent(k, key -> buildBin(bx, by));
    }

    private Bin buildBin(int bx, int by) {
        int m = 28;
        double x0 = bx * BIN - m;
        double y0 = by * BIN - m;
        double x1 = (bx + 1) * BIN + m;
        double y1 = (by + 1) * BIN + m;
        int ccx = Math.floorDiv(bx * BIN, CELL);
        int ccy = Math.floorDiv(by * BIN, CELL);
        double mx = (bx + 0.5) * BIN;
        double my = (by + 0.5) * BIN;
        Bin b = new Bin();

        for (int cy = ccy - 2; cy <= ccy + 2; cy++) {
            for (int cx = ccx - 2; cx <= ccx + 2; cx++) {
                Cell c = cell(cx, cy);
                for (int dir = 0; dir < 4; dir++) {
                    Road r = road(cx, cy, dir);
                    if (r != null) {
                        addRoad(b, r, x0, y0, x1, y1);
                    }
                }
                if (Math.abs(cx - ccx) <= 1 && Math.abs(cy - ccy) <= 1) {
                    for (Road l : c.lanes) {
                        addRoad(b, l, x0, y0, x1, y1);
                    }
                }
                if (c.hub != null) {
                    consider(b, c.hub, mx, my);
                    if (Math.abs(c.hub.x - mx) < BIN && Math.abs(c.hub.y - my) < BIN && hubDeg(cx, cy) >= 3) {
                        b.rounds.add(new Round(c.hub.x, c.hub.y, 3.3, 7.6));
                    }
                }
                for (Sett h : c.hamlets) {
                    consider(b, h, mx, my);
                }
            }
        }
        return b;
    }

    private static void addRoad(Bin b, Road road, double x0, double y0, double x1, double y1) {
        double[] bb = road.bb;
        if (bb[2] < x0 || bb[0] > x1 || bb[3] < y0 || bb[1] > y1) {
            return;
        }
        for (Seg s : road.segs) {
            double ex = s.ax + s.dx;
            double ey = s.ay + s.dy;
            if (Math.max(s.ax, ex) >= x0 && Math.min(s.ax, ex) <= x1
                    && Math.max(s.ay, ey) >= y0 && Math.min(s.ay, ey) <= y1) {
                b.segs.add(s);
            }
        }
    }

    private static void consider(Bin b, Sett s, double mx, double my) {
        if (Math.hypot(mx - s.x, my - s.y) < s.r * 2.2 + 70) {
            b.setts.add(s);
        }
    }

    public double density(double x, double y, List<Sett> setts) {
        double m = -9;
        for (Sett s : setts) {
            double dx = x - s.x;
            double dy = y - s.y;
            double v = 1 - Math.sqrt(dx * dx + dy * dy) / s.r;
            if (v > m) {
                m = v;
            }
        }
        if (m < -3) {
            return m;
        }
        return m + 0.2 * pD.n(x / 75, y / 75);
    }

    public double densityAt(double x, double y) {
        return density(x, y, bin(Math.floorDiv((int) Math.floor(x), BIN), Math.floorDiv((int) Math.floor(y), BIN)).setts);
    }

    public List<Sett> settlementsNear(double x, double y, int range) {
        int ccx = Math.floorDiv((int) Math.floor(x), CELL);
        int ccy = Math.floorDiv((int) Math.floor(y), CELL);
        List<Sett> out = new ArrayList<>();
        for (int cy = ccy - range; cy <= ccy + range; cy++) {
            for (int cx = ccx - range; cx <= ccx + range; cx++) {
                Cell c = cell(cx, cy);
                if (c.hub != null) {
                    out.add(c.hub);
                }
                out.addAll(c.hamlets);
            }
        }
        out.sort(Comparator.comparingDouble(s -> Math.hypot(s.x - x, s.y - y)));
        return out;
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : value > max ? max : value;
    }

    private static long ckey(int cx, int cy) {
        return ((long) cx << 32) ^ (cy & 0xffffffffL);
    }

    private static double refCkey(int cx, int cy) {
        return (double) (cx + 32768) * 65536 + (cy + 32768);
    }

    private static long bkey(int bx, int by) {
        return ((long) bx << 32) ^ (by & 0xffffffffL);
    }

    private Road polyline(double[] pts, double hw, int cls, double id) {
        double x0 = 1e12;
        double y0 = 1e12;
        double x1 = -1e12;
        double y1 = -1e12;
        for (int i = 0; i < pts.length; i += 2) {
            x0 = Math.min(x0, pts[i]);
            y0 = Math.min(y0, pts[i + 1]);
            x1 = Math.max(x1, pts[i]);
            y1 = Math.max(y1, pts[i + 1]);
        }
        List<Seg> segs = new ArrayList<>();
        double s0 = 0;
        for (int i = 0; i + 3 < pts.length; i += 2) {
            Seg sg = mkSeg(pts[i], pts[i + 1], pts[i + 2], pts[i + 3], hw, cls, id, s0);
            s0 += sg.len;
            segs.add(sg);
        }
        return new Road(segs, new double[]{x0, y0, x1, y1});
    }

    public static Seg mkSeg(double ax, double ay, double bx, double by, double hw, int cls, double id, double s0) {
        double dx = bx - ax;
        double dy = by - ay;
        double l2 = dx * dx + dy * dy;
        return new Seg(ax, ay, dx, dy, l2 > 0 ? 1 / l2 : 0, Math.sqrt(l2), hw, cls, id, s0);
    }

    public static final class Sett {
        public final int id;
        public final double x;
        public final double y;
        public final double r;
        public final int type;
        public final String name;
        public final int ni;
        public final int nj;
        public final int cx;
        public final int cy;
        public final boolean hub;

        public Sett(int id, double x, double y, double r, int type, String name, int ni, int nj, int cx, int cy, boolean hub) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.r = r;
            this.type = type;
            this.name = name;
            this.ni = ni;
            this.nj = nj;
            this.cx = cx;
            this.cy = cy;
            this.hub = hub;
        }
    }

    public static final class Seg {
        public final double ax;
        public final double ay;
        public final double dx;
        public final double dy;
        public final double il2;
        public final double len;
        public final double hw;
        public final int cls;
        public final double id;
        public final double s0;
        public double cwA = -1;
        public double cwB = -1;

        public Seg(double ax, double ay, double dx, double dy, double il2, double len, double hw, int cls, double id, double s0) {
            this.ax = ax;
            this.ay = ay;
            this.dx = dx;
            this.dy = dy;
            this.il2 = il2;
            this.len = len;
            this.hw = hw;
            this.cls = cls;
            this.id = id;
            this.s0 = s0;
        }
    }

    public static final class Round {
        public final double x;
        public final double y;
        public final double ri;
        public final double ro;

        public Round(double x, double y, double ri, double ro) {
            this.x = x;
            this.y = y;
            this.ri = ri;
            this.ro = ro;
        }
    }

    public static final class Bin {
        public final List<Seg> segs = new ArrayList<>();
        public final List<Sett> setts = new ArrayList<>();
        public final List<Round> rounds = new ArrayList<>();
    }

    public static final class Cell {
        public Sett hub;
        public final List<Sett> hamlets = new ArrayList<>();
        public final List<Road> lanes = new ArrayList<>();
    }

    public static final class Road {
        public final List<Seg> segs;
        public final double[] bb;

        public Road(List<Seg> segs, double[] bb) {
            this.segs = segs;
            this.bb = bb;
        }
    }
}
