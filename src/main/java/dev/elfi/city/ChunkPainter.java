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
        Map<Streets.Lot, Integer> padCache = new IdentityHashMap<>();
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
                int old = runtime.terrain.surfaceTopY(wx, wz);
                boolean field = tile == Tiles.WHEAT || tile == Tiles.CROP || tile == Tiles.SOIL
                        || tile == Tiles.PASTURE || tile == Tiles.HEDGE;
                boolean waterCivic = tile == Tiles.POND || tile == Tiles.FOUNTAIN;
                boolean bridge = tile == Tiles.BRIDGE || tile == Tiles.BRIDGE_RAIL;
                boolean lotSurface = tile == Tiles.PLOT_LAWN || tile == Tiles.PLOT_PAVED || tile == Tiles.PLOT_YARD
                        || tile == Tiles.WALL || tile == Tiles.FLOOR || tile == Tiles.COURTYARD;
                int top;
                if (field || waterCivic) {
                    top = old;
                } else {
                    ReferenceWorld.RoadHit hit = world.roadAt(wx, wz);
                    Streets.Lot lot = hit.lot();
                    if (lotSurface && lot != null) {
                        Integer pad = padCache.get(lot);
                        if (pad == null) {
                            int cx = (int) Math.round(lot.cx);
                            int cz = (int) Math.round(lot.cy);
                            ReferenceWorld.RoadHit centerHit = world.roadAt(lot.cx, lot.cy);
                            pad = runtime.grade.padY(centerHit, cx, cz);
                            padCache.put(lot, pad);
                        }
                        top = pad;
                    } else {
                        top = runtime.grade.roadGrade(hit, wx, wz, bridge);
                        if (!bridge) {
                            top = runtime.grade.clampToTerrain(top, wx, wz, 12);
                        }
                    }
                }
                if (top < minY || top > maxY) {
                    continue;
                }

                int clearTo = Math.min(maxY, Math.max(old, top) + TilePalette.clearAbove(tile));
                for (int y = top + 1; y <= clearTo; y++) {
                    pos.set(wx, y, wz);
                    if (!level.getBlockState(pos).isAir()) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    }
                }

                if (!field && !waterCivic && !bridge && top > old) {
                    BlockState fill = TilePalette.fillFor(tile);
                    if (fill != null) {
                        for (int y = Math.max(minY, old + 1); y <= top; y++) {
                            pos.set(wx, y, wz);
                            level.setBlock(pos, fill, 2);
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
                    continue;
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
        if (painted > 0 && LOGGED.compareAndSet(false, true)) {
            urbunia.LOGGER.debug("urbunia: first painted chunk {} had {} columns", new ChunkPos(minX >> 4, minZ >> 4), painted);
        }
    }
}
