package dev.elfi.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.elfi.city.ChunkPainter;
import dev.elfi.city.CityBiomes;
import dev.elfi.city.CityRuntime;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;

@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMixin {
    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"), cancellable = true)
    private void urbunia$cityOverlay(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, CallbackInfo ci) {
        ServerLevel server = level.getLevel();
        if (!server.dimension().equals(Level.OVERWORLD)) {
            return;
        }
        int chunkX = chunk.getPos().x;
        int chunkZ = chunk.getPos().z;
        CityRuntime runtime = CityRuntime.forLevel(server);
        if (!runtime.isUrbanChunk(chunkX, chunkZ)) {
            return;
        }
        if (!CityBiomes.apply(level, chunk)) {
            new ChunkPainter(runtime, level, chunkX, chunkZ).paint();
            ci.cancel();
        }
    }
}
