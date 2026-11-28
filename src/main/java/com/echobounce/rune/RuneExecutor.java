package com.echobounce.rune;

import com.echobounce.block.RedstonePulseBlock;
import com.echobounce.engine.CastState;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.level.BlockEvent;

import java.util.List;

/**
 * Executes all 19 active rune effects with territory/permission safety checks.
 */
public final class RuneExecutor {

    private RuneExecutor() {}

    public static void execute(EchoBounceOrbEntity orb, CastState state, Vec3 pos, BlockPos hitPos, Direction face) {
        if (!(orb.level() instanceof ServerLevel level)) return;
        Entity owner = orb.getOwner();
        BlockPos center = hitPos != null ? hitPos : BlockPos.containing(pos);

        for (String runeId : state.activeRunes) {
            switch (runeId) {
                // Physical
                case "shockwave" -> doShockwave(level, orb, owner, state, pos);
                case "singularity_pull" -> doSingularityPull(level, orb, owner, state, pos);
                case "excavate_3x3" -> doExcavate(level, owner, state, center, face, 1);
                case "precision_mine" -> doExcavate(level, owner, state, center, face, 0);

                // Spatial
                case "blink_teleport" -> doBlinkTeleport(level, owner, pos);
                case "swap_position" -> doSwapPosition(level, owner, state, pos);
                case "grapple_pull" -> doGrapplePull(level, owner, state, pos);
                case "void_platform" -> doVoidPlatform(level, owner, state, center, face);
                case "time_slow" -> doTimeSlow(level, owner, state, pos);

                // Exploration
                case "glimmer_beacon" -> doGlimmerBeacon(level, owner, state, center, face);
                case "echo_radar" -> doEchoRadar(level, owner, state, pos, center);

                // Redstone
                case "redstone_pulse" -> doRedstonePulse(level, owner, center, face, 15, true);
                case "redstone_entity_counter" -> {
                    double radius = 6.0 * state.radiusMultiplier;
                    int count = level.getEntitiesOfClass(LivingEntity.class, new AABB(pos, pos).inflate(radius),
                            living -> living.isAlive() && living.distanceToSqr(pos) <= radius * radius).size();
                    doRedstonePulse(level, owner, center, face, Math.min(15, count), false);
                }
                case "redstone_signal_sampler" -> {
                    int strength = level.getBestNeighborSignal(center);
                    orb.setLastSampledSignal(strength);
                    level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(
                                    new org.joml.Vector3f(0.25f + 0.75f * strength / 15.0f, 0.02f, 0.02f), 0.85f),
                            pos.x, pos.y, pos.z, Math.max(1, strength), 0.12, 0.12, 0.12, 0.0);
                }
                case "mechanical_toggle" -> doMechanicalToggle(level, owner, state, center);

                // Farming
                // Life & Utility
                case "vitality_pulse" -> doVitalityPulse(level, owner, state, center);
                case "area_harvest" -> doAreaHarvest(level, owner, state, center);

                // Environment & Healing
                case "sponge_absorb" -> doSpongeAbsorb(level, owner, state, center);
                case "obsidian_condense" -> doObsidianCondense(level, owner, state, center);
                case "healing_wave" -> doHealingWave(level, owner, state, pos);

                // Owner homing
                case "owner_homing" -> doOwnerHoming(orb, owner);
            }
        }

