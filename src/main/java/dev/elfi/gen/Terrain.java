package dev.elfi.gen;

public interface Terrain {
    double elev(double x, double y);

    double river(double x, double y);

    boolean isSea(double x, double y);

    boolean isLand(double x, double y);
}
