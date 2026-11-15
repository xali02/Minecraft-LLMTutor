package com.mctutor;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import com.mctutor.agent.AgentRegistry;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(MCTutorMod.MOD_ID)
public class MCTutorMod
{
    public static final String MOD_ID = "mctutor";
    private static final Logger LOGGER = LogUtils.getLogger();

    public MCTutorMod(FMLJavaModLoadingContext context)
    {
        AgentRegistry.register(context.getModEventBus());
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("MCTutor mod loading");
    }
}