        // Magnet pickup acts as SUPPORT only for destructive MAIN runes (harvesting & mining)
        if (state.magnetPickup && (!state.oreOnly || state.activeRunes.contains("precision_mine")
                || state.activeRunes.contains("excavate_3x3")) && hasDestructiveMain(state)) {
            doMagnetPickup(level, orb, state, pos);
        }
    }

    private static boolean hasDestructiveMain(CastState state) {
        return state.activeRunes.contains("area_harvest")
                || state.activeRunes.contains("excavate_3x3")
                || state.activeRunes.contains("precision_mine");
    }

    private static void doOwnerHoming(EchoBounceOrbEntity orb, Entity owner) {
        orb.enableOwnerHoming();
        Vec3 targetPos = null;
        if (owner != null && owner.isAlive() && owner.level() == orb.level()) {
            targetPos = owner.getEyePosition().subtract(0, 0.2, 0);
        } else if (orb.getSourceBlockPos() != null) {
            targetPos = Vec3.atCenterOf(orb.getSourceBlockPos());
        }
        if (targetPos != null) {
            Vec3 diff = targetPos.subtract(orb.position());
            if (diff.lengthSqr() > 0.25) {
                double speed = Math.max(0.55, orb.getDeltaMovement().length());
                Vec3 desired = diff.normalize().scale(speed);
                orb.setDeltaMovement(orb.getDeltaMovement().lerp(desired, 0.55));
            }
        }
    }

    private static boolean isImmuneToOtherOrb(EchoBounceOrbEntity sourceOrb, Entity target) {
        return target instanceof EchoBounceOrbEntity other && other != sourceOrb && other.isOrbImmune();
    }

    private static boolean isAlly(Entity owner, Entity target, CastState state) {
        if (!state.allyExempt || owner == null) return false;
        if (target == owner) return true;
        if (owner.isAlliedTo(target)) return true;
        if (target instanceof TamableAnimal tamable && owner.getUUID().equals(tamable.getOwnerUUID())) {
            return true;
        }
        return false;
    }

    private static boolean canModifyBlock(ServerLevel level, Entity owner, BlockPos pos) {
        if (!level.isInWorldBounds(pos)) return false;
        BlockState blockState = level.getBlockState(pos);
        if (blockState.getDestroySpeed(level, pos) < 0) return false;
        if (owner instanceof ServerPlayer sp) {
            if (!sp.mayInteract(level, pos)) return false;
            BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(level, pos, blockState, sp);
            if (MinecraftForge.EVENT_BUS.post(event)) {
                return false;
            }
        }
        return true;
    }

    private static boolean canPlaceBlock(ServerLevel level, Entity owner, BlockPos pos) {
        if (!level.isInWorldBounds(pos)) return false;
        if (owner instanceof ServerPlayer sp) {
            return sp.mayInteract(level, pos);
        }
        return true;
    }

    private static void doShockwave(ServerLevel level, EchoBounceOrbEntity orb, Entity owner, CastState state, Vec3 pos) {
        double radius = 4.0 * state.radiusMultiplier;
        double splitScale = orb.getSplitGeneration() <= 0 ? 1.0 : Math.pow(0.55, orb.getSplitGeneration());
        double baseForce = 1.2 * state.powerMultiplier * splitScale;
        long now = level.getGameTime();

        AABB box = new AABB(pos.x - radius, pos.y - radius, pos.z - radius, pos.x + radius, pos.y + radius, pos.z + radius);
        for (Entity e : level.getEntities(orb, box)) {
            if (isAlly(owner, e, state) || isImmuneToOtherOrb(orb, e)) continue;
            Vec3 push = e.position().subtract(pos);
            double dist = Math.sqrt(push.lengthSqr());
            if (push.lengthSqr() < 0.001) push = new Vec3(0, 1, 0);

            // Distance falloff (100% at center -> 50% at radius edge)
            double falloff = 1.0 - 0.5 * Mth.clamp(dist / Math.max(0.5, radius), 0.0, 1.0);

            // Diminishing returns when multiple shockwaves hit the same entity within 10 ticks
            var pData = e.getPersistentData();
            long lastHit = pData.getLong("echo_orb:lastShockwaveTick");
            int combo = (now - lastHit <= 10L) ? pData.getInt("echo_orb:shockwaveCombo") + 1 : 0;
            pData.putLong("echo_orb:lastShockwaveTick", now);
            pData.putInt("echo_orb:shockwaveCombo", Math.min(combo, 8));
            double comboScale = 1.0 / (1.0 + combo * 1.2);

            double effectiveForce = baseForce * falloff * comboScale;
            double lift = 0.35 * state.powerMultiplier * splitScale * falloff * comboScale;
            // Reduce shockwave push on other EchoBounceOrbEntity instances
            if (e instanceof EchoBounceOrbEntity) {
                effectiveForce *= 0.25;
                lift *= 0.25;
            }
            Vec3 impulse = push.normalize().scale(effectiveForce).add(0, lift, 0);

            Vec3 oldVel = e.getDeltaMovement();
            Vec3 newVel = oldVel.add(impulse);
            double horizSq = newVel.x * newVel.x + newVel.z * newVel.z;
            double maxHoriz = 1.6;
            if (horizSq > maxHoriz * maxHoriz) {
                double s = maxHoriz / Math.sqrt(horizSq);
                newVel = new Vec3(newVel.x * s, newVel.y, newVel.z * s);
            }
            double cappedY = Math.min(newVel.y, Math.max(oldVel.y, 0.85));
            e.setDeltaMovement(newVel.x, cappedY, newVel.z);
            e.hurtMarked = true;
        }
        level.sendParticles(ParticleTypes.EXPLOSION, pos.x, pos.y, pos.z, 2, 0.2, 0.2, 0.2, 0.0);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    private static void doSingularityPull(ServerLevel level, EchoBounceOrbEntity orb, Entity owner, CastState state, Vec3 pos) {
        double radius = 6.0 * state.radiusMultiplier;
        double pull = 0.9 * state.powerMultiplier;
        AABB box = new AABB(pos.x - radius, pos.y - radius, pos.z - radius, pos.x + radius, pos.y + radius, pos.z + radius);
        for (Entity e : level.getEntities(orb, box)) {
            if (isAlly(owner, e, state) || isImmuneToOtherOrb(orb, e)) continue;
            Vec3 dir = pos.subtract(e.position());
            if (dir.lengthSqr() > 0.1) {
                e.setDeltaMovement(e.getDeltaMovement().add(dir.normalize().scale(pull)));
                e.hurtMarked = true;
            }
        }
        level.sendParticles(ParticleTypes.PORTAL, pos.x, pos.y, pos.z, 18, 0.5, 0.5, 0.5, 0.2);
    }

    private static void doExcavate(ServerLevel level, Entity owner, CastState state, BlockPos center, Direction face, int radius) {
        if (state.terrainProtect) return;
        ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
        if (state.silkTouch) {
            tool.enchant(Enchantments.SILK_TOUCH, 1);
        } else if (state.fortuneLevel > 0) {
            tool.enchant(Enchantments.BLOCK_FORTUNE, state.fortuneLevel);
        }

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    BlockPos target = center.offset(dx, dy, dz);
                    BlockState bs = level.getBlockState(target);
                    if (bs.isAir() || !bs.getFluidState().isEmpty()) continue;
                    if (state.oreOnly && !bs.is(Tags.Blocks.ORES)) continue;
                    if (!canModifyBlock(level, owner, target)) continue;
                    BlockEntity be = level.getBlockEntity(target);
                    List<ItemStack> drops = Block.getDrops(bs, level, target, be, owner, tool);
                    level.destroyBlock(target, false, owner);
                    for (ItemStack drop : drops) {
                        Block.popResource(level, target, drop);
                    }
                }
            }
        }
    }

    private static void doBlinkTeleport(ServerLevel level, Entity owner, Vec3 pos) {
        if (owner == null) return;
        owner.fallDistance = 0.0f;
        owner.teleportTo(pos.x, pos.y + 0.3, pos.z);
        level.sendParticles(ParticleTypes.PORTAL, pos.x, pos.y + 0.5, pos.z, 20, 0.3, 0.5, 0.3, 0.1);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.1f);
    }

    private static void doSwapPosition(ServerLevel level, Entity owner, CastState state, Vec3 pos) {
        if (owner == null) return;
        double r = 4.0 * state.radiusMultiplier;
        AABB box = new AABB(pos.x - r, pos.y - r, pos.z - r, pos.x + r, pos.y + r, pos.z + r);
        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (le == owner) continue;
            double d = le.position().distanceToSqr(pos);
            if (d < best) {
                best = d;
                nearest = le;
            }
        }
        if (nearest != null) {
            Vec3 ownerPos = owner.position();
            Vec3 targetPos = nearest.position();
            owner.teleportTo(targetPos.x, targetPos.y, targetPos.z);
            nearest.teleportTo(ownerPos.x, ownerPos.y, ownerPos.z);
            level.playSound(null, targetPos.x, targetPos.y, targetPos.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.0f);
        }
    }

    private static void doGrapplePull(ServerLevel level, Entity owner, CastState state, Vec3 pos) {
        if (owner == null) return;
        Vec3 dir = pos.subtract(owner.position());
        if (dir.lengthSqr() > 0.1) {
            Vec3 impulse = dir.normalize().scale(Math.min(2.2, 1.4 * state.powerMultiplier)).add(0, 0.25, 0);
            owner.setDeltaMovement(impulse);
            owner.hurtMarked = true;
            owner.fallDistance = 0.0f;
            level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 0.8f, 1.2f);
        }
    }

    private static void doVoidPlatform(ServerLevel level, Entity owner, CastState state, BlockPos center, Direction face) {
        BlockPos base = face != null ? center.relative(face) : center;
        int r = state.radiusMultiplier > 1.3f ? 1 : 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                BlockPos p = base.offset(dx, 0, dz);
                if (level.getBlockState(p).isAir() && canPlaceBlock(level, owner, p)) {
                    level.setBlockAndUpdate(p, ModBlocks.TEMP_VOID_BRIDGE.get().defaultBlockState());
                    level.scheduleTick(p, ModBlocks.TEMP_VOID_BRIDGE.get(), Math.round(100 * state.durationMultiplier));
                }
            }
        }
    }

    private static void doTimeSlow(ServerLevel level, Entity owner, CastState state, Vec3 pos) {
        double r = 5.0 * state.radiusMultiplier;
        int duration = Math.round(80 * state.durationMultiplier);
        AABB box = new AABB(pos.x - r, pos.y - r, pos.z - r, pos.x + r, pos.y + r, pos.z + r);
        for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (isAlly(owner, le, state)) continue;
            le.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, duration, 2));
            le.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration, 1));
        }
        level.sendParticles(ParticleTypes.WITCH, pos.x, pos.y, pos.z, 15, 1.0, 0.5, 1.0, 0.02);
    }

    private static void doGlimmerBeacon(ServerLevel level, Entity owner, CastState state, BlockPos center, Direction face) {
        BlockPos target = face != null ? center.relative(face) : center;
        if (level.getBlockState(target).isAir() && canPlaceBlock(level, owner, target)) {
            level.setBlockAndUpdate(target, ModBlocks.GLIMMER_BEACON_BLOCK.get().defaultBlockState());
            level.scheduleTick(target, ModBlocks.GLIMMER_BEACON_BLOCK.get(), Math.round(600 * state.durationMultiplier));
        }
    }

    private static void doEchoRadar(ServerLevel level, Entity owner, CastState state, Vec3 pos, BlockPos center) {
        double r = 14.0 * state.radiusMultiplier;
        int duration = Math.round(120 * state.durationMultiplier);
        AABB box = new AABB(pos.x - r, pos.y - r, pos.z - r, pos.x + r, pos.y + r, pos.z + r);
        for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (le == owner) continue;
            le.addEffect(new MobEffectInstance(MobEffects.GLOWING, duration, 0));
        }
        // Ping nearby ores with particles
        int oreRadius = Math.min(8, (int) Math.round(5 * state.radiusMultiplier));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-oreRadius, -oreRadius, -oreRadius), center.offset(oreRadius, oreRadius, oreRadius))) {
            if (level.getBlockState(p).is(Tags.Blocks.ORES)) {
                level.sendParticles(ParticleTypes.GLOW, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 2, 0.2, 0.2, 0.2, 0.0);
            }
        }
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0f, 1.5f);
    }

    private static void doRedstonePulse(ServerLevel level, Entity owner, BlockPos center, Direction face,
                                        int power, boolean shortPulse) {
        BlockPos target = face != null ? center.relative(face) : center;
        Block pulse = ModBlocks.REDSTONE_PULSE_NODE.get();
        if (level.getBlockState(target).isAir() && canPlaceBlock(level, owner, target)) {
            level.setBlockAndUpdate(target, pulse.defaultBlockState().setValue(RedstonePulseBlock.POWER, power)
                    .setValue(RedstonePulseBlock.SHORT_PULSE, shortPulse));
        }
        level.updateNeighborsAt(center, level.getBlockState(center).getBlock());
    }

    private static void doMechanicalToggle(ServerLevel level, Entity owner, CastState state, BlockPos center) {
        int r = Math.min(4, Math.max(1, (int) Math.round(2 * state.radiusMultiplier)));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            BlockState bs = level.getBlockState(p);
            Block b = bs.getBlock();
            if (b instanceof LeverBlock || b instanceof ButtonBlock || b instanceof TrapDoorBlock
                    || b instanceof DoorBlock || b instanceof FenceGateBlock || b instanceof NoteBlock) {
                if (owner instanceof ServerPlayer sp && canPlaceBlock(level, owner, p)) {
                    bs.use(level, sp, net.minecraft.world.InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false));
                }
            }
        }
    }

    private static void doVitalityPulse(ServerLevel level, Entity owner, CastState state, BlockPos center) {
        int r = Math.min(5, Math.max(2, (int) Math.round(3 * state.radiusMultiplier)));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 2, r))) {
            BlockState bs = level.getBlockState(p);
            if (bs.getBlock() instanceof BonemealableBlock growable && canPlaceBlock(level, owner, p)) {
                if (growable.isValidBonemealTarget(level, p, bs, false)) {
                    growable.performBonemeal(level, level.random, p, bs);
                    level.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 3, 0.2, 0.2, 0.2, 0.0);
                }
            }
        }
    }

    private static void doAreaHarvest(ServerLevel level, Entity owner, CastState state, BlockPos center) {
        if (state.oreOnly) return;
        int r = Math.min(6, Math.max(2, (int) Math.round(4 * state.radiusMultiplier)));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 2, r))) {
            BlockState bs = level.getBlockState(p);
            if (bs.getBlock() instanceof CropBlock crop && crop.isMaxAge(bs) && canModifyBlock(level, owner, p)) {
                List<ItemStack> drops = Block.getDrops(bs, level, p, null, owner, ItemStack.EMPTY);
                level.setBlockAndUpdate(p, crop.getStateForAge(0));
                for (ItemStack drop : drops) {
                    Block.popResource(level, p, drop);
                }
            }
        }
    }

    private static void doMagnetPickup(ServerLevel level, EchoBounceOrbEntity orb, CastState state, Vec3 pos) {
        double r = 6.0 * state.radiusMultiplier;
        AABB box = new AABB(pos.x - r, pos.y - r, pos.z - r, pos.x + r, pos.y + r, pos.z + r);
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box)) {
            if (!item.isAlive() || item.getItem().isEmpty()) continue;
            orb.addCarriedItem(item.getItem().copy());
            item.discard();
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, item.getX(), item.getY(), item.getZ(), 4, 0.1, 0.1, 0.1, 0.02);
        }
    }

    private static void doSpongeAbsorb(ServerLevel level, Entity owner, CastState state, BlockPos center) {
        if (state.terrainProtect || state.oreOnly) return;
        int r = Math.min(5, Math.max(2, (int) Math.round(3 * state.radiusMultiplier)));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            BlockState bs = level.getBlockState(p);
            if (bs.getFluidState().is(Fluids.WATER) || bs.getFluidState().is(Fluids.FLOWING_WATER)) {
                if (canModifyBlock(level, owner, p)) {
                    level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static void doObsidianCondense(ServerLevel level, Entity owner, CastState state, BlockPos center) {
        if (state.terrainProtect || state.oreOnly) return;
        int r = Math.min(4, Math.max(2, (int) Math.round(3 * state.radiusMultiplier)));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            BlockState bs = level.getBlockState(p);
            if (bs.getFluidState().is(Fluids.LAVA) && canModifyBlock(level, owner, p)) {
                level.setBlockAndUpdate(p, bs.getFluidState().isSource()
                        ? Blocks.OBSIDIAN.defaultBlockState()
                        : Blocks.COBBLESTONE.defaultBlockState());
            }
        }
    }

    private static void doHealingWave(ServerLevel level, Entity owner, CastState state, Vec3 pos) {
        double r = 5.0 * state.radiusMultiplier;
        float healAmount = 4.0f * state.powerMultiplier;
        AABB box = new AABB(pos.x - r, pos.y - r, pos.z - r, pos.x + r, pos.y + r, pos.z + r);
        for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (le == owner || isAlly(owner, le, state)) {
                le.heal(healAmount);
                level.sendParticles(ParticleTypes.HEART, le.getX(), le.getEyeY(), le.getZ(), 4, 0.3, 0.3, 0.3, 0.0);
            }
        }
    }
}
