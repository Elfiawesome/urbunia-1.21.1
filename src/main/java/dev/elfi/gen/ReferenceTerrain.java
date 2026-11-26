package dev.elfi.gen;

public final class ReferenceTerrain implements Terrain {
    private final Perlin pE;
    private final Perlin pR;

    public ReferenceTerrain(int seed) {
        this.pE = new Perlin(seed ^ 0x1111);
        this.pR = new Perlin(seed ^ 0x2222);
    }

    @Override
    public double elev(double x, double y) {
        return pE.fbm(x / 1100, y / 1100, 4);
    }

    @Override
    public double river(double x, double y) {
        return Math.abs(pR.n(x / 760, y / 760) + 0.28 * pR.n(x / 210 + 50, y / 210 + 50));
    }

    @Override
    public boolean isSea(double x, double y) {
        return elev(x, y) < Macro.SEA;
    }

    @Override
    public boolean isLand(double x, double y) {
        return elev(x, y) > Macro.SEA + 0.03 && river(x, y) > Macro.RIVER_W * 1.7;
    }
}
