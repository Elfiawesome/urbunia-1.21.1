package dev.elfi.city;

import dev.elfi.gen.Tiles;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class TilePalette {
    private TilePalette() {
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
            case Tiles.TREE -> Blocks.GRASS_BLOCK.defaultBlockState();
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
            case Tiles.PLOT_LAWN, Tiles.PLOT_PAVED, Tiles.PLOT_YARD, Tiles.COURTYARD, Tiles.PARK,
                    Tiles.PATH, Tiles.PLAZA, Tiles.PARKING, Tiles.PARKING_LINE, Tiles.TREE,
                    Tiles.POND, Tiles.FOUNTAIN -> Blocks.DIRT.defaultBlockState();
            case Tiles.BRIDGE, Tiles.BRIDGE_RAIL, Tiles.WHEAT, Tiles.CROP,
                    Tiles.SOIL, Tiles.PASTURE, Tiles.HEDGE -> null;
            default -> Blocks.STONE.defaultBlockState();
        };
    }

    public static int clearAbove(int tile) {
        return switch (tile) {
            case Tiles.WALL, Tiles.FLOOR -> 16;
            case Tiles.BRIDGE_RAIL -> 3;
            case Tiles.HIGHWAY, Tiles.HIGHWAY_LINE, Tiles.MEDIAN, Tiles.SHOULDER, Tiles.MAIN_ROAD,
                    Tiles.ROAD_LINE, Tiles.AVENUE, Tiles.STREET, Tiles.LANE, Tiles.PAVEMENT,
                    Tiles.CROSSWALK, Tiles.BRIDGE -> 12;
            case Tiles.ISLAND -> 4;
            case Tiles.PLOT_LAWN, Tiles.PLOT_PAVED, Tiles.PLOT_YARD, Tiles.COURTYARD, Tiles.PARK,
                    Tiles.PATH, Tiles.PLAZA, Tiles.PARKING, Tiles.PARKING_LINE, Tiles.TREE -> 16;
            case Tiles.POND, Tiles.FOUNTAIN -> 4;
            case Tiles.WHEAT, Tiles.CROP, Tiles.SOIL, Tiles.PASTURE, Tiles.HEDGE -> 20;
            default -> 0;
        };
    }
}
