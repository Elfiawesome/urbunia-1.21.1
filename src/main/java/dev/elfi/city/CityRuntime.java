package dev.elfi.city;

import java.util.concurrent.ConcurrentHashMap;

import dev.elfi.gen.CityGrade;
import dev.elfi.gen.Macro;
import dev.elfi.gen.ReferenceWorld;
import dev.elfi.gen.Streets;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

public final class CityRuntime {
    private static final ConcurrentHashMap<ResourceKey<Level>, CityRuntime> BY_DIMENSION = new ConcurrentHashMap<>();

    public final long worldSeed;
    public final int seed;
    public final MinecraftTerrain terrain;
    public final Macro macro;
    public final Streets streets;
    public final CityGrade grade;

    private CityRuntime(ServerLevel level) {
        this.worldSeed = level.getSeed();
        this.seed = (int) (worldSeed ^ (worldSeed >>> 32));
        this.terrain = new MinecraftTerrain(level);
        this.macro = new Macro(seed, terrain);
        this.streets = new Streets(macro);
        this.grade = new CityGrade(terrain);
    }

    public static CityRuntime forLevel(ServerLevel level) {
        return BY_DIMENSION.computeIfAbsent(level.dimension(), key -> new CityRuntime(level));
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        BY_DIMENSION.clear();
    }

    public ReferenceWorld newReference() {
        return new ReferenceWorld(seed, macro, streets);
    }

    public boolean hasOverlayNear(int chunkX, int chunkZ) {
        int x = (chunkX << 4) + 8;
        int z = (chunkZ << 4) + 8;
        Macro.Bin bin = macro.bin(Math.floorDiv(x, Macro.BIN), Math.floorDiv(z, Macro.BIN));
        return !bin.segs.isEmpty() || !bin.setts.isEmpty() || !bin.rounds.isEmpty();
    }

    public boolean isUrbanChunk(int chunkX, int chunkZ) {
        int x = (chunkX << 4) + 8;
        int z = (chunkZ << 4) + 8;
        return macro.densityAt(x, z) > 0.02;
    }
}
