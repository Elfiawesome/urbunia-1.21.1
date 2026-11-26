package dev.elfi.city;

import java.util.concurrent.ConcurrentHashMap;

import dev.elfi.gen.HeightSource;
import dev.elfi.gen.Macro;
import dev.elfi.gen.Terrain;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;

public final class MinecraftTerrain implements Terrain, HeightSource {
    private static final int MAX_CACHE = 1_000_000;

    private final ServerLevel level;
    private final ChunkGenerator generator;
    private final RandomState randomState;
    private final NoiseRouter router;
    private final int seaLevel;
    private final ConcurrentHashMap<Long, Integer> groundCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Integer> surfaceCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Climate> climateCache = new ConcurrentHashMap<>();

    public MinecraftTerrain(ServerLevel level) {
        this.level = level;
        this.generator = level.getChunkSource().getGenerator();
        this.randomState = level.getChunkSource().randomState();
        this.router = randomState.router();
        this.seaLevel = generator.getSeaLevel();
    }

    public int seaLevel() {
        return seaLevel;
    }

    public void primeChunk(WorldGenLevel world, int minX, int minZ) {
        if (groundCache.size() > MAX_CACHE) {
            groundCache.clear();
        }
        if (surfaceCache.size() > MAX_CACHE) {
            surfaceCache.clear();
        }
        for (int z = minZ; z < minZ + 16; z++) {
            for (int x = minX; x < minX + 16; x++) {
                long key = key(x, z);
                groundCache.put(key, world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1);
                surfaceCache.put(key, world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1);
            }
        }
    }

    public int groundTopY(int x, int z) {
        Long key = key(x, z);
        Integer cached = groundCache.get(key);
        if (cached != null) {
            return cached;
        }
        if (groundCache.size() > MAX_CACHE) {
            groundCache.clear();
        }
        int height = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, randomState) - 1;
        groundCache.put(key, height);
        return height;
    }

    public int surfaceTopY(int x, int z) {
        Long key = key(x, z);
        Integer cached = surfaceCache.get(key);
        if (cached != null) {
            return cached;
        }
        if (surfaceCache.size() > MAX_CACHE) {
            surfaceCache.clear();
        }
        int height = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, randomState) - 1;
        surfaceCache.put(key, height);
        return height;
    }

    @Override
    public double elev(double x, double y) {
        int ground = groundTopY((int) Math.floor(x), (int) Math.floor(y));
        return Macro.SEA + (ground - seaLevel) / 128.0;
    }

    @Override
    public double river(double x, double y) {
        return 1.0;
    }

    @Override
    public boolean isSea(double x, double y) {
        return groundTopY((int) Math.floor(x), (int) Math.floor(y)) < seaLevel;
    }

    @Override
    public boolean isLand(double x, double y) {
        return elev(x, y) > Macro.SEA + 0.03;
    }

    @Override
    public double continentalness(double x, double z) {
        return climate(x, z).continentalness();
    }

    @Override
    public double erosion(double x, double z) {
        return climate(x, z).erosion();
    }

    @Override
    public double weirdness(double x, double z) {
        return climate(x, z).weirdness();
    }

    private Climate climate(double x, double z) {
        int ix = (int) Math.floor(x);
        int iz = (int) Math.floor(z);
        Long key = key(ix, iz);
        Climate cached = climateCache.get(key);
        if (cached != null) {
            return cached;
        }
        if (climateCache.size() > MAX_CACHE) {
            climateCache.clear();
        }
        DensityFunction.SinglePointContext context = new DensityFunction.SinglePointContext(ix, seaLevel, iz);
        Climate climate = new Climate(
                router.continents().compute(context),
                router.erosion().compute(context),
                router.ridges().compute(context));
        climateCache.put(key, climate);
        return climate;
    }

    private record Climate(double continentalness, double erosion, double weirdness) {
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
