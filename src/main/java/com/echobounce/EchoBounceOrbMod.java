package com.echobounce;

import com.echobounce.config.EchoOrbConfig;
import com.echobounce.fx.OrbEffects;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.network.ModNetwork;
import com.echobounce.registry.ModBlockEntities;
import com.echobounce.registry.ModBlocks;
import com.echobounce.registry.ModCreativeTabs;
import com.echobounce.registry.ModEntities;
import com.echobounce.registry.ModItems;
import com.echobounce.registry.ModLootModifiers;
import com.echobounce.registry.ModMenus;
import com.mojang.logging.LogUtils;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(EchoBounceOrbMod.MOD_ID)
public class EchoBounceOrbMod {
    public static final String MOD_ID = "echo_orb";
    public static final Logger LOGGER = LogUtils.getLogger();

    public EchoBounceOrbMod() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, EchoOrbConfig.SPEC, "echo_orb-common.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, EchoOrbConfig.SERVER_SPEC, "echo_orb-server.toml");
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModBlocks.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModItems.register(modEventBus);
        ModEntities.register(modEventBus);
        OrbEffects.register(modEventBus);
        ModMenus.register(modEventBus);
        ModCreativeTabs.register(modEventBus);
        ModLootModifiers.register(modEventBus);
        modEventBus.addListener(this::commonSetup);
        LOGGER.info("Echo Orb initializing...");
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            ModNetwork.register();
            EchoBounceOrbItem.registerDispenserBehaviors();
        });
    }
}
