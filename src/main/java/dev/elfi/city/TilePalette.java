package dev.elfi.city;

import dev.elfi.gen.Tiles;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class TilePalette {
    private static final BlockState FOUNDATION = Blocks.SMOOTH_STONE.defaultBlockState();

    private TilePalette() {
    }

    public static BlockState foundation() {
        return FOUNDATION;
    }

    public static BlockState blockFor(int tile, int variant) {
        return switch (tile) {
            case Tiles.HIGHWAY -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case Tiles.HIGHWAY_LINE -> Blocks.WHITE_CONCRETE.defaultBlockState();
            case Tiles.MEDIAN -> Blocks.GRASS_BLOCK.defaultBlockState();
            case Tiles.SHOULDER -> Blocks.GRAVEL.defaultBlockState();
            case Tiles.MAIN_ROAD -> Blocks.ANDESITE.defaultBlockState();
            case Tiles.ROAD_LINE -> Blocks.YELLOW_CONCRETE.defaultBlockState();
            case Tiles.AVENUE -> Blocks.STONE_BRICKS.defaultBlockState();
            case Tiles.STREET -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case Tiles.LANE -> Blocks.DIRT_PATH.defaultBlockState();
            case Tiles.PAVEMENT -> Blocks.SMOOTH_STONE.defaultBlockState();
            case Tiles.CROSSWALK -> Blocks.WHITE_CONCRETE.defaultBlockState();
            case Tiles.BRIDGE -> Blocks.STONE_BRICKS.defaultBlockState();
            case Tiles.BRIDGE_RAIL -> Blocks.STONE_BRICK_WALL.defaultBlockState();
            case Tiles.ISLAND -> Blocks.GRASS_BLOCK.defaultBlockState();
            case Tiles.PLOT_LAWN -> Blocks.GRASS_BLOCK.defaultBlockState();
            case Tiles.PLOT_PAVED -> Blocks.SMOOTH_STONE.defaultBlockState();
            case Tiles.PLOT_YARD -> Blocks.GRAVEL.defaultBlockState();
            case Tiles.WALL -> Blocks.DEEPSLATE_TILES.defaultBlockState();
            case Tiles.FLOOR -> Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
            case Tiles.COURTYARD -> Blocks.GRASS_BLOCK.defaultBlockState();
            case Tiles.PARK -> Blocks.GRASS_BLOCK.defaultBlockState();
            case Tiles.PATH -> Blocks.DIRT_PATH.defaultBlockState();
            case Tiles.POND -> Blocks.WATER.defaultBlockState();
            case Tiles.PLAZA -> Blocks.SMOOTH_STONE.defaultBlockState();
            case Tiles.FOUNTAIN -> Blocks.WATER.defaultBlockState();
            case Tiles.PARKING -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case Tiles.PARKING_LINE -> Blocks.WHITE_CONCRETE.defaultBlockState();
            case Tiles.WHEAT -> Blocks.FARMLAND.defaultBlockState();
            case Tiles.CROP -> Blocks.FARMLAND.defaultBlockState();
            case Tiles.SOIL -> Blocks.FARMLAND.defaultBlockState();
            case Tiles.PASTURE -> Blocks.GRASS_BLOCK.defaultBlockState();
            case Tiles.HEDGE -> Blocks.OAK_LEAVES.defaultBlockState();
            default -> null;
        };
    }

    public static BlockState aboveFor(int tile) {
        return switch (tile) {
            case Tiles.WHEAT -> Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7);
            case Tiles.CROP -> Blocks.CARROTS.defaultBlockState().setValue(CropBlock.AGE, 7);
            default -> null;
        };
    }

    public static BlockState fillFor(int tile) {
        return switch (tile) {
            case Tiles.BRIDGE, Tiles.BRIDGE_RAIL, Tiles.WHEAT, Tiles.CROP,
                    Tiles.SOIL, Tiles.PASTURE, Tiles.HEDGE -> null;
            default -> FOUNDATION;
        };
    }
}
