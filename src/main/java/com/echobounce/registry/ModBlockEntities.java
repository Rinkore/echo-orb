package com.echobounce.registry;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.block.RepairPedestalBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlockEntities {
    private static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, EchoBounceOrbMod.MOD_ID);

    public static final RegistryObject<BlockEntityType<RepairPedestalBlockEntity>> REPAIR_PEDESTAL =
            TYPES.register("repair_pedestal", () -> BlockEntityType.Builder.of(
                    RepairPedestalBlockEntity::new, ModBlocks.REPAIR_PEDESTAL.get()).build(null));

    private ModBlockEntities() {}

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }
}
