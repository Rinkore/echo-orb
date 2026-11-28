package com.echobounce.rune;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.network.EchoRadarPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EchoRadarGameTests {
    private static final Vec3 EAST = new Vec3(1, 0, 0);

    @GameTest(template = "acceptance_room", batch = "echo_radar")
    public static void radarFindsBuriedOreOnlyInsideCone(GameTestHelper test) {
        var center = new BlockPos(4, 3, 3);
        var buried = center.east(2);
        var behind = center.west(2);
        var offAxis = center.east(2).south(2);
        var beyond = center.east(9);
        test.setBlock(buried, Blocks.DEEPSLATE_DIAMOND_ORE);
        for (var direction : Direction.values()) {
            test.setBlock(buried.relative(direction), Blocks.STONE);
        }
        for (var ore : new BlockPos[]{behind, offAxis, beyond}) test.setBlock(ore, Blocks.IRON_ORE);
        var origin = Vec3.atCenterOf(test.absolutePos(center));
        var absoluteBuried = test.absolutePos(buried);
        var cone = RuneExecutor.radarCone(origin, EAST, Direction.WEST, 1.0f);
        var ores = RuneExecutor.findRadarOres(test.getLevel(), cone);
        test.assertTrue(ores.contains(absoluteBuried), "Radar must find ore completely enclosed in solid rock");
        test.assertTrue(!ores.contains(test.absolutePos(buried.west())), "Radar must not mark ordinary stone");
        for (var outside : new BlockPos[]{behind, offAxis, beyond}) {
            test.assertTrue(!ores.contains(test.absolutePos(outside)), "Radar must not mark outside the cone: " + outside);
        }
        var expanded = RuneExecutor.radarCone(origin, EAST, Direction.WEST, 1.2f);
        test.assertTrue(RuneExecutor.findRadarOres(test.getLevel(), expanded).contains(test.absolutePos(beyond)),
                "The range multiplier must extend the axial reach");
        test.assertTrue(RuneExecutor.radarSparklePosition(test.getLevel(), absoluteBuried) == null,
                "Do not spawn sparkles inside buried ore");
        test.setBlock(buried.east(), Blocks.AIR);
        var sparkle = RuneExecutor.radarSparklePosition(test.getLevel(), absoluteBuried);
        test.assertTrue(sparkle != null && BlockPos.containing(sparkle).equals(test.absolutePos(buried.east())),
                "Spawn particles in the air beside the exposed face, not inside the ore");
        test.succeed();
    }

    @GameTest(template = "acceptance_room", batch = "echo_radar")
    public static void radarCapsDenseOrePulsesAndKeepsClosestFirst(GameTestHelper test) {
        var center = new BlockPos(2, 3, 3);
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(0, -2, -2), center.offset(8, 2, 2))) {
            test.setBlock(pos, Blocks.IRON_ORE);
        }
        var absoluteCenter = test.absolutePos(center);
        var origin = Vec3.atCenterOf(absoluteCenter);
        var ores = RuneExecutor.findRadarOres(test.getLevel(), RuneExecutor.radarCone(origin, EAST, null, 1.0f));
        test.assertTrue(ores.size() == EchoRadarPacket.MAX_POSITIONS && ores.get(0).equals(absoluteCenter),
                "A dense pulse must be bounded and prefer the nearest ore");
        for (int i = 1; i < ores.size(); i++) {
            test.assertTrue(absoluteCenter.distSqr(ores.get(i - 1)) <= absoluteCenter.distSqr(ores.get(i)),
                    "Radar positions must be ordered by distance from impact");
        }
        test.succeed();
    }

    @GameTest(template = "acceptance_room", batch = "echo_radar")
    public static void radarUsesInwardFallbackAndKeepsAngleAtMaximumRange(GameTestHelper test) {
        var cone = RuneExecutor.radarCone(Vec3.ZERO, Vec3.ZERO, Direction.UP, 4.5f);
        test.assertTrue(cone.length() == 36 && cone.contains(new Vec3(24, -36, 0))
                        && !cone.contains(new Vec3(26, -36, 0)) && !cone.contains(new Vec3(0, 1, 0)),
                "At full board range the cone still has a 35 degree half-angle and points inside the struck floor");
        test.assertTrue(RuneExecutor.radarCone(Vec3.ZERO, EAST, null, Float.POSITIVE_INFINITY).length() == 36,
                "Malformed range must not bypass the work bound");
        test.succeed();
    }

    @GameTest(template = "acceptance_room", batch = "echo_radar")
    public static void bounceRadarUsesIncomingVelocityInsteadOfReflectionOrFace(GameTestHelper test) {
        var wall = new BlockPos(6, 3, 2);
        var forward = test.spawn(EntityType.PIG, new BlockPos(9, 2, 5));
        var normalOnly = test.spawn(EntityType.PIG, new BlockPos(9, 2, 1));
        var reflected = test.spawn(EntityType.PIG, new BlockPos(3, 2, 5));
        test.setBlock(wall, Blocks.STONE);
        var stats = new OrbStats();
        stats.setRuneAt(0, "echo_radar");
        stats.setMaxBounces(4);
        stats.setSpread(0);
        var start = Vec3.atCenterOf(test.absolutePos(wall)).subtract(1.0, 0, 0.6);
        var orb = new EchoBounceOrbEntity(test.getLevel(), start.x, start.y, start.z,
                test.absolutePos(wall), ItemStack.EMPTY, stats);
        orb.setDeltaMovement(1, 0, 1);
        orb.tick();
        test.assertTrue(orb.getDeltaMovement().x < 0 && orb.getDeltaMovement().z > 0,
                "The test orb must physically reflect westward from the wall");
        test.assertTrue(forward.hasEffect(MobEffects.GLOWING) && !normalOnly.hasEffect(MobEffects.GLOWING)
                        && !reflected.hasEffect(MobEffects.GLOWING),
                "Radar must scan diagonally through the wall along the original incoming velocity");
        orb.discard();
        test.succeed();
    }

    @GameTest(template = "acceptance_room", batch = "echo_radar")
    public static void timedRadarUsesMotionAtFiringPoint(GameTestHelper test) {
        var start = test.absolutePos(new BlockPos(6, 3, 3));
        var forward = test.spawn(EntityType.PIG, new BlockPos(9, 2, 3));
        var behind = test.spawn(EntityType.PIG, new BlockPos(3, 2, 3));
        var origin = Vec3.atCenterOf(start);
        var orb = new EchoBounceOrbEntity(test.getLevel(), origin.x, origin.y, origin.z,
                start, ItemStack.EMPTY, new OrbStats());
        var state = new CastState();
        state.activeRunes.add("echo_radar");
        var timer = new CompoundTag();
        timer.putInt("Ticks", 1);
        timer.put("State", state.save());
        var timers = new ListTag();
        timers.add(timer);
        var snapshot = orb.saveWithoutId(new CompoundTag());
        snapshot.getCompound("DeckEngine").put("PendingTimers", timers);
        orb.load(snapshot);
        orb.setDeltaMovement(EAST);
        orb.tick();
        test.assertTrue(forward.hasEffect(MobEffects.GLOWING) && !behind.hasEffect(MobEffects.GLOWING),
                "A timer without an impact face must scan from its current position along its current motion");
        orb.discard();
        test.succeed();
    }
}
