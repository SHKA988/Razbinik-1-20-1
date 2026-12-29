package com.custom.pillagerraids;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod(PillagerRaidsMod.MOD_ID)
public class PillagerRaidsMod {
    public static final String MOD_ID = "pillagerraids";
    public static final Logger LOGGER = LogUtils.getLogger();

    public PillagerRaidsMod() {
        MinecraftForge.EVENT_BUS.register(new PillagerEventHandler());
        MinecraftForge.EVENT_BUS.register(new RaidManager());
        LOGGER.info("Pillager Gun Raids initialized.");
    }
}
