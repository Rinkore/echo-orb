package com.echobounce.rune;

import com.echobounce.block.GlimmerLightBlock;
import com.echobounce.block.RedstonePulseBlock;
import com.echobounce.block.TempBridgeBlock;
import com.echobounce.config.EchoOrbConfig;
import com.echobounce.engine.CastState;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.fx.OrbEffects;
import com.echobounce.fx.OrbVisuals;
import com.echobounce.network.EchoRadarPacket;
import com.echobounce.network.ModNetwork;
import com.echobounce.registry.ModBlocks;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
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
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.Tags;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;

/**
 * Executes all 19 active rune effects with territory/permission safety checks.
 */
public final class RuneExecutor {

    private static final GameProfile DEDICATED_PROFILE = new GameProfile(
            UUID.fromString("a4808136-a758-47df-89e4-870d5c7a6474"), "EchoOrbDispenser");

    private RuneExecutor() {}

    public static void execute(EchoBounceOrbEntity orb, CastState state, Vec3 pos, BlockPos hitPos, Direction face) {
        execute(orb, state, pos, hitPos, face, orb.getDeltaMovement());
    }

    public static void execute(EchoBounceOrbEntity orb, CastState state, Vec3 pos, BlockPos hitPos, Direction face,
                               Vec3 radarVelocity) {
        if (!(orb.level() instanceof ServerLevel level)) return;
        Entity owner = orb.getOwner();
        WorldPermissions permissions = new WorldPermissions(level, orb, owner);
        BlockPos center = hitPos != null ? hitPos : BlockPos.containing(pos);

        for (String runeId : state.activeRunes) {
            switch (runeId) {
                // Physical
                case "shockwave" -> doShockwave(level, orb, owner, state, pos);
                case "singularity_pull" -> doSingularityPull(level, orb, owner, state, pos);
                case "precision_mine" -> doPrecisionMine(level, permissions, state, center);

                // Spatial
                case "blink_teleport" -> doBlinkTeleport(level, owner, pos);
                case "swap_position" -> doSwapPosition(level, owner, state, pos);
                case "grapple_pull" -> doGrapplePull(level, owner, state, pos);
                case "void_platform" -> doVoidPlatform(level, permissions, state, center, face);
                case "speed_surge" -> orb.amplifyCurrentSpeed(state.powerMultiplier);

                // Exploration
                case "glimmer_beacon" -> doGlimmerBeacon(level, permissions, state, center, face);
                case "echo_radar" -> doEchoRadar(level, owner, state, pos, face, radarVelocity);

                // Redstone
                case "redstone_pulse" -> {
                    int strength = orb.getRedstonePulseStrength();
                    if (strength > 0) doRedstonePulse(level, permissions, center, face, strength, true);
                }
                case "redstone_entity_counter" -> {
                    double radius = 6.0 * state.radiusMultiplier;
                    int count = level.getEntitiesOfClass(LivingEntity.class, new AABB(pos, pos).inflate(radius),
                            living -> living.isAlive() && living.distanceToSqr(pos) <= radius * radius).size();
                    doRedstonePulse(level, permissions, center, face, Math.min(15, count), false);
                }
                case "redstone_signal_sampler" -> {
                    int strength = level.getBestNeighborSignal(center);
                    orb.setLastSampledSignal(strength);
                    level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(
                                    new org.joml.Vector3f(0.25f + 0.75f * strength / 15.0f, 0.02f, 0.02f), 0.85f),
                            pos.x, pos.y, pos.z, Math.max(1, strength), 0.12, 0.12, 0.12, 0.0);
                }
                case "mechanical_toggle" -> doMechanicalToggle(level, permissions, owner, state, center);

                // Farming
                // Life & Utility
                case "vitality_pulse" -> doVitalityPulse(level, permissions, state, center);
                case "area_harvest" -> doAreaHarvest(level, permissions, state, center);

                // Environment
                case "sponge_absorb" -> doSpongeAbsorb(level, permissions, state, center);
                case "obsidian_condense" -> doObsidianCondense(level, permissions, state, center);

                // Owner homing
                case "owner_homing" -> doOwnerHoming(orb, owner);
            }
        }

