package com.echobounce;

import com.echobounce.block.GlimmerLightBlock;
import com.echobounce.block.TempBridgeBlock;
import com.echobounce.config.EchoOrbConfig;
import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
import com.echobounce.engine.OrbDeckEngine;
import com.echobounce.engine.OrbRuntimeContext;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.registry.ModBlocks;
import com.echobounce.rune.RuneExecutor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EchoOrbWorldGameTests {
    private static final String TEMPLATE = "acceptance_room";

    @GameTest(template = TEMPLATE)
    public static void spongeAbsorbDrainsWithoutDestroyingWaterloggedBlocks(GameTestHelper t) {
        BlockPos center = new BlockPos(4, 2, 3);
        BlockPos stairs = center.west();
        BlockPos chest = center.north();
        BlockPos plant = center.east();
        BlockPos flowingWater = center.east(2);
        var waterlogged = BlockStateProperties.WATERLOGGED;
        t.setBlock(stairs, Blocks.OAK_STAIRS.defaultBlockState().setValue(waterlogged, true));
        t.setBlock(chest, Blocks.CHEST.defaultBlockState().setValue(waterlogged, true));
        var container = (ChestBlockEntity) t.getBlockEntity(chest);
        container.setItem(0, new ItemStack(Items.DIAMOND, 3));
        t.setBlock(center, Blocks.WATER);
        t.setBlock(flowingWater, Blocks.WATER.defaultBlockState().setValue(BlockStateProperties.LEVEL, 2));
        t.setBlock(plant.below(), Blocks.STONE);
        t.setBlock(plant, Blocks.SEAGRASS);
        t.assertBlockPresent(Blocks.SEAGRASS, plant);

        cast(t, center, null, main("sponge_absorb"));
        t.assertBlockPresent(Blocks.OAK_STAIRS, stairs);
        t.assertBlockProperty(stairs, waterlogged, false);
        t.assertBlockPresent(Blocks.CHEST, chest);
        t.assertBlockProperty(chest, waterlogged, false);
        t.assertTrue(t.getBlockEntity(chest) instanceof ChestBlockEntity dried
                        && dried.getItem(0).is(Items.DIAMOND) && dried.getItem(0).getCount() == 3,
                "Draining a waterlogged block must preserve its block entity data");
        for (BlockPos drained : new BlockPos[]{center, plant, flowingWater}) {
            t.assertTrue(t.getBlockState(drained).isAir(), "Water and seagrass must be replaced by air");
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void dispenserWorldModificationUsesCancellableFakePlayerEvents(GameTestHelper t) {
        BlockPos center = new BlockPos(3, 2, 3);
        BlockPos target = center.above();
        t.setBlock(center, Blocks.STONE);
        t.setBlock(target, Blocks.AIR);
        var setting = EchoOrbConfig.ALLOW_DISPENSER_WORLD_MODIFICATION;
        boolean previous = setting.get();
        var listener = new ProtectionProbe(t.absolutePos(center), t.absolutePos(target));
        MinecraftForge.EVENT_BUS.register(listener);
        try {
            setting.set(false);
            cast(t, center, Direction.UP, main("precision_mine"));
            cast(t, center, Direction.UP, main("void_platform"));
            t.assertBlockPresent(Blocks.STONE, center);
            t.assertTrue(t.getBlockState(target).isAir() && listener.breaks == 0 && listener.places == 0,
                    "Disabled dispenser changes must not reach the permission events");

            setting.set(true);
            cast(t, center, Direction.UP, main("precision_mine"));
            cast(t, center, Direction.UP, main("void_platform"));
            t.assertBlockPresent(Blocks.STONE, center);
            t.assertTrue(t.getBlockState(target).isAir(), "Cancelled placement must not leave a block");
            t.assertTrue(listener.breaks == 1 && listener.places == 1 && listener.breaker instanceof FakePlayer
                            && listener.breaker == listener.placer && listener.placedBridge,
                    "Both Forge events must identify the same fake player and the desired block");
        } finally {
            setting.set(previous);
            MinecraftForge.EVENT_BUS.unregister(listener);
        }
        t.succeed();
    }

    public static final class ProtectionProbe {
        private final BlockPos breakPos;
        private final BlockPos placePos;
        private int breaks;
        private int places;
        private Object breaker;
        private Object placer;
        private boolean placedBridge;

        public ProtectionProbe(BlockPos breakPos, BlockPos placePos) {
            this.breakPos = breakPos;
            this.placePos = placePos;
        }

        @SubscribeEvent
        public void onBreak(BlockEvent.BreakEvent event) {
            if (!event.getPos().equals(breakPos)) return;
            breaks++;
            breaker = event.getPlayer();
            event.setCanceled(true);
        }

        @SubscribeEvent
        public void onPlace(BlockEvent.EntityPlaceEvent event) {
            if (!event.getPos().equals(placePos)) return;
            places++;
            placer = event.getEntity();
            placedBridge = event.getPlacedBlock().is(ModBlocks.TEMP_VOID_BRIDGE.get());
            event.setCanceled(true);
        }
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 710, batch = "temporary_lifetime")
    public static void durationExtendControlsTemporaryBlockLifetime(GameTestHelper t) {
        BlockPos managedBridge = new BlockPos(2, 2, 3);
        BlockPos manualBridge = managedBridge.east();
        BlockPos managedLight = manualBridge.east();
        BlockPos manualLight = managedLight.east();
        var bridge = ModBlocks.TEMP_VOID_BRIDGE.get();
        var light = ModBlocks.GLIMMER_BEACON_BLOCK.get();
        // Keep neighboring fluid and falling blocks out of the long-running fixture.
        for (BlockPos p : BlockPos.betweenClosed(managedBridge.offset(-1, -1, -1), manualLight.offset(1, 1, 1))) {
            if (p.getY() != managedBridge.getY() || p.getZ() != managedBridge.getZ()
                    || p.getX() < managedBridge.getX() || p.getX() > manualLight.getX()) {
                t.setBlock(p, Blocks.STONE);
            } else {
                t.setBlock(p, Blocks.AIR);
            }
        }
        t.setBlock(managedBridge, Blocks.AIR);
        t.setBlock(managedLight, Blocks.AIR);
        cast(t, managedBridge, null, extended(t, "void_platform"));
        cast(t, managedLight, null, extended(t, "glimmer_beacon"));
        t.setBlock(manualBridge, bridge);
        t.setBlock(manualLight, light);
        t.assertBlockProperty(managedBridge, TempBridgeBlock.MANAGED, true);
        t.assertBlockProperty(manualBridge, TempBridgeBlock.MANAGED, false);
        t.assertBlockProperty(managedLight, GlimmerLightBlock.MANAGED, true);
        t.assertBlockProperty(manualLight, GlimmerLightBlock.MANAGED, false);
        t.runAtTickTime(99, () -> t.assertBlockPresent(bridge, manualBridge));
        t.runAtTickTime(101, () -> {
            t.assertBlockNotPresent(bridge, manualBridge);
            t.assertBlockPresent(bridge, managedBridge);
        });
        t.runAtTickTime(114, () -> t.assertBlockPresent(bridge, managedBridge));
        t.runAtTickTime(116, () -> t.assertBlockNotPresent(bridge, managedBridge));
        t.runAtTickTime(599, () -> t.assertBlockPresent(light, manualLight));
        t.runAtTickTime(601, () -> {
            t.assertBlockNotPresent(light, manualLight);
            t.assertBlockPresent(light, managedLight);
        });
        t.runAtTickTime(689, () -> t.assertBlockPresent(light, managedLight));
        t.runAtTickTime(691, () -> {
            t.assertBlockNotPresent(light, managedLight);
            t.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void obsidianCondenseDistinguishesSourceAndFlowingLava(GameTestHelper t) {
        BlockPos source = new BlockPos(3, 2, 3);
        BlockPos flowing = source.east();
        t.setBlock(source, Blocks.LAVA);
        t.setBlock(flowing, Blocks.LAVA.defaultBlockState().setValue(BlockStateProperties.LEVEL, 2));
        t.assertFalse(t.getBlockState(flowing).getFluidState().isSource(), "Fixture must contain flowing lava");
        cast(t, source, null, main("obsidian_condense"));
        t.assertBlockPresent(Blocks.OBSIDIAN, source);
        t.assertBlockPresent(Blocks.COBBLESTONE, flowing);
        t.succeed();
    }

    private static CastState main(String rune) {
        var cast = new CastState();
        cast.activeRunes.add(rune);
        return cast;
    }

    private static CastState extended(GameTestHelper t, String rune) {
        var stats = new OrbStats();
        stats.setGridSize(3);
        stats.setRuneAt(0, rune);
        stats.setRuneAt(1, "duration_extend");
        var engine = new OrbDeckEngine();
        engine.initFromStats(stats, t.getLevel().random, false);
        var cast = engine.drawBounceBlock(stats, new OrbRuntimeContext(1, 1, 64, false, 1, 0), false).get(0);
        t.assertTrue(cast.durationMultiplier == 1.15f, "Connected duration_extend must increase the node duration");
        return cast;
    }

    private static void cast(GameTestHelper t, BlockPos center, Direction face, CastState state) {
        BlockPos hit = t.absolutePos(center);
        Vec3 origin = Vec3.atCenterOf(hit);
        var orb = new EchoBounceOrbEntity(t.getLevel(), origin.x, origin.y, origin.z, hit.above(4), ItemStack.EMPTY, new OrbStats());
        RuneExecutor.execute(orb, state, origin, hit, face);
    }
}
