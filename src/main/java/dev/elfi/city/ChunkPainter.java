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
    private static final int MARGIN = 1;
    private static final int GRID = 16 + MARGIN * 2;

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
        ReferenceWorld world = runtime.newReference();
        int[] tiles = new int[GRID * GRID];
        int[] variants = new int[GRID * GRID];
        world.sample(minX - MARGIN, minZ - MARGIN, 1, GRID, tiles, variants);

        int[] tops = new int[GRID * GRID];
        int[] olds = new int[GRID * GRID];
        boolean[] painted = new boolean[GRID * GRID];
        boolean[] bridges = new boolean[GRID * GRID];
        BlockState[] states = new BlockState[GRID * GRID];
        Map<Streets.Lot, Integer> padCache = new IdentityHashMap<>();

        for (int gz = 0; gz < GRID; gz++) {
            for (int gx = 0; gx < GRID; gx++) {
                int gi = gz * GRID + gx;
                int wx = minX - MARGIN + gx;
                int wz = minZ - MARGIN + gz;
                BlockState state = TilePalette.blockFor(tiles[gi], variants[gi]);
                if (state == null) {
                    continue;
                }
                int old = runtime.terrain.surfaceTopY(wx, wz);
                int tile = tiles[gi];
                boolean field = tile == Tiles.WHEAT || tile == Tiles.CROP || tile == Tiles.SOIL
                        || tile == Tiles.PASTURE || tile == Tiles.HEDGE;
                boolean waterCivic = tile == Tiles.POND || tile == Tiles.FOUNTAIN;
                boolean bridge = tile == Tiles.BRIDGE || tile == Tiles.BRIDGE_RAIL;
                boolean lotSurface = tile == Tiles.PLOT_LAWN || tile == Tiles.PLOT_PAVED || tile == Tiles.PLOT_YARD
                        || tile == Tiles.WALL || tile == Tiles.FLOOR || tile == Tiles.COURTYARD || tile == Tiles.TREE;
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
                    }
                }
                if (top < minY || top > maxY) {
                    continue;
                }
                painted[gi] = true;
                bridges[gi] = bridge;
                states[gi] = state;
                tops[gi] = top;
                olds[gi] = old;
            }
        }

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int paintedCount = 0;
        for (int gz = MARGIN; gz < GRID - MARGIN; gz++) {
            for (int gx = MARGIN; gx < GRID - MARGIN; gx++) {
                int gi = gz * GRID + gx;
                int wx = minX + gx - MARGIN;
                int wz = minZ + gz - MARGIN;
                if (!painted[gi]) {
                    applyApron(pos, wx, wz, gx, gz, painted, tops);
                    continue;
                }
                paintColumn(pos, wx, wz, tiles[gi], variants[gi], olds[gi], tops[gi], states[gi], bridges[gi]);
                paintedCount++;
            }
        }

        if (paintedCount > 0 && LOGGED.compareAndSet(false, true)) {
            urbunia.LOGGER.debug("urbunia: first painted chunk {} had {} columns",
                    new ChunkPos(minX >> 4, minZ >> 4), paintedCount);
        }
    }

    private void paintColumn(BlockPos.MutableBlockPos pos, int wx, int wz, int tile, int variant,
                             int old, int top, BlockState state, boolean bridge) {
        int clearTo = Math.min(maxY, Math.max(old, top) + TilePalette.clearAbove(tile));
        for (int y = top + 1; y <= clearTo; y++) {
            pos.set(wx, y, wz);
            if (!level.getBlockState(pos).isAir()) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            }
        }

        boolean field = tile == Tiles.WHEAT || tile == Tiles.CROP || tile == Tiles.SOIL
                || tile == Tiles.PASTURE || tile == Tiles.HEDGE;
        boolean waterCivic = tile == Tiles.POND || tile == Tiles.FOUNTAIN;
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

    private void applyApron(BlockPos.MutableBlockPos pos, int wx, int wz, int gx, int gz,
                            boolean[] painted, int[] tops) {
        if (!hasPaintedNeighbor(gx, gz, painted)) {
            return;
        }
        int old = runtime.terrain.surfaceTopY(wx, wz);
        int delta = 0;
        delta = neighborDelta(gx - 1, gz, old, delta, painted, tops);
        delta = neighborDelta(gx + 1, gz, old, delta, painted, tops);
        delta = neighborDelta(gx, gz - 1, old, delta, painted, tops);
        delta = neighborDelta(gx, gz + 1, old, delta, painted, tops);
        if (delta == 0) {
            return;
        }
        int ground = runtime.terrain.groundTopY(wx, wz);
        if (ground < runtime.terrain.seaLevel() || runtime.terrain.surfaceTopY(wx, wz) > ground) {
            return;
        }
        int step = Integer.signum(delta);
        int skirt = old + step;
        if (skirt < minY || skirt > maxY) {
            return;
        }
        pos.set(wx, old, wz);
        BlockState natural = level.getBlockState(pos);
        if (natural.isAir() || !natural.getFluidState().isEmpty()) {
            return;
        }

        int clearTo = Math.min(maxY, Math.max(old, skirt) + 4);
        for (int y = Math.min(old, skirt) + 1; y <= clearTo; y++) {
            pos.set(wx, y, wz);
            if (!level.getBlockState(pos).isAir()) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        if (skirt > old) {
            for (int y = old + 1; y <= skirt; y++) {
                pos.set(wx, y, wz);
                level.setBlock(pos, Blocks.DIRT.defaultBlockState(), 2);
            }
        }
        pos.set(wx, skirt, wz);
        level.setBlock(pos, natural, 2);
    }

    private boolean hasPaintedNeighbor(int gx, int gz, boolean[] painted) {
        return paintedAt(gx - 1, gz, painted)
                || paintedAt(gx + 1, gz, painted)
                || paintedAt(gx, gz - 1, painted)
                || paintedAt(gx, gz + 1, painted);
    }

    private boolean paintedAt(int gx, int gz, boolean[] painted) {
        if (gx < 0 || gx >= GRID || gz < 0 || gz >= GRID) {
            return false;
        }
        return painted[gz * GRID + gx];
    }

    private int neighborDelta(int gx, int gz, int old, int delta, boolean[] painted, int[] tops) {
        if (gx < 0 || gx >= GRID || gz < 0 || gz >= GRID) {
            return delta;
        }
        int ni = gz * GRID + gx;
        if (!painted[ni]) {
            return delta;
        }
        int candidate = tops[ni] - old;
        return Math.abs(candidate) > Math.abs(delta) ? candidate : delta;
    }
}
