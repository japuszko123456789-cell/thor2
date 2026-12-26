package com.thormod;

import com.thormod.config.ThorConfig;
import com.thormod.network.Net;
import com.thormod.registry.ModRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(ThorMod.ID)
public class ThorMod {
    public static final String ID = "thormod";

    public ThorMod() {
        ModRegistry.register(FMLJavaModLoadingContext.get().getModEventBus());
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, ThorConfig.SERVER_SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ThorConfig.CLIENT_SPEC);
        Net.register();
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(ID, path);
    }
}
