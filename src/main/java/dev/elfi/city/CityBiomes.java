package dev.elfi.city;

import java.util.concurrent.atomic.AtomicBoolean;

import dev.elfi.urbunia;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

public final class CityBiomes {
    public static final ResourceKey<Biome> CITY_SURFACE = ResourceKey.create(
            Registries.BIOME, ResourceLocation.fromNamespaceAndPath(urbunia.MODID, "city_surface"));
    private static final AtomicBoolean LOGGED = new AtomicBoolean();

    private CityBiomes() {
    }

    public static boolean apply(WorldGenLevel level, ChunkAccess chunk) {
        Registry<Biome> registry = level.registryAccess().registryOrThrow(Registries.BIOME);
        Holder<Biome> city = registry.getHolder(CITY_SURFACE).orElse(null);
        if (city == null) {
            urbunia.LOGGER.warn("Missing biome {}", CITY_SURFACE.location());
            return false;
        }

        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int[] surfaceQuart = new int[16];
        for (int qz = 0; qz < 4; qz++) {
            for (int qx = 0; qx < 4; qx++) {
                int top = Integer.MAX_VALUE;
                for (int z = 0; z < 4; z++) {
                    for (int x = 0; x < 4; x++) {
                        top = Math.min(top, chunk.getHeight(Heightmap.Types.WORLD_SURFACE,
                                baseX + qx * 4 + x, baseZ + qz * 4 + z));
                    }
                }
                surfaceQuart[qz * 4 + qx] = QuartPos.fromBlock(top);
            }
        }

        int minQx = QuartPos.fromBlock(baseX);
        int minQz = QuartPos.fromBlock(baseZ);
        BiomeResolver resolver = (x, y, z, sampler) -> {
            int lx = x - minQx;
            int lz = z - minQz;
            if (lx >= 0 && lx < 4 && lz >= 0 && lz < 4 && y >= surfaceQuart[lz * 4 + lx]) {
                return city;
            }
            return chunk.getNoiseBiome(x, y, z);
        };
        chunk.fillBiomesFromNoise(resolver, null);
        if (LOGGED.compareAndSet(false, true)) {
            urbunia.LOGGER.debug("urbunia: applied city surface biome in chunk {}", chunk.getPos());
        }
        return true;
    }
}
