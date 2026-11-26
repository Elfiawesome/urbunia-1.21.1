package dev.elfi.gen;

public interface Terrain {
    double elev(double x, double y);

    double river(double x, double y);

    boolean isSea(double x, double y);

    boolean isLand(double x, double y);

    default double continentalness(double x, double z) {
        return 0.0;
    }

    default double erosion(double x, double z) {
        return 0.0;
    }

    default double weirdness(double x, double z) {
        return 0.0;
    }
}
