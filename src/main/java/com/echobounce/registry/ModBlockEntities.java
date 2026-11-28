package com.echobounce.registry;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.block.RepairPedestalBlockEntity;
import com.echobounce.block.TemporaryRuneBlockEntity;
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

    public static final RegistryObject<BlockEntityType<TemporaryRuneBlockEntity>> TEMPORARY_RUNE =
            TYPES.register("temporary_rune", () -> BlockEntityType.Builder.of(TemporaryRuneBlockEntity::new,
                    ModBlocks.TEMP_VOID_BRIDGE.get(), ModBlocks.GLIMMER_BEACON_BLOCK.get(),
                    ModBlocks.REDSTONE_PULSE_NODE.get()).build(null));

    private ModBlockEntities() {}

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }
}
