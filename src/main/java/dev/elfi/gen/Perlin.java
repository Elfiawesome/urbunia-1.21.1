package dev.elfi.gen;

public final class Perlin {
    private static final int[] GX = {1, -1, 1, -1, 1, -1, 0, 0};
    private static final int[] GY = {1, 1, -1, -1, 0, 0, 1, -1};

    private final int[] p = new int[512];

    public Perlin(int seed) {
        int[] t = new int[256];
        for (int i = 0; i < 256; i++) {
            t[i] = i;
        }
        int s = seed;
        for (int i = 255; i > 0; i--) {
            s = s * 1664525 + 1013904223;
            int j = (s >>> 8) % (i + 1);
            int tmp = t[i];
            t[i] = t[j];
            t[j] = tmp;
        }
        for (int i = 0; i < 512; i++) {
            p[i] = t[i & 255];
        }
    }

    public double n(double x, double y) {
        double xf = Math.floor(x);
        double yf = Math.floor(y);
        int X = ((int) xf) & 255;
        int Y = ((int) yf) & 255;
        double fx = x - xf;
        double fy = y - yf;
        double u = fx * fx * fx * (fx * (fx * 6 - 15) + 10);
        double v = fy * fy * fy * (fy * (fy * 6 - 15) + 10);
        int a = p[p[X] + Y] & 7;
        int b = p[p[X + 1] + Y] & 7;
        int c = p[p[X] + Y + 1] & 7;
        int d = p[p[X + 1] + Y + 1] & 7;
        double n00 = GX[a] * fx + GY[a] * fy;
        double n10 = GX[b] * (fx - 1) + GY[b] * fy;
        double n01 = GX[c] * fx + GY[c] * (fy - 1);
        double n11 = GX[d] * (fx - 1) + GY[d] * (fy - 1);
        double nx0 = n00 + u * (n10 - n00);
        double nx1 = n01 + u * (n11 - n01);
        return nx0 + v * (nx1 - nx0);
    }

    public double fbm(double x, double y, int oct) {
        double a = 1;
        double f = 1;
        double s = 0;
        double norm = 0;
        for (int i = 0; i < oct; i++) {
            s += a * n(x * f + i * 37.13, y * f + i * 91.71);
            norm += a;
            a *= 0.5;
            f *= 2;
        }
        return s / norm;
    }
}
