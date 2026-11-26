package dev.elfi.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class Streets {
    public static final String[] ZONE_NAMES = {"Suburb", "Inner district", "Centre", "Industrial"};

    private static final int[] DI = {0, 1, -1, 0, 0, 1, -1, 1, -1};
    private static final int[] DJ = {0, 0, 0, 1, -1, 1, 1, -1, -1};

    private final Macro m;
    private final ConcurrentHashMap<Long, Node> nodes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Integer> baseC = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Integer> edgeC = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Macro.Seg> segC = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Quad> quads = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Integer> diagC = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Macro.Seg> diagS = new ConcurrentHashMap<>();

    public Streets(Macro m) {
        this.m = m;
    }

    public int cacheSize() {
        return nodes.size();
    }

    public void clear() {
        nodes.clear();
        baseC.clear();
        edgeC.clear();
        segC.clear();
        quads.clear();
        diagC.clear();
        diagS.clear();
    }

    public Node node(int i, int j) {
        return nodes.computeIfAbsent(nkey(i, j), k -> {
            double[] p = new double[2];
            m.nodePos(i, j, p);
            double dens = m.densityAt(p[0], p[1]);
            boolean land = dens > -0.5 && m.isLand(p[0], p[1]);
            return new Node(i, j, p[0], p[1], dens, land);
        });
    }

    private int base(int i, int j, int dir) {
        long k = nkey(i, j) * 2 + dir;
        Integer cached = baseC.get(k);
        if (cached != null) {
            return cached;
        }
        int f = 0;
        Node a = node(i, j);
        Node b = dir == 0 ? node(i + 1, j) : node(i, j + 1);
        double md = Math.min(a.dens, b.dens);
        if (a.land && b.land && md > 0.08) {
            boolean wet = false;
            for (int q = 1; q <= 3 && !wet; q++) {
                double t = q / 4.0;
                if (m.isSea(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)) {
                    wet = true;
                }
            }
            if (!wet) {
                boolean art = dir == 0 ? (j & 3) == 0 : (i & 3) == 0;
                f = 1 | (art ? 4 : 0);
                if (!art) {
                    double p = 0.46 - 0.4 * Math.max(0, Math.min(1, (md - 0.1) / 0.5));
                    if (Hash.rnd(m.seed ^ 0xd1, i * 2 + dir, j) < p) {
                        f |= 2;
                    }
                }
            }
        }
        Integer prev = baseC.putIfAbsent(k, f);
        return prev == null ? f : prev;
    }

    private int solid(Node n) {
        int c = 0;
        if ((base(n.i, n.j, 0) & 3) == 1) {
            c++;
        }
        if ((base(n.i, n.j, 1) & 3) == 1) {
            c++;
        }
        if ((base(n.i - 1, n.j, 0) & 3) == 1) {
            c++;
        }
        if ((base(n.i, n.j - 1, 1) & 3) == 1) {
            c++;
        }
        return c;
    }

    public int edge(int i, int j, int dir) {
        long k = nkey(i, j) * 2 + dir;
        Integer cached = edgeC.get(k);
        if (cached != null) {
            return cached;
        }
        int f = base(i, j, dir);
        int r = -1;
        if ((f & 1) != 0) {
            if ((f & 2) != 0) {
                Node a = node(i, j);
                Node b = dir == 0 ? node(i + 1, j) : node(i, j + 1);
                if (!(solid(a) >= 2 && solid(b) >= 2)) {
                    r = 4;
                }
            } else {
                r = (f & 4) != 0 ? 3 : 4;
            }
        }
        Integer prev = edgeC.putIfAbsent(k, r);
        return prev == null ? r : prev;
    }

    public int deg(Node n) {
        return (edge(n.i, n.j, 0) >= 0 ? 1 : 0)
                + (edge(n.i, n.j, 1) >= 0 ? 1 : 0)
                + (edge(n.i - 1, n.j, 0) >= 0 ? 1 : 0)
                + (edge(n.i, n.j - 1, 1) >= 0 ? 1 : 0)
                + (diag(n.i, n.j) == 1 ? 1 : 0)
                + (diag(n.i - 1, n.j - 1) == 1 ? 1 : 0)
                + (diag(n.i - 1, n.j) == 2 ? 1 : 0)
                + (diag(n.i, n.j - 1) == 2 ? 1 : 0);
    }

    public int diag(int i, int j) {
        long k = nkey(i, j);
        Integer cached = diagC.get(k);
        if (cached != null) {
            return cached;
        }
        int r = 0;
        int hs = Hash.hash2i(m.seed ^ 0xd7, i, j);
        if (Hash.umod(hs, 100) < 14) {
            Node n0 = node(i, j);
            Node n1 = node(i + 1, j);
            Node n2 = node(i + 1, j + 1);
            Node n3 = node(i, j + 1);
            if (n0.land && n1.land && n2.land && n3.land
                    && Math.min(Math.min(n0.dens, n1.dens), Math.min(n2.dens, n3.dens)) > 0.1
                    && !m.isSea((n0.x + n2.x) / 2, (n0.y + n2.y) / 2)) {
                r = ((hs >>> 8) & 1) != 0 ? 1 : 2;
            }
        }
        Integer prev = diagC.putIfAbsent(k, r);
        return prev == null ? r : prev;
    }

    private Macro.Seg diagSeg(int i, int j, int d) {
        long k = nkey(i, j);
        Macro.Seg cached = diagS.get(k);
        if (cached != null) {
            return cached;
        }
        Node a = d == 1 ? node(i, j) : node(i + 1, j);
        Node b = d == 1 ? node(i + 1, j + 1) : node(i, j + 1);
        Macro.Seg s = Macro.mkSeg(a.x, a.y, b.x, b.y, 1.5, 4, k + 0.5, 0);
        s.cwA = 5.2;
        s.cwB = 5.2;
        Macro.Seg prev = diagS.putIfAbsent(k, s);
        return prev == null ? s : prev;
    }

    private Macro.Seg seg(int i, int j, int dir, int cls) {
        long k = nkey(i, j) * 2 + dir;
        Macro.Seg cached = segC.get(k);
        if (cached != null) {
            return cached;
        }
        Node a = node(i, j);
        Node b = dir == 0 ? node(i + 1, j) : node(i, j + 1);
        Macro.Seg s = Macro.mkSeg(a.x, a.y, b.x, b.y, cls == 3 ? 2.2 : 1.5, cls, k + 1, 0);
        if (deg(a) >= 3 || m.settAtNode(a.i, a.j) != null) {
            s.cwA = 3.6;
        }
        if (deg(b) >= 3 || m.settAtNode(b.i, b.j) != null) {
            s.cwB = 3.6;
        }
        Macro.Seg prev = segC.putIfAbsent(k, s);
        return prev == null ? s : prev;
    }

    public LocalCtx ctx(Quad q) {
        if (q.ctx != null) {
            return q.ctx;
        }
        synchronized (q) {
            if (q.ctx != null) {
                return q.ctx;
            }
            q.ctx = buildCtx(q);
            return q.ctx;
        }
    }

    private LocalCtx buildCtx(Quad q) {
        List<Macro.Seg> segs = new ArrayList<>();
        List<Double> bulbs = new ArrayList<>();
        for (int j = q.j - 1; j <= q.j + 2; j++) {
            for (int i = q.i - 1; i <= q.i + 2; i++) {
                Node n = node(i, j);
                if (i <= q.i + 1) {
                    int c = edge(i, j, 0);
                    if (c >= 0) {
                        segs.add(seg(i, j, 0, c));
                    }
                }
                if (j <= q.j + 1) {
                    int c = edge(i, j, 1);
                    if (c >= 0) {
                        segs.add(seg(i, j, 1, c));
                    }
                }
                int d = deg(n);
                if (d == 1 || (d == 0 && n.dens > 0.5)) {
                    Macro.Sett s = m.settAtNode(i, j);
                    if (d + (s != null ? m.arms(s) : 0) == 1) {
                        bulbs.add(n.x);
                        bulbs.add(n.y);
                    }
                }
            }
        }
        for (int j = q.j - 1; j <= q.j + 1; j++) {
            for (int i = q.i - 1; i <= q.i + 1; i++) {
                int d = diag(i, j);
                if (d != 0) {
                    segs.add(diagSeg(i, j, d));
                }
            }
        }
        double[] bulbArray = new double[bulbs.size()];
        for (int i = 0; i < bulbArray.length; i++) {
            bulbArray[i] = bulbs.get(i);
        }
        return new LocalCtx(segs, bulbArray);
    }

    public Quad quad(int i, int j) {
        return quads.computeIfAbsent(nkey(i, j), k -> buildQuad(i, j));
    }

    private Quad buildQuad(int i, int j) {
        Node n0 = node(i, j);
        Node n1 = node(i + 1, j);
        Node n2 = node(i + 1, j + 1);
        Node n3 = node(i, j + 1);
        double[] poly = {n0.x, n0.y, n1.x, n1.y, n2.x, n2.y, n3.x, n3.y};
        double cx = (n0.x + n1.x + n2.x + n3.x) / 4;
        double cy = (n0.y + n1.y + n2.y + n3.y) / 4;
        double dens = m.densityAt(cx, cy);
        int[] st = {edge(i, j, 0), edge(i + 1, j, 1), edge(i, j + 1, 0), edge(i, j, 1)};
        int h = Hash.hash2i(m.seed ^ 0x71, i, j);
        double ux = n1.x - n0.x;
        double uy = n1.y - n0.y;
        double ul = Math.hypot(ux, uy);
        if (ul == 0) {
            ul = 1;
        }
        ux /= ul;
        uy /= ul;
        boolean cvx = cross(n0, n1, n2) > 0 && cross(n1, n2, n3) > 0
                && cross(n2, n3, n0) > 0 && cross(n3, n0, n1) > 0;
        Quad q = new Quad(
                i, j, poly,
                Math.min(Math.min(n0.x, n1.x), Math.min(n2.x, n3.x)),
                Math.min(Math.min(n0.y, n1.y), Math.min(n2.y, n3.y)),
                Math.max(Math.max(n0.x, n1.x), Math.max(n2.x, n3.x)),
                Math.max(Math.max(n0.y, n1.y), Math.max(n2.y, n3.y)),
                cx, cy, dens, st, h, ux, uy, cvx
        );

        if (dens > 0.02) {
            double r1 = (h & 0xffff) / 65536.0;
            int nSt = (st[0] >= 0 ? 1 : 0) + (st[1] >= 0 ? 1 : 0) + (st[2] >= 0 ? 1 : 0) + (st[3] >= 0 ? 1 : 0);
            boolean ind = dens > 0.08 && dens < 0.5 && m.pF.n(cx / 150 + 400, cy / 150 + 400) > 0.3;
            q.zone = ind ? 3 : dens > 0.6 ? 2 : dens > 0.3 ? 1 : 0;
            q.kind = 1;
            if (nSt >= 3) {
                if (r1 < 0.07) {
                    q.kind = 2;
                } else if (r1 < 0.1 && dens > 0.5) {
                    q.kind = 3;
                } else if (r1 < 0.125 && q.zone >= 1) {
                    q.kind = 4;
                }
            }
            if (q.kind == 1) {
                q.lots = makeLots(q);
            }
        } else {
            double farm = m.pF.n(cx / 330 + 80, cy / 330 + 80);
            double wood = forestNoise(m, cx, cy);
            if (m.elev(cx, cy) < 0.42 && (dens > -0.9 || farm > 0.1) && !(wood > 0.2 && dens < -0.25)) {
                int c = (h >>> 4) % 100;
                q.crop = c < 30 ? 0 : c < 58 ? 1 : c < 74 ? 2 : 3;
                int[][] es = {{i, j, 0}, {i + 1, j, 1}, {i, j + 1, 0}, {i, j, 1}};
                for (int s = 0; s < 4; s++) {
                    if (st[s] < 0 && Hash.umod(Hash.hash2i(m.seed ^ 0x93, es[s][0] * 2 + es[s][2], es[s][1]), 100) < 70) {
                        q.hedge |= 1 << s;
                    }
                }
            }
        }
        return q;
    }

    private List<Lot> makeLots(Quad q) {
        int sd = m.seed;
        double[] p = q.poly;
        int[] st = q.st;
        int h = q.h;
        int o = (st[0] >= 0 ? 1 : 0) + (st[2] >= 0 ? 1 : 0) - (st[1] >= 0 ? 1 : 0) - (st[3] >= 0 ? 1 : 0);
        boolean rot = o < 0 || (o == 0 && ((h >>> 16) & 1) == 1);
        int[] id = rot ? new int[]{1, 2, 3, 0} : new int[]{0, 1, 2, 3};
        double ax = p[id[0] * 2];
        double ay = p[id[0] * 2 + 1];
        double bx = p[id[1] * 2];
        double by = p[id[1] * 2 + 1];
        double cx = p[id[2] * 2];
        double cy = p[id[2] * 2 + 1];
        double dx = p[id[3] * 2];
        double dy = p[id[3] * 2 + 1];
        int z = q.zone;
        double r1 = ((h >>> 8) & 255) / 256.0;
        double r2 = ((h >>> 20) & 255) / 256.0;
        boolean mid;
        int n;
        if (z == 0) {
            mid = true;
            n = r1 < 0.7 ? 3 : 2;
        } else if (z == 1) {
            mid = true;
            n = r1 < 0.5 ? 3 : 2;
        } else if (z == 2) {
            mid = r1 < 0.5;
            n = r2 < 0.55 ? 2 : 1;
        } else {
            mid = false;
            n = r2 < 0.5 ? 2 : 1;
        }
        double f = 0.5 + (r2 - 0.5) * 0.14;
        double m1x = lerp(ax, dx, f);
        double m1y = lerp(ay, dy, f);
        double m2x = lerp(bx, cx, f);
        double m2y = lerp(by, cy, f);
        List<double[]> rows = new ArrayList<>();
        if (mid) {
            rows.add(new double[]{ax, ay, bx, by, m2x, m2y, m1x, m1y});
            rows.add(new double[]{m1x, m1y, m2x, m2y, cx, cy, dx, dy});
        } else {
            rows.add(new double[]{ax, ay, bx, by, cx, cy, dx, dy});
        }
        List<Lot> lots = new ArrayList<>();
        int li = 0;
        for (double[] w : rows) {
            double t0 = 0;
            for (int k = 0; k < n; k++) {
                double t1 = k == n - 1 ? 1 : (k + 1.0) / n + ((Hash.rnd(sd ^ 0x73, q.i * 8 + li, q.j) - 0.5) * 0.16) / n;
                double[] poly = {
                    lerp(w[0], w[2], t0), lerp(w[1], w[3], t0),
                    lerp(w[0], w[2], t1), lerp(w[1], w[3], t1),
                    lerp(w[6], w[4], t1), lerp(w[7], w[5], t1),
                    lerp(w[6], w[4], t0), lerp(w[7], w[5], t0)
                };
                lots.add(mkLot(q, poly, li++, w[2] - w[0], w[3] - w[1]));
                t0 = t1;
            }
        }
        return lots;
    }

    private Lot mkLot(Quad q, double[] poly, int li, double ux, double uy) {
        int hl = Hash.hash2i(m.seed ^ 0x72, q.i * 16 + li, q.j);
        double ra = (hl & 255) / 256.0;
        double rb = ((hl >>> 8) & 255) / 256.0;
        double rc = ((hl >>> 16) & 255) / 256.0;
        double rd = ((hl >>> 24) & 255) / 256.0;
        double ul = Math.hypot(ux, uy);
        if (ul == 0) {
            ul = 1;
        }
        ux /= ul;
        uy /= ul;
        double cx = (poly[0] + poly[2] + poly[4] + poly[6]) / 4;
        double cy = (poly[1] + poly[3] + poly[5] + poly[7]) / 4;
        double hu = 0;
        double hv = 0;
        for (int k = 0; k < 8; k += 2) {
            double rx = poly[k] - cx;
            double ry = poly[k + 1] - cy;
            hu = Math.max(hu, Math.abs(rx * ux + ry * uy));
            hv = Math.max(hv, Math.abs(-rx * uy + ry * ux));
        }
        int z = q.zone;
        double sz = Math.min(hu, hv);
        double side;
        double front;
        double depth;
        int shape;
        if (z == 0) {
            side = 0.9 + ra * 0.6;
            front = 1.5 + rb * 1.5;
            depth = 6 + rc * 3;
            shape = rd < 0.05 ? -1 : rd < 0.42 ? 0 : rd < 0.72 ? 1 : rd < 0.82 ? 6 : rd < 0.92 ? 7 : 4;
        } else if (z == 1) {
            side = ra < 0.5 ? 0 : 0.6;
            front = rb < 0.6 ? 0 : 1;
            depth = 9 + rc * 3;
            shape = rd < 0.03 ? -1 : rd < 0.45 ? 0 : rd < 0.65 ? 1 : rd < 0.8 ? 2 : rd < 0.92 ? 3 : 4;
        } else if (z == 2) {
            side = 0;
            front = rb < 0.75 ? 0 : 0.6;
            depth = 99;
            shape = rd < 0.3 ? 3 : rd < 0.52 ? 0 : rd < 0.68 ? 1 : rd < 0.8 ? 2 : rd < 0.9 ? 4 : rd < 0.95 ? 5 : 6;
        } else {
            side = 1.5;
            front = 2 + rb;
            depth = 99;
            shape = rd < 0.04 ? -1 : rd < 0.55 ? 0 : rd < 0.75 ? 1 : rd < 0.85 ? 7 : rd < 0.92 ? 5 : 2;
        }
        if (shape == 3 && sz < 8.5) {
            shape = 0;
        }
        if (shape > 0 && sz - side < 3) {
            shape = 0;
        }
        double ring = shape == 3 ? 3.2 + ra * 1.6 : shape == 5 ? (sz * 0.82) * (sz * 0.82) : 0;
        return new Lot(poly, hl | 1, z, shape, side, front, depth, cx, cy, ux, uy, hu, hv,
                -0.15 + 0.45 * ra, -0.15 + 0.45 * rc,
                (hl & 0x10) != 0 ? 1 : -1, (hl & 0x20) != 0 ? 1 : -1,
                ring, ((hl >>> 6) % 6));
    }

    public Quad locate(double x, double y) {
        int i0 = (int) Math.floor((x - m.warpX(x, y)) / Macro.S);
        int j0 = (int) Math.floor((y - m.warpY(x, y)) / Macro.S);
        for (int k = 0; k < 9; k++) {
            Quad q = quad(i0 + DI[k], j0 + DJ[k]);
            if (x >= q.x0 && x <= q.x1 && y >= q.y0 && y <= q.y1 && pip(q.poly, x, y)) {
                return q;
            }
        }
        for (int dj = -2; dj <= 2; dj++) {
            for (int di = -2; di <= 2; di++) {
                if (Math.abs(di) < 2 && Math.abs(dj) < 2) {
                    continue;
                }
                Quad q = quad(i0 + di, j0 + dj);
                if (pip(q.poly, x, y)) {
                    return q;
                }
            }
        }
        return null;
    }

    public static double segDist(double ax, double ay, double bx, double by, double x, double y) {
        double dx = bx - ax;
        double dy = by - ay;
        double l2 = dx * dx + dy * dy;
        double t = l2 > 0 ? ((x - ax) * dx + (y - ay) * dy) / l2 : 0;
        t = t < 0 ? 0 : t > 1 ? 1 : t;
        double ex = x - ax - t * dx;
        double ey = y - ay - t * dy;
        return Math.sqrt(ex * ex + ey * ey);
    }

    public static boolean pip(double[] p, double x, double y) {
        boolean c = false;
        int n = p.length;
        for (int a = 0, b = n - 2; a < n; b = a, a += 2) {
            double ya = p[a + 1];
            double yb = p[b + 1];
            if ((ya > y) != (yb > y) && x < ((p[b] - p[a]) * (y - ya)) / (yb - ya) + p[a]) {
                c = !c;
            }
        }
        return c;
    }

    public static double polyDist(double[] p, double x, double y) {
        double m = 1e9;
        int n = p.length;
        for (int a = 0, b = n - 2; a < n; b = a, a += 2) {
            double d = segDist(p[b], p[b + 1], p[a], p[a + 1], x, y);
            if (d < m) {
                m = d;
            }
        }
        return m;
    }

    public static double forestNoise(Macro m, double x, double y) {
        return m.pF.n(x / 140, y / 140) + 0.35 * m.pF.n(x / 37 + 11, y / 37 + 11);
    }

    private static double cross(Node a, Node b, Node c) {
        return (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static long nkey(int i, int j) {
        return ((long) i << 32) ^ (j & 0xffffffffL);
    }

    public static final class Node {
        public final int i;
        public final int j;
        public final double x;
        public final double y;
        public final double dens;
        public final boolean land;

        public Node(int i, int j, double x, double y, double dens, boolean land) {
            this.i = i;
            this.j = j;
            this.x = x;
            this.y = y;
            this.dens = dens;
            this.land = land;
        }
    }

    public static final class Lot {
        public final double[] poly;
        public final int id;
        public final int zone;
        public final int shape;
        public final double side;
        public final double front;
        public final double depth;
        public final double cx;
        public final double cy;
        public final double ux;
        public final double uy;
        public final double hu;
        public final double hv;
        public final double a;
        public final double b;
        public final int su;
        public final int sv;
        public final double ring;
        public final int col;

        public Lot(double[] poly, int id, int zone, int shape, double side, double front, double depth,
                   double cx, double cy, double ux, double uy, double hu, double hv,
                   double a, double b, int su, int sv, double ring, int col) {
            this.poly = poly;
            this.id = id;
            this.zone = zone;
            this.shape = shape;
            this.side = side;
            this.front = front;
            this.depth = depth;
            this.cx = cx;
            this.cy = cy;
            this.ux = ux;
            this.uy = uy;
            this.hu = hu;
            this.hv = hv;
            this.a = a;
            this.b = b;
            this.su = su;
            this.sv = sv;
            this.ring = ring;
            this.col = col;
        }
    }

    public static final class LocalCtx {
        public final List<Macro.Seg> segs;
        public final double[] bulbs;

        public LocalCtx(List<Macro.Seg> segs, double[] bulbs) {
            this.segs = segs;
            this.bulbs = bulbs;
        }
    }

    public static final class Quad {
        public final int i;
        public final int j;
        public final double[] poly;
        public final double x0;
        public final double y0;
        public final double x1;
        public final double y1;
        public final double cx;
        public final double cy;
        public final double dens;
        public int kind;
        public int zone;
        public final int[] st;
        public int hedge;
        public int crop = -1;
        public final double ux;
        public final double uy;
        public final int h;
        public List<Lot> lots = List.of();
        public volatile LocalCtx ctx;
        public final boolean cvx;

        public Quad(int i, int j, double[] poly, double x0, double y0, double x1, double y1,
                    double cx, double cy, double dens, int[] st, int h, double ux, double uy, boolean cvx) {
            this.i = i;
            this.j = j;
            this.poly = poly;
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
            this.cx = cx;
            this.cy = cy;
            this.dens = dens;
            this.st = st;
            this.h = h;
            this.ux = ux;
            this.uy = uy;
            this.cvx = cvx;
        }
    }
}
