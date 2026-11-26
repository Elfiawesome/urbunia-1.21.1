package dev.elfi;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.elfi.city.CityOverlayFeature;
import dev.elfi.city.CityRuntime;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;

// The value here should match an entry in the META-INF/neoforge.mods.toml file
@Mod(urbunia.MODID)
public class urbunia {
    // Define mod id in a common place for everything to reference
    public static final String MODID = "urbunia";
    // Directly reference a slf4j logger
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, MODID);

    // The constructor for the mod class is the first code that is run when your mod is loaded.
    // FML will recognize some parameter types like IEventBus or ModContainer and pass them in automatically.
    public urbunia(IEventBus modEventBus, ModContainer modContainer) {
        FEATURES.register(modEventBus);
        FEATURES.register("city_overlay", () -> new CityOverlayFeature(NoneFeatureConfiguration.CODEC));
        NeoForge.EVENT_BUS.addListener(CityRuntime::onServerStopped);
    }
}
