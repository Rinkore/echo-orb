package com.echobounce.registry;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.block.GlimmerLightBlock;
import com.echobounce.block.RedstonePulseBlock;
import com.echobounce.block.RepairPedestalBlock;
import com.echobounce.block.TempBridgeBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, EchoBounceOrbMod.MOD_ID);

    public static final RegistryObject<TempBridgeBlock> TEMP_VOID_BRIDGE = BLOCKS.register("temp_void_bridge",
            () -> new TempBridgeBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .strength(-1.0f, 3600000.0f)
                    .noOcclusion()
                    .lightLevel(s -> 7)
                    .sound(SoundType.AMETHYST)));

    public static final RegistryObject<GlimmerLightBlock> GLIMMER_BEACON_BLOCK = BLOCKS.register("glimmer_beacon_block",
            () -> new GlimmerLightBlock(BlockBehaviour.Properties.of()
                    .replaceable()
                    .noCollission()
                    .noOcclusion()
                    .instabreak()
                    .lightLevel(s -> 15)));

    public static final RegistryObject<Block> REDSTONE_PULSE_NODE = BLOCKS.register("redstone_pulse_node",
            () -> new RedstonePulseBlock(BlockBehaviour.Properties.of()
                    .replaceable()
                    .noCollission()
                    .noOcclusion()
                    .instabreak()));

    public static final RegistryObject<RepairPedestalBlock> REPAIR_PEDESTAL = BLOCKS.register("repair_pedestal",
            () -> new RepairPedestalBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(2.0f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    .sound(SoundType.STONE)));

    private ModBlocks() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
    }
}
