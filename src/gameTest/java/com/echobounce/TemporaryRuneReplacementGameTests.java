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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TemporaryRuneReplacementGameTests {
    private static final String TEMPLATE = "acceptance_room";
    private static final BlockPos TARGET = new BlockPos(3, 2, 3);
    private static final int REPLACE_AT = 2;

    @GameTest(template = TEMPLATE, timeoutTicks = 150)
    public static void bridgeLongToShort(GameTestHelper t) {
        lifetime(t, "void_platform", ModBlocks.TEMP_VOID_BRIDGE.get(), TempBridgeBlock.DEFAULT_LIFETIME_TICKS, true);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 150)
    public static void bridgeShortToLong(GameTestHelper t) {
        lifetime(t, "void_platform", ModBlocks.TEMP_VOID_BRIDGE.get(), TempBridgeBlock.DEFAULT_LIFETIME_TICKS, false);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 830)
    public static void glimmerLongToShort(GameTestHelper t) {
        lifetime(t, "glimmer_beacon", ModBlocks.GLIMMER_BEACON_BLOCK.get(), GlimmerLightBlock.DEFAULT_LIFETIME_TICKS, true);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 830)
    public static void glimmerShortToLong(GameTestHelper t) {
        lifetime(t, "glimmer_beacon", ModBlocks.GLIMMER_BEACON_BLOCK.get(), GlimmerLightBlock.DEFAULT_LIFETIME_TICKS, false);
    }

    private static void lifetime(GameTestHelper t, String rune, Block block, int base, boolean longFirst) {
        var player = prepare(t);
        float first = longFirst ? 1.35f : 1f;
        float second = longFirst ? 1f : 1.35f;
        cast(t, player, rune, first);
        t.assertBlockPresent(block, TARGET);
        t.runAfterDelay(REPLACE_AT, () -> {
            t.setBlock(TARGET, Blocks.AIR);
            cast(t, player, rune, second);
            t.assertBlockPresent(block, TARGET);
        });
        int oldDeadline = Math.round(base * first);
        int newDeadline = REPLACE_AT + Math.round(base * second);
        if (oldDeadline < newDeadline) {
            t.runAfterDelay(oldDeadline, () -> t.assertBlockPresent(block, TARGET));
        }
        t.runAfterDelay(newDeadline - 1, () -> t.assertBlockPresent(block, TARGET));
        t.runAfterDelay(newDeadline, () -> {
            t.assertBlockPresent(Blocks.AIR, TARGET);
            t.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void pulseTwentyToFour(GameTestHelper t) {
        pulse(t, false);
    }

    @GameTest(template = TEMPLATE)
    public static void pulseFourToTwenty(GameTestHelper t) {
        pulse(t, true);
    }

    private static void pulse(GameTestHelper t, boolean shortFirst) {
        var player = prepare(t);
        // Exactly one stationary living entity within the counter's reduced two-block radius.
        var stand = t.spawn(EntityType.ARMOR_STAND, TARGET.north());
        stand.setNoGravity(true);
        String strong = "redstone_pulse", weak = "redstone_entity_counter";
        int before = shortFirst ? 15 : 1;
        int after = shortFirst ? 1 : 15;
        int deadline = REPLACE_AT + (shortFirst ? 20 : 4);
        assertSignal(t, 0);
        cast(t, player, shortFirst ? strong : weak, 1f);
        assertSignal(t, before);
        t.runAfterDelay(REPLACE_AT, () -> {
            assertSignal(t, before);
            t.setBlock(TARGET, Blocks.AIR);
            assertSignal(t, 0);
            cast(t, player, shortFirst ? weak : strong, 1f);
            assertSignal(t, after);
        });
        if (shortFirst) t.runAfterDelay(4, () -> assertSignal(t, after));
        t.runAfterDelay(deadline - 1, () -> assertSignal(t, after));
        t.runAfterDelay(deadline, () -> {
            t.assertBlockPresent(Blocks.AIR, TARGET);
            assertSignal(t, 0);
            t.succeed();
        });
    }

    private static void assertSignal(GameTestHelper t, int expected) {
        int actual = t.getLevel().getBestNeighborSignal(t.absolutePos(TARGET.east()));
        t.assertTrue(actual == expected, "Neighbor expected signal " + expected + " but read " + actual);
    }

    private static ServerPlayer prepare(GameTestHelper t) {
        t.setBlock(TARGET.below(), Blocks.STONE);
        t.setBlock(TARGET, Blocks.AIR);
        return new ServerPlayer(t.getLevel().getServer(), t.getLevel(), new GameProfile(UUID.randomUUID(), "lifetime-test"));
    }

    private static void cast(GameTestHelper t, ServerPlayer player, String rune, float duration) {
        BlockPos surface = t.absolutePos(TARGET.below());
        var orb = new EchoBounceOrbEntity(t.getLevel(), player, ItemStack.EMPTY, new OrbStats());
        var state = new CastState();
        state.activeRunes.add(rune);
        state.durationMultiplier = duration;
        state.radiusMultiplier = 1f / 3f;
        RuneExecutor.execute(orb, state, Vec3.atCenterOf(surface), surface, Direction.UP);
    }
}
