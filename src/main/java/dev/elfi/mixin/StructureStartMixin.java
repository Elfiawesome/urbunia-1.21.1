package dev.elfi.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.elfi.city.CityRuntime;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;

@Mixin(StructureStart.class)
public abstract class StructureStartMixin {
    @Inject(method = "placeInChunk", at = @At("HEAD"), cancellable = true)
    private void urbunia$skipSurfaceStructures(WorldGenLevel level, StructureManager structureManager,
                                               ChunkGenerator generator, RandomSource random, BoundingBox box,
                                               ChunkPos chunkPos, CallbackInfo ci) {
        StructureStart self = (StructureStart) (Object) this;
        if (self.getStructure().step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
            return;
        }
        ServerLevel server = level.getLevel();
        if (!server.dimension().equals(Level.OVERWORLD)) {
            return;
        }
        if (CityRuntime.forLevel(server).isUrbanChunk(chunkPos.x, chunkPos.z)) {
            ci.cancel();
        }
    }
}
