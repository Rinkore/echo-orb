package com.echobounce;

import com.echobounce.block.RedstonePulseBlock;
import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.registry.ModBlocks;
import com.echobounce.registry.ModEntities;
import com.echobounce.rune.RuneExecutor;
import com.echobounce.rune.RuneRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NewRuneEffectsGameTests {
    @GameTest(template = "acceptance_room", batch = "new_rune_effects")
    public static void surgeMultipliesCurrentVelocityAndRespectsPhysicsLimit(GameTestHelper t) {
        BlockPos center = t.absolutePos(new BlockPos(3, 2, 3));
        Vec3 pos = Vec3.atCenterOf(center);
        var orb = new EchoBounceOrbEntity(t.getLevel(), pos.x, pos.y, pos.z, center, ItemStack.EMPTY, new OrbStats());
        Vec3 initial = new Vec3(0.8, 0.6, 0);
        orb.setDeltaMovement(initial);
        var cast = new CastState();
        cast.activeRunes.add("speed_surge");
        RuneExecutor.execute(orb, cast, pos, center, Direction.UP);
        t.assertTrue(orb.getDeltaMovement().distanceToSqr(initial.scale(1.10)) < 1e-12,
                "Surge must increase the current speed without changing its direction");
        t.assertTrue(RuneRegistry.get("speed_surge").durabilityCost() == 8, "Surge must be an expensive Main rune");
        orb.setDeltaMovement(2.45, 0, 0);
        RuneExecutor.execute(orb, cast, pos, center, Direction.UP);
        t.assertTrue(Math.abs(orb.getDeltaMovement().length() - 2.5) < 1e-9, "The universal physics cap still applies");
        t.succeed();
    }

    @GameTest(template = "acceptance_room", batch = "new_rune_effects")
    public static void pulseReusesSampleAndZeroSurvivesReload(GameTestHelper t) {
        BlockPos hit = new BlockPos(3, 2, 3);
        BlockPos center = t.absolutePos(hit);
        Vec3 pos = Vec3.atCenterOf(center);
        t.setBlock(hit, Blocks.STONE);
        for (Direction dir : Direction.values()) t.setBlock(hit.relative(dir), Blocks.AIR);
        var orb = new EchoBounceOrbEntity(t.getLevel(), pos.x, pos.y, pos.z, center, ItemStack.EMPTY, new OrbStats());
        var pulse = new CastState();
        pulse.activeRunes.add("redstone_pulse");
        RuneExecutor.execute(orb, pulse, pos, center, Direction.UP);
        t.assertBlockProperty(hit.above(), RedstonePulseBlock.POWER, 15);
        orb.setLastSampledSignal(7);
        RuneExecutor.execute(orb, pulse, pos, center, Direction.EAST);
        RuneExecutor.execute(orb, pulse, pos, center, Direction.WEST);
        t.assertBlockProperty(hit.east(), RedstonePulseBlock.POWER, 7);
        t.assertBlockProperty(hit.west(), RedstonePulseBlock.POWER, 7);
        t.assertTrue(orb.getLastSampledSignal() == 7, "Emitting a pulse must not consume the sample");
        for (Direction dir : Direction.values()) t.setBlock(hit.relative(dir), Blocks.AIR);
        var sampler = new CastState();
        sampler.activeRunes.add("redstone_signal_sampler");
        RuneExecutor.execute(orb, sampler, pos, center, Direction.UP);
        var restored = new EchoBounceOrbEntity(ModEntities.ECHO_BOUNCE_ORB.get(), t.getLevel());
        restored.load(orb.saveWithoutId(new CompoundTag()));
        RuneExecutor.execute(restored, pulse, pos, center, Direction.DOWN);
        t.assertBlockNotPresent(ModBlocks.REDSTONE_PULSE_NODE.get(), hit.below());
        t.assertTrue(restored.getRedstonePulseStrength() == 0, "A zero sample must overwrite a positive one and survive reload");
        t.succeed();
    }
}
