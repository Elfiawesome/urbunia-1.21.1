package dev.elfi.city;

import java.util.concurrent.atomic.AtomicBoolean;

import dev.elfi.gen.ReferenceWorld;
import dev.elfi.gen.Tiles;
import dev.elfi.urbunia;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class ChunkPainter {
    private static final AtomicBoolean LOGGED = new AtomicBoolean();

    private final CityRuntime runtime;
    private final WorldGenLevel level;
    private final int minX;
    private final int minZ;
    private final int minY;
    private final int maxY;

    public ChunkPainter(CityRuntime runtime, WorldGenLevel level, int chunkX, int chunkZ) {
        this.runtime = runtime;
        this.level = level;
        this.minX = chunkX << 4;
        this.minZ = chunkZ << 4;
        this.minY = level.getMinBuildHeight();
        this.maxY = level.getMaxBuildHeight() - 1;
    }

    public void paint() {
        runtime.terrain.primeChunk(level, minX, minZ);
        ReferenceWorld world = runtime.newReference();
        int[] tiles = new int[256];
        int[] variants = new int[256];
        world.sampleFlat(minX, minZ, 16, tiles, variants);

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int painted = 0;
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = z * 16 + x;
                int tile = tiles[i];
                BlockState state = TilePalette.blockFor(tile, variants[i]);
                if (state == null) {
                    continue;
                }
                int wx = minX + x;
                int wz = minZ + z;
                int top = runtime.terrain.surfaceTopY(wx, wz);
                if (top < minY || top > maxY) {
                    continue;
                }

                if (tile == Tiles.BRIDGE_RAIL) {
                    pos.set(wx, top, wz);
                    level.setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), 2);
                    if (top + 1 <= maxY) {
                        pos.set(wx, top + 1, wz);
                        level.setBlock(pos, state, 2);
                    }
                    painted++;
                    continue;
                }

                pos.set(wx, top, wz);
                level.setBlock(pos, state, 2);
                BlockState above = TilePalette.aboveFor(tile);
                if (above != null && top + 1 <= maxY) {
                    pos.set(wx, top + 1, wz);
                    level.setBlock(pos, above, 2);
                }
                painted++;
            }
        }

        if (painted > 0 && LOGGED.compareAndSet(false, true)) {
            urbunia.LOGGER.debug("urbunia: first painted chunk {} had {} columns",
                    new ChunkPos(minX >> 4, minZ >> 4), painted);
        }
    }
}