        // Magnet pickup acts as SUPPORT only for destructive MAIN runes (harvesting & mining)
        if (state.magnetPickup && (!state.oreOnly || state.activeRunes.contains("precision_mine"))
                && hasDestructiveMain(state)) {
            doMagnetPickup(level, orb, state, pos);
        }
    }

    private static boolean hasDestructiveMain(CastState state) {
        return state.activeRunes.contains("area_harvest")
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

    private record WorldPermissions(ServerLevel level, EchoBounceOrbEntity orb, Entity owner) {
        private ServerPlayer actor() {
            if (owner instanceof ServerPlayer player) return player;
            // An unresolved player owner is not a dispenser and must not borrow its identity.
            return owner == null && orb.getOwnerUuid() == null && EchoOrbConfig.allowDispenserWorldModification()
                    ? FakePlayerFactory.get(level, DEDICATED_PROFILE) : null;
        }

        private boolean canInteract(BlockPos pos, ServerPlayer player) {
            return player != null && level.isInWorldBounds(pos) && player.mayInteract(level, pos);
        }

        private boolean canBreak(BlockPos pos, BlockState state) {
            ServerPlayer player = actor();
            return canInteract(pos, player) && state.getDestroySpeed(level, pos) >= 0
                    && !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player));
        }

        private boolean place(BlockPos pos, BlockState state, BlockPos against) {
            ServerPlayer player = actor();
            if (!canInteract(pos, player) || level.captureBlockSnapshots || level.restoringBlockSnapshots) return false;

            BlockState placedAgainst = level.getBlockState(against.equals(pos) ? pos.below() : against);
            int captureIndex = level.capturedBlockSnapshots.size();
            // Forge's event reads the new state from the world. Snapshot capture stages it
            // without running onPlace or notifying neighbors until protection checks pass.
            level.captureBlockSnapshots = true;
            BlockSnapshot snapshot;
            try {
                if (!level.setBlockAndUpdate(pos, state)) return false;
                snapshot = level.capturedBlockSnapshots.get(captureIndex);
            } finally {
                level.captureBlockSnapshots = false;
                level.capturedBlockSnapshots.subList(captureIndex, level.capturedBlockSnapshots.size()).clear();
            }

            boolean allowed = false;
            try {
                allowed = !MinecraftForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(snapshot, placedAgainst, player));
            } finally {
                if (!allowed) restorePlacement(snapshot);
            }
            if (level.getBlockState(pos) != state) return false;
            BlockState replaced = snapshot.getReplacedBlock();
            state.onPlace(level, pos, replaced, false);
            level.markAndNotifyBlock(pos, level.getChunkAt(pos), replaced, state, Block.UPDATE_ALL, 512);
            return true;
        }

        private void restorePlacement(BlockSnapshot snapshot) {
            int captureIndex = level.capturedBlockSnapshots.size();
            level.restoringBlockSnapshots = true;
            // Also capture the restore: restore(true, false) alone still updates neighbor
            // shapes, and reinstating the old state would otherwise run its onPlace.
            level.captureBlockSnapshots = true;
            try {
                snapshot.restore(true, false);
            } finally {
                level.captureBlockSnapshots = false;
                level.restoringBlockSnapshots = false;
                level.capturedBlockSnapshots.subList(captureIndex, level.capturedBlockSnapshots.size()).clear();
            }
        }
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

    private static void doPrecisionMine(ServerLevel level, WorldPermissions permissions, CastState state, BlockPos target) {
        if (state.terrainProtect) return;
        ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
        if (state.silkTouch) {
            tool.enchant(Enchantments.SILK_TOUCH, 1);
        } else if (state.fortuneLevel > 0) {
            tool.enchant(Enchantments.BLOCK_FORTUNE, state.fortuneLevel);
        }

        BlockState bs = level.getBlockState(target);
        if (bs.isAir() || !bs.getFluidState().isEmpty()) return;
        if (state.oreOnly && !bs.is(Tags.Blocks.ORES)) return;
        if (!permissions.canBreak(target, bs)) return;
        ServerPlayer actor = permissions.actor();
        BlockEntity be = level.getBlockEntity(target);
        List<ItemStack> drops = Block.getDrops(bs, level, target, be, actor, tool);
        if (level.destroyBlock(target, false, actor)) {
            for (ItemStack drop : drops) Block.popResource(level, target, drop);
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

    private static void doVoidPlatform(ServerLevel level, WorldPermissions permissions, CastState state, BlockPos center, Direction face) {
        BlockPos base = face != null ? center.relative(face) : center;
        TempBridgeBlock bridgeBlock = ModBlocks.TEMP_VOID_BRIDGE.get();
        BlockState bridge = bridgeBlock.defaultBlockState().setValue(TempBridgeBlock.MANAGED, true);
        int duration = Math.round(TempBridgeBlock.DEFAULT_LIFETIME_TICKS * state.durationMultiplier);
        int r = state.radiusMultiplier > 1.3f ? 1 : 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                BlockPos p = base.offset(dx, 0, dz);
                BlockPos against = face != null ? p.relative(face.getOpposite()) : p.below();
                if (level.getBlockState(p).isAir() && permissions.place(p, bridge, against)) {
                    bridgeBlock.startLifetime(level, p, duration);
                }
            }
        }
    }

    private static void doGlimmerBeacon(ServerLevel level, WorldPermissions permissions, CastState state, BlockPos center, Direction face) {
        BlockPos target = face != null ? center.relative(face) : center;
        GlimmerLightBlock glimmerBlock = ModBlocks.GLIMMER_BEACON_BLOCK.get();
        BlockState glimmer = glimmerBlock.defaultBlockState().setValue(GlimmerLightBlock.MANAGED, true);
        if (level.getBlockState(target).isAir() && permissions.place(target, glimmer, center)) {
            int duration = Math.round(GlimmerLightBlock.DEFAULT_LIFETIME_TICKS * state.durationMultiplier);
            glimmerBlock.startLifetime(level, target, duration);
        }
    }

    private static void doEchoRadar(ServerLevel level, Entity owner, CastState state, Vec3 pos, Direction face,
                                    Vec3 radarVelocity) {
        // Show a scan pulse even when no ores are found. Offset it off the struck surface.
        Vec3 pulse = pos.add(Vec3.atLowerCornerOf((face == null ? Direction.UP : face).getNormal()).scale(0.18));
        level.sendParticles(OrbEffects.wave(OrbVisuals.Style.APPRENTICE), pulse.x, pulse.y, pulse.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.GLOW, pulse.x, pulse.y, pulse.z, 14, 0.10, 0.10, 0.10, 0.11);
        int duration = Mth.clamp(Math.round(120 * state.durationMultiplier), 1, EchoRadarPacket.MAX_DURATION);
        RadarCone cone = radarCone(pos, radarVelocity, face, state.radiusMultiplier);
        for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, cone.bounds(),
                living -> living != owner && cone.contains(living.getBoundingBox().getCenter()))) {
            le.addEffect(new MobEffectInstance(MobEffects.GLOWING, duration, 0));
        }
        var viewers = level.getPlayers(player -> player.connection != null && !(player instanceof FakePlayer)
                && player.distanceToSqr(pos) <= 32 * 32);
        if (!viewers.isEmpty()) {
            List<BlockPos> ores = findRadarOres(level, cone);
            if (!ores.isEmpty()) {
                for (BlockPos ore : ores) {
                    Vec3 sparkle = radarSparklePosition(level, ore);
                    if (sparkle != null) {
                        level.sendParticles(ParticleTypes.GLOW, sparkle.x, sparkle.y, sparkle.z, 4, 0.10, 0.10, 0.10, 0.035);
                    }
                }
                var packet = new EchoRadarPacket(level.dimension(), ores, duration);
                for (ServerPlayer viewer : viewers) {
                    ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), packet);
                }
            }
        }
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0f, 1.5f);
    }

    @org.jetbrains.annotations.Nullable
    static Vec3 radarSparklePosition(ServerLevel level, BlockPos ore) {
        for (Direction side : Direction.values()) {
            BlockPos neighbor = ore.relative(side);
            if (!level.isOutsideBuildHeight(neighbor) && level.hasChunkAt(neighbor) && level.isEmptyBlock(neighbor)) {
                return Vec3.atCenterOf(ore).add(Vec3.atLowerCornerOf(side.getNormal()).scale(0.70));
            }
        }
        return null; // Hidden ores use the through-wall outline instead of particles inside stone.
    }

    private static final double RADAR_BASE_LENGTH = 8.0;
    // A 6x6 board can hold a MAIN and at most 35 copies of +10% range.
    private static final double RADAR_MAX_LENGTH = 36.0;
    private static final double RADAR_TAN_HALF_ANGLE = Math.tan(Math.toRadians(35.0));
    private static final double RADAR_TAN_SQUARED = RADAR_TAN_HALF_ANGLE * RADAR_TAN_HALF_ANGLE;

    static RadarCone radarCone(Vec3 origin, Vec3 velocity, Direction face, float radiusMultiplier) {
        double speedSqr = velocity.lengthSqr();
        Vec3 axis = speedSqr > 1.0e-16 && Double.isFinite(speedSqr)
                ? velocity.scale(1.0 / Math.sqrt(speedSqr))
                : Vec3.atLowerCornerOf((face == null ? Direction.DOWN : face.getOpposite()).getNormal());
        double length = Float.isNaN(radiusMultiplier) ? RADAR_BASE_LENGTH
                : Mth.clamp(RADAR_BASE_LENGTH * radiusMultiplier, 0.0, RADAR_MAX_LENGTH);
        return new RadarCone(origin, axis, length);
    }

    record RadarCone(Vec3 origin, Vec3 axis, double length) {
        AABB bounds() {
            // The component-wise extent is the union of the apex and the base disk at the far end.
            Vec3 end = origin.add(axis.scale(length));
            double radius = length * RADAR_TAN_HALF_ANGLE;
            double x = radius * Math.sqrt(Math.max(0.0, 1.0 - axis.x * axis.x));
            double y = radius * Math.sqrt(Math.max(0.0, 1.0 - axis.y * axis.y));
            double z = radius * Math.sqrt(Math.max(0.0, 1.0 - axis.z * axis.z));
            return new AABB(Math.min(origin.x, end.x - x), Math.min(origin.y, end.y - y), Math.min(origin.z, end.z - z),
                    Math.max(origin.x, end.x + x), Math.max(origin.y, end.y + y), Math.max(origin.z, end.z + z));
        }

        boolean contains(Vec3 point) {
            return contains(point.x, point.y, point.z);
        }

        boolean contains(double x, double y, double z) {
            double dx = x - origin.x;
            double dy = y - origin.y;
            double dz = z - origin.z;
            double depth = dx * axis.x + dy * axis.y + dz * axis.z;
            return depth >= 0.0 && depth <= length
                    && dx * dx + dy * dy + dz * dz <= depth * depth * (1.0 + RADAR_TAN_SQUARED);
        }
    }

    private record RadarOre(BlockPos pos, double distanceSqr) {}

    static List<BlockPos> findRadarOres(ServerLevel level, RadarCone cone) {
        AABB bounds = cone.bounds();
        int minX = Mth.ceil(bounds.minX - 0.5), maxX = Mth.floor(bounds.maxX - 0.5);
        int minY = Math.max(level.getMinBuildHeight(), Mth.ceil(bounds.minY - 0.5));
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(bounds.maxY - 0.5));
        int minZ = Mth.ceil(bounds.minZ - 0.5), maxZ = Mth.floor(bounds.maxZ - 0.5);
        Comparator<RadarOre> nearestFirst = Comparator.comparingDouble(RadarOre::distanceSqr)
                .thenComparingLong(ore -> ore.pos().asLong());
        var nearest = new PriorityQueue<>(EchoRadarPacket.MAX_POSITIONS, nearestFirst.reversed());
        var pos = new BlockPos.MutableBlockPos();
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue; // Never load terrain for a scan.
                for (int x = Math.max(minX, cx << 4); x <= Math.min(maxX, (cx << 4) + 15); x++) {
                    for (int z = Math.max(minZ, cz << 4); z <= Math.min(maxZ, (cz << 4) + 15); z++) {
                        for (int y = minY; y <= maxY; y++) {
                            if (!cone.contains(x + 0.5, y + 0.5, z + 0.5)) continue;
                            double distance = cone.origin().distanceToSqr(x + 0.5, y + 0.5, z + 0.5);
                            if (nearest.size() == EchoRadarPacket.MAX_POSITIONS && distance > nearest.peek().distanceSqr()) continue;
                            if (!chunk.getBlockState(pos.set(x, y, z)).is(Tags.Blocks.ORES)) continue;
                            var ore = new RadarOre(pos.immutable(), distance);
                            if (nearest.size() < EchoRadarPacket.MAX_POSITIONS) nearest.add(ore);
                            else if (nearestFirst.compare(ore, nearest.peek()) < 0) {
                                nearest.poll();
                                nearest.add(ore);
                            }
                        }
                    }
                }
            }
        }
        return nearest.stream().sorted(nearestFirst).map(RadarOre::pos).toList();
    }

    private static void doRedstonePulse(ServerLevel level, WorldPermissions permissions, BlockPos center, Direction face,
                                        int power, boolean shortPulse) {
        BlockPos target = face != null ? center.relative(face) : center;
        BlockState pulse = ModBlocks.REDSTONE_PULSE_NODE.get().defaultBlockState()
                .setValue(RedstonePulseBlock.POWER, power).setValue(RedstonePulseBlock.SHORT_PULSE, shortPulse);
        if (level.getBlockState(target).isAir() && permissions.place(target, pulse, center)) {
            level.updateNeighborsAt(center, level.getBlockState(center).getBlock());
        }
    }

    private static void doMechanicalToggle(ServerLevel level, WorldPermissions permissions, Entity owner, CastState state, BlockPos center) {
        if (!(owner instanceof ServerPlayer player)) return;
        int r = Math.min(4, Math.max(1, (int) Math.round(2 * state.radiusMultiplier)));
        Set<BlockPos> visited = new HashSet<>();
        var half = BlockStateProperties.DOUBLE_BLOCK_HALF;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            BlockState bs = level.getBlockState(p);
            Block b = bs.getBlock();
            if (!(b instanceof LeverBlock || b instanceof ButtonBlock || b instanceof TrapDoorBlock
                    || b instanceof DoorBlock || b instanceof FenceGateBlock || b instanceof NoteBlock)) continue;

            BlockPos target = p.immutable();
            if (bs.hasProperty(half) && bs.getValue(half) == DoubleBlockHalf.UPPER) {
                target = p.below();
                bs = level.getBlockState(target);
                if (!bs.is(b) || !bs.hasProperty(half) || bs.getValue(half) != DoubleBlockHalf.LOWER) continue;
            }
            if (visited.add(target) && permissions.canInteract(target, player)) {
                bs.use(level, player, net.minecraft.world.InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(target), Direction.UP, target, false));
            }
        }
    }

    private static void doVitalityPulse(ServerLevel level, WorldPermissions permissions, CastState state, BlockPos center) {
        ServerPlayer actor = permissions.actor();
        if (actor == null) return;
        int r = Math.min(5, Math.max(2, (int) Math.round(3 * state.radiusMultiplier)));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 2, r))) {
            BlockState bs = level.getBlockState(p);
            if (bs.getBlock() instanceof BonemealableBlock growable && permissions.canInteract(p, actor)
                    && growable.isValidBonemealTarget(level, p, bs, false)) {
                if (actor instanceof FakePlayer) {
                    int result = ForgeEventFactory.onApplyBonemeal(actor, level, p, bs, new ItemStack(Items.BONE_MEAL));
                    if (result < 0) continue;
                    if (result == 0) growable.performBonemeal(level, level.random, p, bs);
                } else {
                    growable.performBonemeal(level, level.random, p, bs);
                }
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 3, 0.2, 0.2, 0.2, 0.0);
            }
        }
    }

    private static void doAreaHarvest(ServerLevel level, WorldPermissions permissions, CastState state, BlockPos center) {
        if (state.oreOnly) return;
        int r = Math.min(6, Math.max(2, (int) Math.round(4 * state.radiusMultiplier)));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 2, r))) {
            BlockState bs = level.getBlockState(p);
            if (bs.getBlock() instanceof CropBlock crop && crop.isMaxAge(bs) && permissions.canBreak(p, bs)) {
                List<ItemStack> drops = Block.getDrops(bs, level, p, null, permissions.actor(), ItemStack.EMPTY);
                if (permissions.place(p, crop.getStateForAge(0), p.below())) {
                    for (ItemStack drop : drops) Block.popResource(level, p, drop);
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

    private static void doSpongeAbsorb(ServerLevel level, WorldPermissions permissions, CastState state, BlockPos center) {
        if (state.terrainProtect || state.oreOnly) return;
        int r = Math.min(5, Math.max(2, (int) Math.round(3 * state.radiusMultiplier)));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            BlockState bs = level.getBlockState(p);
            if (!bs.getFluidState().is(FluidTags.WATER)) continue;
            BlockState drained;
            if (bs.getBlock() instanceof LiquidBlock) {
                drained = Blocks.AIR.defaultBlockState();
            } else if (bs.hasProperty(BlockStateProperties.WATERLOGGED)) {
                if (!bs.getValue(BlockStateProperties.WATERLOGGED)) continue;
                drained = bs.setValue(BlockStateProperties.WATERLOGGED, false);
            } else if (bs.getBlock() instanceof LiquidBlockContainer && !bs.blocksMotion()
                    && bs.getCollisionShape(level, p).isEmpty() && !bs.hasBlockEntity()) {
                // Replacing the plant with air clears its fluid too; destroyBlock would leave water.
                drained = Blocks.AIR.defaultBlockState();
            } else {
                continue;
            }
            if (permissions.canBreak(p, bs)) level.setBlockAndUpdate(p, drained);
        }
    }

    private static void doObsidianCondense(ServerLevel level, WorldPermissions permissions, CastState state, BlockPos center) {
        if (state.terrainProtect || state.oreOnly) return;
        int r = Math.min(4, Math.max(2, (int) Math.round(3 * state.radiusMultiplier)));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            BlockState bs = level.getBlockState(p);
            FluidState fluid = bs.getFluidState();
            if (fluid.is(FluidTags.LAVA) && permissions.canBreak(p, bs)) {
                permissions.place(p, fluid.isSource() ? Blocks.OBSIDIAN.defaultBlockState()
                        : Blocks.COBBLESTONE.defaultBlockState(), p.below());
            }
        }
    }
}
