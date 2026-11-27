package com.echobounce.registry;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.entity.EchoBounceOrbEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModEntities {

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, EchoBounceOrbMod.MOD_ID);

    public static final RegistryObject<EntityType<EchoBounceOrbEntity>> ECHO_BOUNCE_ORB =
            ENTITIES.register("echo_orb",
                    () -> EntityType.Builder.<EchoBounceOrbEntity>of(EchoBounceOrbEntity::new, MobCategory.MISC)
                            .sized(0.35f, 0.35f)
                            .clientTrackingRange(64)
                            .updateInterval(2)
                            .build(new ResourceLocation(EchoBounceOrbMod.MOD_ID, "echo_orb").toString()));

    private ModEntities() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }
}
