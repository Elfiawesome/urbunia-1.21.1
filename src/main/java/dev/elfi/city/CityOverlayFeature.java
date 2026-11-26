package dev.elfi.city;

import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

public final class CityOverlayFeature extends Feature<NoneFeatureConfiguration> {
    public CityOverlayFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        ServerLevel server = level.getLevel();
        if (!server.dimension().equals(Level.OVERWORLD)) {
            return false;
        }
        BlockPos origin = context.origin();
        CityRuntime runtime = CityRuntime.forLevel(server);
        new ChunkPainter(runtime, level, origin.getX() >> 4, origin.getZ() >> 4).paint();
        return true;
    }
}
