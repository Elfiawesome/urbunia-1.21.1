package dev.elfi.gen;

public final class CityGrade {
    private static final double MAX_STEP_PER_BLOCK = 1.0;

    private final HeightSource height;

    public CityGrade(HeightSource height) {
        this.height = height;
    }

    private int endpointY(double x, double z) {
        return height.groundTopY((int) Math.round(x), (int) Math.round(z));
    }

    public int segmentY(Macro.Seg seg, double t) {
        double y0 = endpointY(seg.ax, seg.ay);
        double y1 = endpointY(seg.ax + seg.dx, seg.ay + seg.dy);
        double maxDelta = seg.len * MAX_STEP_PER_BLOCK;
        double delta = y1 - y0;
        if (Math.abs(delta) > maxDelta) {
            double mid = (y0 + y1) / 2;
            double half = maxDelta / 2;
            double sign = Math.signum(delta);
            y0 = mid - sign * half;
            y1 = mid + sign * half;
        }
        return (int) Math.round(y0 + (y1 - y0) * t);
    }

    public int roadGrade(ReferenceWorld.RoadHit hit, int x, int z, boolean bridge) {
        Macro.Seg seg = hit.bestSeg();
        int y = seg != null ? segmentY(seg, hit.bestT()) : height.groundTopY(x, z);
        boolean water = bridge || height.groundTopY(x, z) < height.seaLevel();
        if (water) {
            y = Math.max(y, height.surfaceTopY(x, z));
        }
        return y;
    }

    public int padY(ReferenceWorld.RoadHit hit, int x, int z) {
        return clampToTerrain(roadGrade(hit, x, z, false), x, z, 12);
    }

    public int clampToTerrain(int grade, int x, int z, int maxDelta) {
        int surface = height.surfaceTopY(x, z);
        int min = surface - maxDelta;
        int max = surface + maxDelta;
        return grade < min ? min : grade > max ? max : grade;
    }
}
