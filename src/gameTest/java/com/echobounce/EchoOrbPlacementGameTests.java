package com.echobounce;

import com.echobounce.block.GlimmerLightBlock;
import com.echobounce.block.TempBridgeBlock;
import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.registry.ModBlocks;
import com.echobounce.rune.RuneExecutor;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EchoOrbPlacementGameTests {
    private static final String TEMPLATE = "acceptance_room";

    @GameTest(template = TEMPLATE, timeoutTicks = 625)
    public static void cancelPlayerPlacementWithoutNotificationsOrTimers(GameTestHelper t) {
        var player = player(t);
        var fixtures = Map.of(
                new BlockPos(2, 2, 3), new Placement("void_platform", ModBlocks.TEMP_VOID_BRIDGE.get()),
                new BlockPos(4, 2, 3), new Placement("glimmer_beacon", ModBlocks.GLIMMER_BEACON_BLOCK.get()),
                new BlockPos(6, 2, 3), new Placement("redstone_pulse", ModBlocks.REDSTONE_PULSE_NODE.get()));
        Map<BlockPos, Placement> absoluteTargets = new HashMap<>();
        Set<BlockPos> notificationPositions = new HashSet<>();
        fixtures.forEach((target, placement) -> {
            t.setBlock(target.below(), Blocks.STONE);
            t.setBlock(target, Blocks.AIR);
            absoluteTargets.put(t.absolutePos(target), placement);
            notificationPositions.add(t.absolutePos(target));
            notificationPositions.add(t.absolutePos(target.below()));
        });
        var probe = new PlacementProbe(player, absoluteTargets, notificationPositions);
        MinecraftForge.EVENT_BUS.register(probe);
        try {
            fixtures.forEach((target, placement) -> cast(t, player, target.below(), Direction.UP, placement.rune(), 1.0f));
            t.assertTrue(probe.events == fixtures.size() && probe.verified.equals(absoluteTargets.keySet()),
                    "All three place events must show the correct player, placed state, and support block");
            t.assertTrue(probe.notifications == 0, "Cancelled placement must not notify redstone neighbors, including on rollback");
            assertPlacementsAbsent(t, fixtures);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(probe);
        }
        t.runAfterDelay(GlimmerLightBlock.DEFAULT_LIFETIME_TICKS + 1, () -> {
            assertPlacementsAbsent(t, fixtures);
            t.succeed();
        });
    }

    private static void assertPlacementsAbsent(GameTestHelper t, Map<BlockPos, Placement> fixtures) {
        fixtures.forEach((target, placement) -> {
            var absolute = t.absolutePos(target);
            t.assertBlockPresent(Blocks.AIR, target);
            t.assertBlockPresent(Blocks.STONE, target.below());
            t.assertTrue(t.getLevel().getBestNeighborSignal(t.absolutePos(target.below())) == 0,
                    "Cancellation must not leave a redstone signal");
            t.assertFalse(t.getLevel().getBlockTicks().hasScheduledTick(absolute, placement.block()),
                    "Cancellation must not schedule cleanup for " + placement.rune());
            t.assertTrue(t.getLevel().getBlockEntity(absolute) == null,
                    "Cancellation must not leave temporary block entity data");
        });
    }

    private record Placement(String rune, Block block) {}

    public static final class PlacementProbe {
        private final ServerPlayer player;
        private final Map<BlockPos, Placement> targets;
        private final Set<BlockPos> notificationPositions;
        private final Set<BlockPos> verified = new HashSet<>();
        private int events;
        private int notifications;

        private PlacementProbe(ServerPlayer player, Map<BlockPos, Placement> targets, Set<BlockPos> notificationPositions) {
            this.player = player;
            this.targets = targets;
            this.notificationPositions = notificationPositions;
        }

        @SubscribeEvent
        public void onPlace(BlockEvent.EntityPlaceEvent event) {
            Placement expected = targets.get(event.getPos());
            if (expected == null || event.getLevel() != player.level()) return;
            events++;
            if (event.getEntity() == player && event.getPlacedBlock().is(expected.block())
                    && event.getPlacedAgainst().is(Blocks.STONE)
                    && event.getBlockSnapshot().getReplacedBlock().isAir()) {
                verified.add(event.getPos());
            }
            event.setCanceled(true);
        }

        @SubscribeEvent
        public void onNeighbors(BlockEvent.NeighborNotifyEvent event) {
            if (event.getLevel() == player.level() && notificationPositions.contains(event.getPos())) notifications++;
        }
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 860)
    public static void replacedBridgeAndGlimmerSurviveOldTicks(GameTestHelper t) {
        ServerPlayer player = player(t);
        BlockPos bridge = new BlockPos(2, 2, 3);
        BlockPos glimmer = new BlockPos(4, 2, 3);
        int replacementDelay = 12;
        float extension = 1.35f;
        int bridgeLifetime = Math.round(TempBridgeBlock.DEFAULT_LIFETIME_TICKS * extension);
        int glimmerLifetime = Math.round(GlimmerLightBlock.DEFAULT_LIFETIME_TICKS * extension);
        var bridgeBlock = ModBlocks.TEMP_VOID_BRIDGE.get();
        var glimmerBlock = ModBlocks.GLIMMER_BEACON_BLOCK.get();
        t.setBlock(bridge, Blocks.AIR);
        t.setBlock(glimmer, Blocks.AIR);
        cast(t, player, bridge, null, "void_platform", 1.0f);
        cast(t, player, glimmer, null, "glimmer_beacon", 1.0f);
        t.assertBlockPresent(bridgeBlock, bridge);
        t.assertBlockPresent(glimmerBlock, glimmer);
        t.runAfterDelay(replacementDelay, () -> {
            t.setBlock(bridge, Blocks.AIR);
            t.setBlock(glimmer, Blocks.AIR);
            cast(t, player, bridge, null, "void_platform", extension);
            cast(t, player, glimmer, null, "glimmer_beacon", extension);
            t.assertBlockPresent(bridgeBlock, bridge);
            t.assertBlockPresent(glimmerBlock, glimmer);
        });
        t.runAfterDelay(TempBridgeBlock.DEFAULT_LIFETIME_TICKS + 1, () -> t.assertBlockPresent(bridgeBlock, bridge));
        t.runAfterDelay(replacementDelay + bridgeLifetime - 1, () -> t.assertBlockPresent(bridgeBlock, bridge));
        t.runAfterDelay(replacementDelay + bridgeLifetime + 1, () -> t.assertBlockPresent(Blocks.AIR, bridge));
        t.runAfterDelay(GlimmerLightBlock.DEFAULT_LIFETIME_TICKS + 1, () -> t.assertBlockPresent(glimmerBlock, glimmer));
        t.runAfterDelay(replacementDelay + glimmerLifetime - 1, () -> t.assertBlockPresent(glimmerBlock, glimmer));
        t.runAfterDelay(replacementDelay + glimmerLifetime + 1, () -> {
            t.assertBlockPresent(Blocks.AIR, glimmer);
            t.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void mechanicalToggleUsesBothDoorHalvesAsOneDevice(GameTestHelper t) {
        BlockPos lower = new BlockPos(4, 2, 3);
        BlockPos upper = lower.above();
        t.setBlock(lower.below(), Blocks.STONE);
        var door = Blocks.OAK_DOOR.defaultBlockState();
        var half = BlockStateProperties.DOUBLE_BLOCK_HALF;
        var open = BlockStateProperties.OPEN;
        // Place both halves before running neighbor shape updates.
        t.getLevel().setBlock(t.absolutePos(lower), door.setValue(half, DoubleBlockHalf.LOWER), Block.UPDATE_KNOWN_SHAPE);
        t.getLevel().setBlock(t.absolutePos(upper), door.setValue(half, DoubleBlockHalf.UPPER), Block.UPDATE_KNOWN_SHAPE);
        t.assertBlockProperty(lower, open, false);
        t.assertBlockProperty(upper, open, false);

        var player = player(t);
        cast(t, player, lower, null, "mechanical_toggle", 1.0f);
        t.assertBlockProperty(lower, open, true);
        t.assertBlockProperty(upper, open, true);
        cast(t, player, upper, null, "mechanical_toggle", 1.0f);
        t.assertBlockProperty(lower, open, false);
        t.assertBlockProperty(upper, open, false);
        t.succeed();
    }

    private static ServerPlayer player(GameTestHelper t) {
        return new ServerPlayer(t.getLevel().getServer(), t.getLevel(), new GameProfile(UUID.randomUUID(), "placement-test"));
    }

    private static void cast(GameTestHelper t, ServerPlayer player, BlockPos center, Direction face, String rune, float duration) {
        BlockPos hit = t.absolutePos(center);
        var orb = new EchoBounceOrbEntity(t.getLevel(), player, ItemStack.EMPTY, new OrbStats());
        var state = new CastState();
        state.activeRunes.add(rune);
        state.durationMultiplier = duration;
        RuneExecutor.execute(orb, state, Vec3.atCenterOf(hit), hit, face);
    }
}
