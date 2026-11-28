package com.echobounce.client;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.fx.OrbEffects;
import com.echobounce.fx.OrbVisuals;
import com.echobounce.registry.ModEntities;
import com.echobounce.registry.ModMenus;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = EchoBounceOrbMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {

    private ClientSetup() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(ModMenus.ORB_BENCH_MENU.get(), OrbBenchScreen::new));
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.ECHO_BOUNCE_ORB.get(), EchoBounceOrbRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        for (OrbVisuals.Style style : OrbVisuals.Style.values()) {
            event.registerSpriteSet(OrbEffects.mote(style), sprites -> new EchoOrbParticle.Provider(sprites, false));
            event.registerSpriteSet(OrbEffects.wave(style), sprites -> new EchoOrbParticle.Provider(sprites, true));
        }
    }
}
