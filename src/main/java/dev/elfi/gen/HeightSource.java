package dev.elfi.gen;

public interface HeightSource {
    int groundTopY(int x, int z);

    int surfaceTopY(int x, int z);

    int seaLevel();
}
