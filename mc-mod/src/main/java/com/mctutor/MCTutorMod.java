package com.mctutor;

import com.mctutor.client.ClientSettings;
import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(MCTutorMod.MOD_ID)
public class MCTutorMod
{
    public static final String MOD_ID = "mctutor";
    private static final Logger LOGGER = LogUtils.getLogger();

    public MCTutorMod(FMLJavaModLoadingContext context)
    {
        MinecraftForge.EVENT_BUS.register(this);
        context.registerConfig(ModConfig.Type.CLIENT, ClientSettings.SPEC);
        LOGGER.info("MCTutor mod loading");
    }
}
