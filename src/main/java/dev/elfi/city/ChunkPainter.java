package dev.elfi.city;

import java.util.concurrent.atomic.AtomicBoolean;

import dev.elfi.gen.ReferenceWorld;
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

    public ChunkPainter(CityRuntime runtime, WorldGenLevel level, int chunkX, int chunkZ) {
        this.runtime = runtime;
        this.level = level;
        this.minX = chunkX << 4;
        this.minZ = chunkZ << 4;
    }

    public void paint() {
        ReferenceWorld world = runtime.newReference();
        int[] tiles = new int[256];
        int[] variants = new int[256];
        world.sample(minX, minZ, 1, 16, tiles, variants);

        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int painted = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = z * 16 + x;
                int tile = tiles[i];
                BlockState state = TilePalette.blockFor(tile, variants[i]);
                if (state == null) {
                    continue;
                }
                painted++;
                int wx = minX + x;
                int wz = minZ + z;
                int y = runtime.terrain.surfaceTopY(wx, wz);
                if (y < minY || y > maxY) {
                    continue;
                }

                int clear = TilePalette.clearAbove(tile);
                for (int dy = 1; dy <= clear && y + dy <= maxY; dy++) {
                    pos.set(wx, y + dy, wz);
                    if (!level.getBlockState(pos).isAir()) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    }
                }

                pos.set(wx, y, wz);
                level.setBlock(pos, state, 2);

                BlockState above = TilePalette.aboveFor(tile);
                if (above != null && y + 1 <= maxY) {
                    pos.set(wx, y + 1, wz);
                    level.setBlock(pos, above, 2);
                }
            }
        }
        if (painted > 0 && LOGGED.compareAndSet(false, true)) {
            urbunia.LOGGER.debug("urbunia: first painted chunk {} had {} columns", new ChunkPos(minX >> 4, minZ >> 4), painted);
        }
    }
}
