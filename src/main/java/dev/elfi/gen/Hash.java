package dev.elfi.gen;

public final class Hash {
    private Hash() {
    }

    public static int hash2i(int seed, int x, int y) {
        int h = seed;
        h = (h ^ x) * 0x9e3779b1;
        h ^= h >>> 15;
        h = (h ^ y) * 0x85ebca6b;
        h ^= h >>> 13;
        h = h * 0xc2b2ae35;
        h ^= h >>> 16;
        return h;
    }

    public static double rnd(int seed, int x, int y) {
        return Integer.toUnsignedLong(hash2i(seed, x, y)) / 4294967296.0;
    }

    public static int strSeed(String str) {
        int h = 0x811c9dc5;
        for (int i = 0; i < str.length(); i++) {
            h = (h ^ str.charAt(i)) * 16777619;
        }
        return h;
    }

    public static int umod(int value, int mod) {
        return (int) (Integer.toUnsignedLong(value) % mod);
    }

    public static long u32(int value) {
        return Integer.toUnsignedLong(value);
    }
}
