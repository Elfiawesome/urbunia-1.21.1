package dev.elfi.gen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class GoldenTest {
    private static final double EPS = 1e-9;

    @Test
    void primitives() throws IOException {
        Map<Integer, Perlin> perlins = new HashMap<>();
        for (String[] c : rows("primitives.tsv")) {
            int seed = in(c[0]);
            int x = in(c[1]);
            int y = in(c[2]);
            String ctx = "hash " + seed + " " + x + " " + y;
            assertU32(ctx + " hash", Long.parseLong(c[3]), Hash.hash2i(seed, x, y));
            assertClose(ctx + " rnd", num(c[4]), Hash.rnd(seed, x, y));
            Perlin p = perlins.computeIfAbsent(seed, Perlin::new);
            assertClose(ctx + " n", num(c[5]), p.n(x / 37.1, y / 41.7));
            assertClose(ctx + " fbm", num(c[6]), p.fbm(x / 523.0, y / 487.0, 4));
        }
    }

    @Test
    void settlements() throws IOException {
        Map<Integer, Macro> macros = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (String[] c : rows("settlements.tsv")) {
            int seed = in(c[0]);
            Macro m = macros.computeIfAbsent(seed, Macro::new);
            int cx = in(c[2]);
            int cy = in(c[3]);
            int ni = in(c[10]);
            int nj = in(c[11]);
            Macro.Cell cell = m.cell(cx, cy);
            Macro.Sett s = null;
            if (cell.hub != null && cell.hub.ni == ni && cell.hub.nj == nj) {
                s = cell.hub;
            } else {
                for (Macro.Sett h : cell.hamlets) {
                    if (h.ni == ni && h.nj == nj) {
                        s = h;
                        break;
                    }
                }
            }
            String ctx = "settlement " + seed + " " + cx + "," + cy + " " + ni + "," + nj;
            assertNotNull(s, ctx);
            assertU32(ctx + " id", Long.parseLong(c[4]), s.id);
            assertClose(ctx + " x", num(c[5]), s.x);
            assertClose(ctx + " y", num(c[6]), s.y);
            assertClose(ctx + " r", num(c[7]), s.r);
            assertEquals(in(c[8]), s.type, ctx + " type");
            assertEquals(c[9], s.name, ctx + " name");
            assertEquals(in(c[14]) != 0, s.hub, ctx + " hub");
            counts.merge(seed + "|" + cx + "|" + cy, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            String[] k = e.getKey().split("\\|");
            Macro m = macros.get(in(k[0]));
            Macro.Cell cell = m.cell(in(k[1]), in(k[2]));
            int expected = (cell.hub != null ? 1 : 0) + cell.hamlets.size();
            assertEquals(e.getValue(), expected, "settlement count " + e.getKey());
        }
    }

    @Test
    void macroRoads() throws IOException {
        Map<String, List<String[]>> expected = grouped("macro_roads.tsv", 4);
        Map<Integer, Macro> macros = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (String[] c : rows("macro_roads.tsv")) {
            macros.computeIfAbsent(in(c[0]), Macro::new);
        }
        for (Map.Entry<Integer, Macro> me : macros.entrySet()) {
            int seed = me.getKey();
            Macro m = me.getValue();
            for (int cy = -2; cy <= 2; cy++) {
                for (int cx = -2; cx <= 2; cx++) {
                    for (int dir = 0; dir < 4; dir++) {
                        String key = seed + "\t" + cx + "\t" + cy + "\t" + dir;
                        Macro.Road road = m.road(cx, cy, dir);
                        List<String[]> exp = expected.getOrDefault(key, List.of());
                        if (road == null) {
                            assertTrue(exp.isEmpty(), "unexpected road " + key);
                            continue;
                        }
                        seen.add(key);
                        assertEquals(exp.size(), road.segs.size(), "segment count " + key);
                        for (int i = 0; i < exp.size(); i++) {
                            assertSeg(key + " seg " + i, exp.get(i), 5, road.segs.get(i));
                        }
                    }
                }
            }
        }
        assertEquals(expected.keySet(), seen, "road keys");
    }

    @Test
    void macroLanes() throws IOException {
        Map<String, List<String[]>> expected = grouped("macro_lanes.tsv", 4);
        Map<Integer, Macro> macros = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (String[] c : rows("macro_lanes.tsv")) {
            macros.computeIfAbsent(in(c[0]), Macro::new);
        }
        for (Map.Entry<Integer, Macro> me : macros.entrySet()) {
            int seed = me.getKey();
            Macro m = me.getValue();
            for (int cy = -2; cy <= 2; cy++) {
                for (int cx = -2; cx <= 2; cx++) {
                    Macro.Cell cell = m.cell(cx, cy);
                    for (int li = 0; li < cell.lanes.size(); li++) {
                        String key = seed + "\t" + cx + "\t" + cy + "\t" + li;
                        seen.add(key);
                        List<String[]> exp = expected.getOrDefault(key, List.of());
                        Macro.Road lane = cell.lanes.get(li);
                        assertEquals(exp.size(), lane.segs.size(), "lane segment count " + key);
                        for (int i = 0; i < exp.size(); i++) {
                            assertSeg(key + " seg " + i, exp.get(i), 5, lane.segs.get(i));
                        }
                    }
                }
            }
        }
        assertEquals(expected.keySet(), seen, "lane keys");
    }

    @Test
    void density() throws IOException {
        Map<Integer, Macro> macros = new HashMap<>();
        for (String[] c : rows("density.tsv")) {
            int seed = in(c[0]);
            Macro m = macros.computeIfAbsent(seed, Macro::new);
            assertClose("density " + seed + " " + c[1] + "," + c[2], num(c[3]), m.densityAt(num(c[1]), num(c[2])));
        }
    }

    @Test
    void streets() throws IOException {
        Map<Integer, Streets> streets = new HashMap<>();
        Map<Integer, Macro> macros = new HashMap<>();
        for (String[] c : rows("streets_nodes.tsv")) {
            int seed = in(c[0]);
            Streets st = streets.computeIfAbsent(seed, s -> new Streets(macros.computeIfAbsent(s, Macro::new)));
            int i = in(c[1]);
            int j = in(c[2]);
            String ctx = "node " + seed + " " + i + "," + j;
            Streets.Node n = st.node(i, j);
            assertClose(ctx + " x", num(c[3]), n.x);
            assertClose(ctx + " y", num(c[4]), n.y);
            assertClose(ctx + " dens", num(c[5]), n.dens);
            assertEquals(in(c[6]) != 0, n.land, ctx + " land");
            assertEquals(in(c[7]), st.deg(n), ctx + " deg");
        }
        for (String[] c : rows("streets_edges.tsv")) {
            int seed = in(c[0]);
            Streets st = streets.computeIfAbsent(seed, s -> new Streets(macros.computeIfAbsent(s, Macro::new)));
            int i = in(c[1]);
            int j = in(c[2]);
            int dir = in(c[3]);
            assertEquals(in(c[4]), st.edge(i, j, dir), "edge " + seed + " " + i + "," + j + " d" + dir);
        }
        for (String[] c : rows("streets_diag.tsv")) {
            int seed = in(c[0]);
            Streets st = streets.computeIfAbsent(seed, s -> new Streets(macros.computeIfAbsent(s, Macro::new)));
            int i = in(c[1]);
            int j = in(c[2]);
            assertEquals(in(c[3]), st.diag(i, j), "diag " + seed + " " + i + "," + j);
        }
        for (String[] c : rows("streets_quads.tsv")) {
            int seed = in(c[0]);
            Streets st = streets.computeIfAbsent(seed, s -> new Streets(macros.computeIfAbsent(s, Macro::new)));
            int i = in(c[1]);
            int j = in(c[2]);
            String ctx = "quad " + seed + " " + i + "," + j;
            Streets.Quad q = st.quad(i, j);
            assertArray(ctx + " poly", nums(c[3]), q.poly);
            assertClose(ctx + " x0", num(c[4]), q.x0);
            assertClose(ctx + " y0", num(c[5]), q.y0);
            assertClose(ctx + " x1", num(c[6]), q.x1);
            assertClose(ctx + " y1", num(c[7]), q.y1);
            assertClose(ctx + " cx", num(c[8]), q.cx);
            assertClose(ctx + " cy", num(c[9]), q.cy);
            assertClose(ctx + " dens", num(c[10]), q.dens);
            assertEquals(in(c[11]), q.kind, ctx + " kind");
            assertEquals(in(c[12]), q.zone, ctx + " zone");
            for (int k = 0; k < 4; k++) {
                assertEquals(in(c[13 + k]), q.st[k], ctx + " st" + k);
            }
            assertEquals(in(c[17]), q.hedge, ctx + " hedge");
            assertEquals(in(c[18]), q.crop, ctx + " crop");
            assertClose(ctx + " ux", num(c[19]), q.ux);
            assertClose(ctx + " uy", num(c[20]), q.uy);
            assertU32(ctx + " h", Long.parseLong(c[21]), q.h);
            assertEquals(in(c[22]) != 0, q.cvx, ctx + " cvx");
            assertEquals(in(c[23]), q.lots.size(), ctx + " lots");
        }
        for (String[] c : rows("streets_lots.tsv")) {
            int seed = in(c[0]);
            Streets st = streets.computeIfAbsent(seed, s -> new Streets(macros.computeIfAbsent(s, Macro::new)));
            String ctx = "lot " + seed + " " + c[1] + "," + c[2] + " #" + c[3];
            Streets.Lot lot = st.quad(in(c[1]), in(c[2])).lots.get(in(c[3]));
            assertU32(ctx + " id", Long.parseLong(c[4]), lot.id);
            assertEquals(in(c[5]), lot.zone, ctx + " zone");
            assertEquals(in(c[6]), lot.shape, ctx + " shape");
            assertClose(ctx + " side", num(c[7]), lot.side);
            assertClose(ctx + " front", num(c[8]), lot.front);
            assertClose(ctx + " depth", num(c[9]), lot.depth);
            assertClose(ctx + " cx", num(c[10]), lot.cx);
            assertClose(ctx + " cy", num(c[11]), lot.cy);
            assertClose(ctx + " ux", num(c[12]), lot.ux);
            assertClose(ctx + " uy", num(c[13]), lot.uy);
            assertClose(ctx + " hu", num(c[14]), lot.hu);
            assertClose(ctx + " hv", num(c[15]), lot.hv);
            assertClose(ctx + " a", num(c[16]), lot.a);
            assertClose(ctx + " b", num(c[17]), lot.b);
            assertEquals(in(c[18]), lot.su, ctx + " su");
            assertEquals(in(c[19]), lot.sv, ctx + " sv");
            assertClose(ctx + " ring", num(c[20]), lot.ring);
            assertEquals(in(c[21]), lot.col, ctx + " col");
            assertArray(ctx + " poly", nums(c[22]), lot.poly);
        }
    }

    @Test
    void tiles() throws IOException {
        Map<Integer, ReferenceWorld> worlds = new HashMap<>();
        List<String> mismatches = new ArrayList<>();
        int checked = 0;
        for (String[] c : rows("tiles.tsv")) {
            int seed = in(c[0]);
            int x = in(c[1]);
            int y = in(c[2]);
            ReferenceWorld w = worlds.computeIfAbsent(seed, ReferenceWorld::new);
            ReferenceWorld.Tile t = w.tileAt(x, y);
            checked++;
            if (t.tile() != in(c[3]) || t.variant() != in(c[4])) {
                if (mismatches.size() < 40) {
                    mismatches.add(seed + " " + x + "," + y + " expected " + c[3] + "/" + c[4]
                            + " got " + t.tile() + "/" + t.variant());
                }
            }
        }
        assertTrue(mismatches.isEmpty(), checked + " tiles checked; mismatches: " + String.join("; ", mismatches));
    }

    private static void assertSeg(String ctx, String[] c, int off, Macro.Seg s) {
        assertClose(ctx + " ax", num(c[off]), s.ax);
        assertClose(ctx + " ay", num(c[off + 1]), s.ay);
        assertClose(ctx + " dx", num(c[off + 2]), s.dx);
        assertClose(ctx + " dy", num(c[off + 3]), s.dy);
        assertClose(ctx + " il2", num(c[off + 4]), s.il2);
        assertClose(ctx + " len", num(c[off + 5]), s.len);
        assertClose(ctx + " hw", num(c[off + 6]), s.hw);
        assertEquals(in(c[off + 7]), s.cls, ctx + " cls");
        assertClose(ctx + " id", num(c[off + 8]), s.id);
        assertClose(ctx + " s0", num(c[off + 9]), s.s0);
    }

    private static Map<String, List<String[]>> grouped(String name, int keyColumns) throws IOException {
        Map<String, List<String[]>> out = new LinkedHashMap<>();
        for (String[] c : rows(name)) {
            StringBuilder key = new StringBuilder();
            for (int i = 0; i < keyColumns; i++) {
                if (i > 0) {
                    key.append('\t');
                }
                key.append(c[i]);
            }
            out.computeIfAbsent(key.toString(), k -> new ArrayList<>()).add(c);
        }
        return out;
    }

    private static List<String[]> rows(String name) throws IOException {
        try (InputStream in = GoldenTest.class.getResourceAsStream("/golden/" + name)) {
            assertNotNull(in, "missing golden " + name);
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                List<String[]> out = new ArrayList<>();
                r.lines().filter(line -> !line.isBlank()).forEach(line -> out.add(line.split("\t", -1)));
                return out;
            }
        }
    }

    private static int in(String s) {
        return Integer.parseInt(s);
    }

    private static double num(String s) {
        return Double.parseDouble(s);
    }

    private static double[] nums(String s) {
        if (s.isEmpty()) {
            return new double[0];
        }
        String[] parts = s.split(";");
        double[] out = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = Double.parseDouble(parts[i]);
        }
        return out;
    }

    private static void assertClose(String ctx, double expected, double actual) {
        assertEquals(expected, actual, EPS, ctx);
    }

    private static void assertU32(String ctx, long expected, int actual) {
        assertEquals(expected, Integer.toUnsignedLong(actual), ctx);
    }

    private static void assertArray(String ctx, double[] expected, double[] actual) {
        assertEquals(expected.length, actual.length, ctx + " length");
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], actual[i], EPS, ctx + " [" + i + "]");
        }
    }
}
