package dev.elfi.city;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import dev.elfi.gen.ReferenceWorld;
import dev.elfi.gen.Streets;
import dev.elfi.gen.Tiles;
import dev.elfi.urbunia;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class ChunkPainter {
    private static final AtomicBoolean LOGGED = new AtomicBoolean();
    private static final AtomicBoolean GRADED_LOGGED = new AtomicBoolean();

    private final CityRuntime runtime;
    private final WorldGenLevel level;
    private final int minX;
    private final int minZ;
    private final int minY;
    private final int maxY;
    private final boolean graded;

    public ChunkPainter(CityRuntime runtime, WorldGenLevel level, int chunkX, int chunkZ) {
        this.runtime = runtime;
        this.level = level;
        this.minX = chunkX << 4;
        this.minZ = chunkZ << 4;
        this.minY = level.getMinBuildHeight();
        this.maxY = level.getMaxBuildHeight() - 1;
        this.graded = runtime.isUrbanChunk(chunkX, chunkZ);
    }

    public void paint() {
        runtime.terrain.primeChunk(level, minX, minZ);
        ReferenceWorld world = runtime.newReference();
        int[] tiles = new int[256];
        int[] variants = new int[256];
        world.sampleFlat(minX, minZ, 16, tiles, variants);

        Map<Streets.Lot, Integer> padCache = new IdentityHashMap<>();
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
                int old = runtime.terrain.surfaceTopY(wx, wz);
                int top = graded ? gradedTop(world, tile, wx, wz, padCache) : old;
                if (top < minY || top > maxY) {
                    continue;
                }
                paintColumn(pos, tile, wx, wz, old, top, state);
                painted++;
            }
        }
        if (painted > 0 && LOGGED.compareAndSet(false, true)) {
            urbunia.LOGGER.debug("urbunia: first painted chunk {} had {} columns (graded={})",
                    new ChunkPos(minX >> 4, minZ >> 4), painted, graded);
        }
        if (graded && painted > 0 && GRADED_LOGGED.compareAndSet(false, true)) {
            urbunia.LOGGER.debug("urbunia: first graded chunk {} had {} columns",
                    new ChunkPos(minX >> 4, minZ >> 4), painted);
        }
    }

    private int gradedTop(ReferenceWorld world, int tile, int wx, int wz, Map<Streets.Lot, Integer> padCache) {
        if (tile == Tiles.WHEAT || tile == Tiles.CROP || tile == Tiles.SOIL
                || tile == Tiles.PASTURE || tile == Tiles.HEDGE
                || tile == Tiles.POND || tile == Tiles.FOUNTAIN) {
            return runtime.terrain.surfaceTopY(wx, wz);
        }
        ReferenceWorld.RoadHit hit = world.roadAt(wx, wz);
        Streets.Lot lot = hit.lot();
        boolean lotSurface = tile == Tiles.PLOT_LAWN || tile == Tiles.PLOT_PAVED || tile == Tiles.PLOT_YARD
                || tile == Tiles.WALL || tile == Tiles.FLOOR || tile == Tiles.COURTYARD;
        if (lotSurface && lot != null) {
            Integer pad = padCache.get(lot);
            if (pad == null) {
                int cx = (int) Math.round(lot.cx);
                int cz = (int) Math.round(lot.cy);
                pad = runtime.grade.padY(world.roadAt(lot.cx, lot.cy), cx, cz);
                padCache.put(lot, pad);
            }
            return pad;
        }
        boolean bridge = tile == Tiles.BRIDGE || tile == Tiles.BRIDGE_RAIL;
        return runtime.grade.roadGrade(hit, wx, wz, bridge);
    }

    private void paintColumn(BlockPos.MutableBlockPos pos, int tile, int wx, int wz,
                             int old, int top, BlockState state) {
        boolean field = tile == Tiles.WHEAT || tile == Tiles.CROP || tile == Tiles.SOIL
                || tile == Tiles.PASTURE || tile == Tiles.HEDGE;
        boolean water = tile == Tiles.POND || tile == Tiles.FOUNTAIN;
        boolean bridge = tile == Tiles.BRIDGE || tile == Tiles.BRIDGE_RAIL;

        if (graded && !field && !water && !bridge) {
            if (top > old) {
                BlockState foundation = TilePalette.foundation();
                for (int y = old + 1; y <= top; y++) {
                    pos.set(wx, y, wz);
                    level.setBlock(pos, foundation, 2);
                }
            } else if (top < old) {
                for (int y = top + 1; y <= old; y++) {
                    pos.set(wx, y, wz);
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }

        if (tile == Tiles.BRIDGE_RAIL) {
            pos.set(wx, top, wz);
            level.setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), 2);
            if (top + 1 <= maxY) {
                pos.set(wx, top + 1, wz);
                level.setBlock(pos, state, 2);
            }
            return;
        }

        pos.set(wx, top, wz);
        level.setBlock(pos, state, 2);
        BlockState above = TilePalette.aboveFor(tile);
        if (above != null && top + 1 <= maxY) {
            pos.set(wx, top + 1, wz);
            level.setBlock(pos, above, 2);
        }
    }
}
