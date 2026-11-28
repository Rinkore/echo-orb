package com.echobounce.entity;

import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
import com.echobounce.engine.OrbDeckEngine;
import com.echobounce.engine.OrbRuntimeContext;
import com.echobounce.fx.OrbEffects;
import com.echobounce.fx.OrbVisuals;
import com.echobounce.registry.ModEntities;
import com.echobounce.rune.RuneExecutor;
import com.echobounce.safety.OrbRecoverySavedData;
import com.echobounce.safety.OrbTethers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Programmable bouncing orb entity with Noita deck engine, dynamic hitbox,
 * 5 recovery modes, anti-loss insurance, magnet item storage, and split safety.
 */
public class EchoBounceOrbEntity extends Projectile {

    private static final EntityDataAccessor<Float> DATA_HITBOX_SIZE =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_RING_COLOR =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_RETURNING =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_HOVERING =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Integer> DATA_VISUAL_VARIANT =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.INT);

    private static final double MAX_SPEED = 2.5;
    private static final int MIN_BOUNCE_INTERVAL = 2;
    private static final int MAX_SPLIT_GENERATION = 2;

    private ItemStack sourceStack = ItemStack.EMPTY;
    private OrbStats stats = new OrbStats();
    private final OrbDeckEngine deckEngine = new OrbDeckEngine();
    private final List<ItemStack> carriedItems = new ArrayList<>();
    private final List<UUID> childOrbUuids = new ArrayList<>();
    private final Set<Integer> launchedNestedSlots = new HashSet<>();

    private int bounceCount = 0;
    private int spentNestedBounces = 0;
    private int lastSampledSignal = 0;
    private int splitGeneration = 0;
    private UUID parentOrbUuid = null;
    private UUID rootOrbUuid = null;
    private long lastBounceTick = -100L;
    private int hoverTicksRemaining = 0;
    private Vec3 savedHoverVelocity = Vec3.ZERO;
    private int phaseThroughTicks = 0;
    private boolean homingActive = false;
    private UUID impactTargetUuid;
    private boolean ownerHomingActive = false;
    private boolean trackMotherActive = false;
    private boolean groundHugActive = false;
    private boolean orbImmune = false;
    private boolean recoveredSafely = false;
    private boolean recoveryStarted;
    private boolean trackedCount = false;
    @Nullable
    private BlockPos sourceBlockPos = null;
    @Nullable
    private ResourceKey<Level> sourceDimension = null;

    public EchoBounceOrbEntity(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
        this.noPhysics = false;
    }

    public EchoBounceOrbEntity(Level level, LivingEntity owner, ItemStack sourceStack, OrbStats stats) {
        this(ModEntities.ECHO_BOUNCE_ORB.get(), level);
        this.setOwner(owner);
        this.setPos(owner.getX(), owner.getEyeY() - 0.15, owner.getZ());
        initFromStatsAndStack(sourceStack, stats);
    }

    public EchoBounceOrbEntity(Level level, double x, double y, double z, BlockPos sourceBlockPos, ItemStack sourceStack, OrbStats stats) {
        this(ModEntities.ECHO_BOUNCE_ORB.get(), level);
        this.setPos(x, y, z);
        this.sourceBlockPos = sourceBlockPos.immutable();
        this.sourceDimension = level.dimension();
        initFromStatsAndStack(sourceStack, stats);
    }

    private void initFromStatsAndStack(ItemStack sourceStack, OrbStats stats) {
        this.sourceStack = sourceStack.copy();
        this.entityData.set(DATA_VISUAL_VARIANT, OrbVisuals.variantOf(sourceStack));
        this.stats = stats;
        this.deckEngine.initFromStats(stats, level().random, false);
        this.orbImmune = this.deckEngine.hasModifier("mod_orb_immune");
        this.groundHugActive = this.deckEngine.hasModifier("ground_hug");

        this.entityData.set(DATA_HITBOX_SIZE, stats.getHitboxSize());
        this.entityData.set(DATA_RING_COLOR, deckEngine.peekNextRuneColor(stats));
        this.refreshDimensions();
    }

    public void launchFromPlayer(LivingEntity shooter, OrbStats stats) {
        launchInDirection(shooter.getLookAngle(), stats);
        Vec3 shooterVel = shooter.getDeltaMovement();
        Vec3 inherited = new Vec3(shooterVel.x, shooter.onGround() ? 0.0 : shooterVel.y, shooterVel.z);
        Vec3 combined = this.getDeltaMovement().add(inherited);
        if (combined.length() > MAX_SPEED) {
            combined = combined.normalize().scale(MAX_SPEED);
        }
        this.setDeltaMovement(combined);
    }

    public void launchInDirection(Vec3 direction, OrbStats stats) {
        double speed = Mth.clamp(stats.getLaunchSpeed(), 0.4, MAX_SPEED);
        float spreadRad = (float) Math.toRadians(Math.max(0.0f, stats.getSpread()));
        Vec3 dir = direction.normalize().add(
                (random.nextGaussian()) * spreadRad * 0.15,
                (random.nextGaussian()) * spreadRad * 0.15,
                (random.nextGaussian()) * spreadRad * 0.15
        ).normalize().scale(speed);
        this.setDeltaMovement(dir);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_HITBOX_SIZE, 0.35f);
        this.entityData.define(DATA_RING_COLOR, 0xFF38BDF8);
        this.entityData.define(DATA_RETURNING, false);
        this.entityData.define(DATA_HOVERING, false);
        this.entityData.define(DATA_VISUAL_VARIANT, OrbVisuals.APPRENTICE);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_HITBOX_SIZE.equals(key)) {
            this.refreshDimensions();
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        float size = this.entityData.get(DATA_HITBOX_SIZE);
        return EntityDimensions.scalable(size, size);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double size = Math.max(1.0, this.getBoundingBox().getSize());
        double range = size * 64.0 * getViewScale();
        return distance < range * range;
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (!level().isClientSide && getOwner() != null && !trackedCount) {
            OrbRecoverySavedData.incrementActiveOrbCount(getOwner().getUUID());
            trackedCount = true;
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) {
            if (stats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER) syncTether(true);
            if (trackedCount && getOwner() != null) {
                OrbRecoverySavedData.decrementActiveOrbCount(getOwner().getUUID());
                trackedCount = false;
            }
            // Anti-loss insurance for recoverable orbs (DESTROY/NONE are not insured)
            if (!recoveredSafely && splitGeneration == 0 && stats.getRecoveryMode().preservesOrbOnUnload()) {
                if (reason == RemovalReason.UNLOADED_TO_CHUNK
                        || reason == RemovalReason.CHANGED_DIMENSION
                        || reason == RemovalReason.UNLOADED_WITH_PLAYER) {
                    backupToSavedData();
                }
            }
        }
        super.remove(reason);
    }

    private void saveDurabilityToSourceStack() {
        if (sourceStack.isEmpty()) return;
        OrbStats base = OrbStats.fromItemStack(sourceStack);
        base.setDurability(stats.getDurability());
        base.saveToItemStack(sourceStack);
    }

    private void backupToSavedData() {
        saveDurabilityToSourceStack();
        Entity owner = getOwner();
        UUID ownerId = owner != null ? owner.getUUID() : null;
        if (ownerId != null && level() instanceof ServerLevel sl && sl.getServer() != null) {
            OrbRecoverySavedData data = OrbRecoverySavedData.get(sl.getServer());
            data.storeForPlayer(ownerId, sourceStack);
            for (ItemStack carried : carriedItems) {
                data.storeForPlayer(ownerId, carried);
            }
            carriedItems.clear();
            recoveredSafely = true;
            return;
        }
        if (sourceBlockPos != null && level() instanceof ServerLevel sl && sl.getServer() != null) {
            ServerLevel targetLevel = sourceDimension != null ? sl.getServer().getLevel(sourceDimension) : sl;
            if (targetLevel != null && targetLevel.isLoaded(sourceBlockPos)) {
                returnItemsToSourceBlock(targetLevel, sourceBlockPos, collectAllRecoveryItems());
                recoveredSafely = true;
            }
        }
    }

    @Override
    public void tick() {
        super.tick();

        if (level() instanceof ServerLevel sl && stats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER
                && !OrbTethers.get(sl).isFlying(sl, getUUID())) {
            // An already-settled or expired projectile must not replay its payload on reload.
            discard();
            return;
        }
        long maxLifeTicks = Math.max(600L, stats.getMaxBounces() * 120L);
        if (!level().isClientSide && tickCount > maxLifeTicks && !entityData.get(DATA_RETURNING)) {
            beginRecovery();
            return;
        }

        if (entityData.get(DATA_RETURNING)) {
            tickReturning();
            return;
        }

        // Tick pending timers
        if (!level().isClientSide && !deckEngine.getPendingTimers().isEmpty()) {
            Iterator<OrbDeckEngine.PendingTimerCast> it = deckEngine.getPendingTimers().iterator();
            while (it.hasNext()) {
                OrbDeckEngine.PendingTimerCast pt = it.next();
                pt.ticksRemaining--;
                if (pt.ticksRemaining <= 0) {
                    executeCastState(pt.state, position(), null, null);
                    it.remove();
                }
            }
        }

        if (level().isClientSide) {
            if (entityData.get(DATA_HOVERING)) {
                setDeltaMovement(Vec3.ZERO);
                OrbEffects.trail(level(), position().add(0, getHitboxSize() * 0.5, 0), Vec3.ZERO, getVisualVariant(), true);
                return;
            }
        } else if (hoverTicksRemaining > 0) {
            hoverTicksRemaining--;
            setDeltaMovement(Vec3.ZERO);
            if (hoverTicksRemaining <= 0) {
                setDeltaMovement(savedHoverVelocity);
                savedHoverVelocity = Vec3.ZERO;
                entityData.set(DATA_HOVERING, false);
                this.hasImpulse = true;
            }
            return;
        }

        if (phaseThroughTicks > 0) {
            phaseThroughTicks--;
        }

        Vec3 vel = getDeltaMovement();
        // Apply gravity and air/water drag
        vel = vel.add(0.0, -stats.getGravity(), 0.0);
        vel = vel.scale(this.isInWater() ? 0.92 : 0.988);

        // Homing modifier (narrower range, 270-degree cone, gentler turn rate)
        if (!level().isClientSide && homingActive && vel.lengthSqr() > 0.01) {
            LivingEntity target = findNearestTarget(6.5, vel);
            if (target != null) {
                Vec3 toTarget = target.getBoundingBox().getCenter().subtract(position()).normalize().scale(vel.length());
                vel = vel.lerp(toTarget, 0.075);
            }
        }

        if (impactTargetUuid != null && deckEngine.hasModifier("mod_impact_lock")
                && level() instanceof ServerLevel sl && vel.lengthSqr() > 0.01) {
            Entity target = sl.getEntity(impactTargetUuid);
            if (target != null && target.isAlive()) {
                Vec3 toward = target.getBoundingBox().getCenter().subtract(position());
                if (toward.lengthSqr() > 1.0e-6) vel = vel.lerp(toward.normalize().scale(vel.length()), 0.16);
            }
        }

        // Owner homing MAIN rune
        if (!level().isClientSide && ownerHomingActive && vel.lengthSqr() > 0.01) {
            Vec3 ownerPos = null;
            Entity owner = getOwner();
            if (owner != null && owner.isAlive() && owner.level() == level()) {
                ownerPos = owner.getEyePosition().subtract(0, 0.2, 0);
            } else if (sourceBlockPos != null && (sourceDimension == null || sourceDimension.equals(level().dimension()))) {
                ownerPos = Vec3.atCenterOf(sourceBlockPos);
            }
            if (ownerPos != null && ownerPos.distanceToSqr(position()) > 1.5) {
                Vec3 toOwner = ownerPos.subtract(position()).normalize().scale(vel.length());
                vel = vel.lerp(toOwner, 0.12);
            }
        }

        // Child track mother SUPPORT rune
        if (!level().isClientSide && trackMotherActive && splitGeneration > 0 && parentOrbUuid != null
                && level() instanceof ServerLevel sl && vel.lengthSqr() > 0.01) {
            Entity mother = sl.getEntity(parentOrbUuid);
            if (mother instanceof EchoBounceOrbEntity && mother.isAlive() && mother.distanceToSqr(this) > 1.0) {
                Vec3 toMother = mother.position().subtract(position()).normalize().scale(vel.length());
                vel = vel.lerp(toMother, 0.14);
            }
        }

        // Ground hug modifier: keep orb skimming close to terrain without preventing ground contact
        if (groundHugActive) {
            BlockHitResult groundCheck = level().clip(new ClipContext(
                    position(), position().subtract(0.0, 2.0, 0.0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            double g = Math.max(0.005, stats.getGravity());
            double maxUpwardVel = Math.max(0.08, Math.sqrt(2.0 * g * 0.45));
            if (groundCheck.getType() == HitResult.Type.MISS) {
                vel = vel.add(0.0, -Math.max(0.025, g * 0.6), 0.0);
            } else {
                double distToGround = getY() - groundCheck.getLocation().y;
                if (distToGround > 0.75 && vel.y > -0.05) {
                    vel = vel.add(0.0, -Math.max(0.015, g * 0.4), 0.0);
                }
            }
            if (vel.y > maxUpwardVel) {
                vel = new Vec3(vel.x, maxUpwardVel, vel.z);
            }
        }

        // Clamp speed to MAX_SPEED (2.5 blocks/tick)
        if (vel.length() > MAX_SPEED) {
            vel = vel.normalize().scale(MAX_SPEED);
        }
        setDeltaMovement(vel);

        Vec3 start = position();
        Vec3 end = start.add(vel);

        if (level().isClientSide && tickCount % 2 == 0) {
            OrbEffects.trail(level(), start.add(0, getHitboxSize() * 0.5, 0), vel, getVisualVariant(), false);
        }

        // Check entity hit
        EntityHitResult entityHit = findHitEntity(start, end);
        if (entityHit != null && canReachEntity(start, entityHit.getLocation())) {
            onHitEntity(entityHit);
            if (!stats.isPierceEntities() && !level().isClientSide) {
                Vec3 bounced = vel.scale(-stats.getElasticity());
                setDeltaMovement(bounced);
            }
        }

        // Solids and liquid surfaces have independent collision rules.
        if (phaseThroughTicks <= 0) {
            var impact = traceImpact(start, end);
            if (impact != null) {
                if (impact.waterSkip()) onWaterSkip(impact.hit());
                else onBounceBlock(impact.hit(), impact.lavaBounce());
                return;
            }
        }

        setPos(end);
    }

    private record Impact(BlockHitResult hit, boolean waterSkip, boolean lavaBounce) {}

    private Impact traceImpact(Vec3 start, Vec3 end) {
        var solid = level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Impact impact = solid.getType() == HitResult.Type.MISS ? null : new Impact(solid, false, false);
        if (stats.getFluidMode() != OrbStats.FluidMode.BOUNCE) return impact;

        // Exclude water from the ray itself when the orb is too slow or too steep. This lets
        // the same segment still hit solid terrain under water or behind a flowing-water edge.
        boolean canSkip = WaterSkip.canSkip(getDeltaMovement());
        var liquid = level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this) {
            @Override
            public net.minecraft.world.phys.shapes.VoxelShape getBlockShape(BlockState state,
                    net.minecraft.world.level.BlockGetter level, BlockPos pos) {
                return net.minecraft.world.phys.shapes.Shapes.empty();
            }

            @Override
            public net.minecraft.world.phys.shapes.VoxelShape getFluidShape(net.minecraft.world.level.material.FluidState state,
                    net.minecraft.world.level.BlockGetter level, BlockPos pos) {
                if (state.is(FluidTags.LAVA) || canSkip && state.is(FluidTags.WATER)) return super.getFluidShape(state, level, pos);
                return net.minecraft.world.phys.shapes.Shapes.empty();
            }
        });
        if (liquid.getType() == HitResult.Type.MISS || impact != null && start.distanceToSqr(solid.getLocation())
                <= start.distanceToSqr(liquid.getLocation()) + 1.0e-7) return impact;
        if (level().getFluidState(liquid.getBlockPos()).is(FluidTags.LAVA)) return new Impact(liquid, false, true);
        return liquid.getDirection() == Direction.UP && !liquid.isInside() ? new Impact(liquid, true, false) : impact;
    }

    private boolean canReachEntity(Vec3 start, Vec3 hit) {
        return phaseThroughTicks > 0 || traceImpact(start, hit) == null;
    }

    private void onWaterSkip(BlockHitResult hit) {
        Vec3 reflected = WaterSkip.rebound(getDeltaMovement(), stats.getElasticity(), stats.getGravity());
        setPos(hit.getLocation().add(0, 0.045, 0));
        setDeltaMovement(reflected);
        finishBounce(hit, new Vec3(0, 1, 0), true, true);
    }

    private void onBounceBlock(BlockHitResult hit, boolean isFluid) {
        Vec3 vel = getDeltaMovement();
        Direction face = hit.getDirection();
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());

        // Reflect velocity: v' = v - 2(v.n)n
        double dot = vel.dot(normal);
        Vec3 reflected = vel.subtract(normal.scale(2.0 * dot)).scale(stats.getElasticity());

        // Ground hug: maintain low-arc hops that clear MIN_BOUNCE_INTERVAL cleanly and preserve horizontal speed
        if (groundHugActive && face == Direction.UP) {
            double g = Math.max(0.005, stats.getGravity());
            double minHopVy = Math.max(0.06, Math.sqrt(2.0 * g * 0.20));
            double maxHopVy = Math.max(minHopVy, Math.sqrt(2.0 * g * 0.40));
            double clampedY = Mth.clamp(reflected.y, minHopVy, maxHopVy);
            double horizRetention = Math.max(stats.getElasticity(), 0.85);
            reflected = new Vec3(vel.x * horizRetention, clampedY, vel.z * horizRetention);
        }

        // Apply spread
        float spreadDeg = stats.getSpread();
        if (spreadDeg > 0.0f) {
            double rad = Math.toRadians(spreadDeg);
            reflected = reflected.add(
                    random.nextGaussian() * rad * 0.08,
                    random.nextGaussian() * rad * 0.08,
                    random.nextGaussian() * rad * 0.08
            );
        }
        if (reflected.length() > MAX_SPEED) {
            reflected = reflected.normalize().scale(MAX_SPEED);
        }

        Vec3 hitPos = hit.getLocation().add(normal.scale(entityData.get(DATA_HITBOX_SIZE) * 0.55));
        setPos(hitPos);
        setDeltaMovement(reflected);
        finishBounce(hit, normal, isFluid, false);
    }

    private void finishBounce(BlockHitResult hit, Vec3 normal, boolean isFluid, boolean waterSkip) {
        if (!(level() instanceof ServerLevel sl)) return;

        // Global bounce debounce: minBounceInterval = 2 ticks
        long now = level().getGameTime();
        if (now - lastBounceTick < MIN_BOUNCE_INTERVAL) {
            return;
        }
        lastBounceTick = now;
        bounceCount++;

        if (waterSkip) {
            var pos = hit.getLocation();
            sl.sendParticles(ParticleTypes.SPLASH, pos.x, pos.y + 0.03, pos.z, 5, 0.16, 0.025, 0.16, 0.04);
            sl.playSound(null, pos.x, pos.y, pos.z, SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL, 0.27f, 1.58f);
        } else if (isFluid) {
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL, 0.5f, 1.4f);
        }
        OrbEffects.bounce(sl, hit.getLocation(), normal, getVisualVariant(), bounceCount);

        // Execute deck draw on bounce
        handleBounceCast(hit.getLocation(), hit.getBlockPos(), hit.getDirection(), isFluid);

        if (!entityData.get(DATA_RETURNING) && !isRemoved() && bounceCount + spentNestedBounces >= stats.getMaxBounces()) {
            beginRecovery();
        }
    }

    private EchoBounceOrbEntity resolveDurabilitySourceOrb() {
        UUID durabilityOwnerId = rootOrbUuid != null ? rootOrbUuid : (splitGeneration > 0 ? parentOrbUuid : null);
        if (durabilityOwnerId == null) {
            return this;
        }
        if (level() instanceof ServerLevel sl) {
            Entity parent = sl.getEntity(durabilityOwnerId);
            if (parent instanceof EchoBounceOrbEntity mother && mother.isAlive()) {
                return mother;
            }
        }
        return null;
    }

    private void handleBounceCast(Vec3 pos, BlockPos blockPos, Direction face, boolean hitFluid) {
        EchoBounceOrbEntity durabilityOrb = resolveDurabilitySourceOrb();
        OrbStats reservoir = durabilityOrb == null ? stats : durabilityOrb.stats;
        float ratio = reservoir.getMaxDurability() == 0 ? 0.0f
                : Mth.clamp((float) reservoir.getDurability() / reservoir.getMaxDurability(), 0.0f, 1.0f);
        OrbRuntimeContext context = new OrbRuntimeContext(bounceCount, getDeltaMovement().length(),
                getY(), hitFluid, ratio, lastSampledSignal);
        OrbDeckEngine.BounceResult result = deckEngine.drawBounceBlock(reservoir, context, splitGeneration > 0);
        entityData.set(DATA_RING_COLOR, deckEngine.peekNextRuneColor(stats));

        CastState state = result.immediateCast();
        if (state == null || state.isEmpty()) return;

        int cost = state.getEffectiveDurabilityCost();
        boolean paid = cost <= 0 || (durabilityOrb != null && durabilityOrb.stats.consumeDurability(cost));

        if (!paid) {
            // Insufficient durability: misfire (do not trigger) and immediately settle recovery for root + all orbs
            if (level() instanceof ServerLevel sl) OrbEffects.fizzle(sl, pos, getVisualVariant());
            if (durabilityOrb != null && durabilityOrb != this && !durabilityOrb.entityData.get(DATA_RETURNING) && !durabilityOrb.isRemoved()) {
                durabilityOrb.beginRecovery();
            }
            if (!entityData.get(DATA_RETURNING) && !isRemoved()) {
                beginRecovery();
            }
            return;
        }

        deckEngine.commitTriggers(result);

        if (cost > 0 && durabilityOrb != null) durabilityOrb.syncTether(false);

        // Apply ballistic modifiers to this orb
        if (state.airBrake) {
            setDeltaMovement(getDeltaMovement().scale(0.35));
        }
        if (state.speedMultiplier != 1.0f) {
            Vec3 v = getDeltaMovement().scale(state.speedMultiplier);
            if (v.length() > MAX_SPEED) v = v.normalize().scale(MAX_SPEED);
            setDeltaMovement(v);
        }
        if (state.hoverTicks > 0) {
            if (hoverTicksRemaining <= 0) {
                savedHoverVelocity = getDeltaMovement();
            }
            hoverTicksRemaining = Math.max(hoverTicksRemaining, state.hoverTicks);
            setDeltaMovement(Vec3.ZERO);
            entityData.set(DATA_HOVERING, true);
        }
        if (state.homing) homingActive = true;
        if (state.groundHug) groundHugActive = true;
        if (state.phaseThrough) phaseThroughTicks = Math.max(phaseThroughTicks, 12);
        if (state.childTrackMother && splitGeneration > 0) trackMotherActive = true;

        // Split pattern
        if (!"NONE".equals(state.splitPattern) && splitGeneration < MAX_SPLIT_GENERATION) {
            spawnSplitChildren(state.splitPattern, pos, state.childTrackMother);
        }

        executeCastState(state, pos, blockPos, face);

        // If durability reached 0 after casting, immediately settle recovery
        if (cost > 0 && durabilityOrb != null && durabilityOrb.stats.getDurability() <= 0) {
            if (!durabilityOrb.entityData.get(DATA_RETURNING) && !durabilityOrb.isRemoved()) {
                durabilityOrb.beginRecovery();
            }
            if (this != durabilityOrb && !entityData.get(DATA_RETURNING) && !isRemoved()) {
                beginRecovery();
            }
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (level().isClientSide) return;
        Entity hit = result.getEntity();
        if (hit == getOwner() && tickCount < 5) return;
        if (impactTargetUuid == null && deckEngine.hasModifier("mod_impact_lock")) impactTargetUuid = hit.getUUID();

        // Trigger on-hit payloads
        if (!deckEngine.getOnHitTriggers().isEmpty()) {
            List<CastState> triggers = new ArrayList<>(deckEngine.getOnHitTriggers());
            deckEngine.getOnHitTriggers().clear();
            for (CastState cs : triggers) {
                executeCastState(cs, result.getLocation(), hit.blockPosition(), Direction.UP);
            }
        }
    }

    private void spawnSplitChildren(String pattern, Vec3 pos, boolean childTrackMother) {
        int count = switch (pattern) {
            case "TWO" -> 2;
            case "THREE" -> 3;
            case "STAR" -> 6;
            case "CLUSTER" -> 4;
            default -> 0;
        };
        if (count <= 0) return;
        if (getOwner() != null && OrbRecoverySavedData.getActiveOrbCount(getOwner().getUUID()) + count > OrbRecoverySavedData.getMaxActiveOrbsPerPlayer()) {
            return;
        }

        Vec3 baseVel = hoverTicksRemaining > 0 && savedHoverVelocity.lengthSqr() > 1e-6
                ? savedHoverVelocity
                : getDeltaMovement();
        double speed = Math.max(0.6, baseVel.length());
        for (int i = 0; i < count; i++) {
            OrbStats childStats = new OrbStats();
            childStats.load(stats.save());
            // Force NONE recovery and zero own durability on all split children (they consume mother orb's durability)
            childStats.setRecoveryMode(OrbStats.RecoveryMode.NONE);
            childStats.setMaxBounces(Math.max(1, stats.getMaxBounces() / 2));
            childStats.setMaxDurability(0);
            childStats.setDurability(0);

            EchoBounceOrbEntity child = new EchoBounceOrbEntity(ModEntities.ECHO_BOUNCE_ORB.get(), level());
            child.setOwner(getOwner());
            child.setPos(pos.x, pos.y, pos.z);
            child.stats = childStats;
            child.splitGeneration = this.splitGeneration + 1;
            child.parentOrbUuid = this.parentOrbUuid != null ? this.parentOrbUuid : this.getUUID();
            child.rootOrbUuid = this.rootOrbUuid;
            child.deckEngine.initFromStats(childStats, random, false);
            child.deckEngine.setMainCursor(this.deckEngine.getMainCursor());
            child.orbImmune = this.orbImmune;
            child.homingActive = this.homingActive;
            child.groundHugActive = this.groundHugActive;
            child.trackMotherActive = this.trackMotherActive || childTrackMother;
            child.phaseThroughTicks = this.phaseThroughTicks;
            child.entityData.set(DATA_VISUAL_VARIANT, getVisualVariant());
            child.entityData.set(DATA_RING_COLOR, child.deckEngine.peekNextRuneColor(childStats));
            child.entityData.set(DATA_HITBOX_SIZE, Math.max(0.08f, childStats.getHitboxSize() * 0.8f));
            child.refreshDimensions();

            double angle = (2.0 * Math.PI * i) / count;
            Vec3 offset = new Vec3(Math.cos(angle) * 0.4, 0.25, Math.sin(angle) * 0.4);
            child.setDeltaMovement(baseVel.normalize().add(offset).normalize().scale(speed * 0.9));
            level().addFreshEntity(child);

            if (this.splitGeneration == 0) {
                this.childOrbUuids.add(child.getUUID());
            } else if (child.parentOrbUuid != null && level() instanceof ServerLevel sl
                    && sl.getEntity(child.parentOrbUuid) instanceof EchoBounceOrbEntity root) {
                root.childOrbUuids.add(child.getUUID());
            }
        }
    }

    /**
     * Dispatches active rune effects. Implemented in full in Stage 3.
     */
    protected void executeCastState(CastState state, Vec3 pos, BlockPos blockPos, Direction face) {
        // Also enforce the restriction on echo payloads loaded from older saves.
        state.oreOnly |= deckEngine.hasModifier("mod_ore_filter");
        RuneExecutor.execute(this, state, pos, blockPos, face);
        if (!level().isClientSide && !state.nestedOrbs.isEmpty()) {
            for (CastState.NestedOrbEntry entry : state.nestedOrbs) {
                if (launchedNestedSlots.add(entry.slotIndex())) {
                    launchNestedOrb(entry.slotIndex(), entry.stack(), pos);
                }
            }
        }
    }

    private void launchNestedOrb(int slotIndex, ItemStack nestedStack, Vec3 pos) {
        if (nestedStack.isEmpty() || !(nestedStack.getItem() instanceof com.echobounce.item.EchoBounceOrbItem orbItem)) {
            return;
        }
        // Using a nested orb requires consuming 1 remaining bounce count
        if (bounceCount + spentNestedBounces >= stats.getMaxBounces()) {
            level().playSound(null, pos.x, pos.y, pos.z, SoundEvents.NOTE_BLOCK_BASS.get(), SoundSource.PLAYERS, 0.6f, 0.5f);
            return;
        }
        OrbStats childBaseStats = orbItem.getOrCreateStats(nestedStack);

        spentNestedBounces++;

        boolean hostPreservesNested = stats.getRecoveryMode() == OrbStats.RecoveryMode.DROP
                || stats.getRecoveryMode() == OrbStats.RecoveryMode.RETURN
                || stats.getRecoveryMode() == OrbStats.RecoveryMode.TELEPORT
                || stats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER;

        // Only remove from host sourceStack if host does not preserve nested orbs on recovery
        if (!hostPreservesNested && !sourceStack.isEmpty()) {
            OrbStats hostBase = OrbStats.fromItemStack(sourceStack);
            hostBase.clearNestedOrbAt(slotIndex);
            hostBase.saveToItemStack(sourceStack);
        }

        OrbStats effectiveChild = OrbDeckEngine.computeEffectiveStats(childBaseStats);
        // Apply 0.95x height/speed attenuation to nested orbs
        effectiveChild.setLaunchSpeed(effectiveChild.getLaunchSpeed() * 0.95f);
        effectiveChild.setElasticity(effectiveChild.getElasticity() * 0.95f);
        // Launched nested orbs always settle recovery using child-orb standard (NONE: discard without recovering)
        effectiveChild.setRecoveryMode(OrbStats.RecoveryMode.NONE);
        ItemStack childSnapshot = nestedStack.copy();
        childSnapshot.setCount(1);

        EchoBounceOrbEntity nestedEntity;
        if (getOwner() instanceof LivingEntity livingOwner) {
            nestedEntity = new EchoBounceOrbEntity(level(), livingOwner, childSnapshot, effectiveChild);
            nestedEntity.setPos(pos.x, pos.y + 0.1, pos.z);
        } else {
            nestedEntity = new EchoBounceOrbEntity(level(), pos.x, pos.y + 0.1, pos.z,
                    sourceBlockPos != null ? sourceBlockPos : blockPosition(), childSnapshot, effectiveChild);
            if (sourceBlockPos == null) {
                nestedEntity.sourceBlockPos = null;
                nestedEntity.sourceDimension = null;
            }
        }
        nestedEntity.rootOrbUuid = this.rootOrbUuid != null ? this.rootOrbUuid
                : (this.parentOrbUuid != null ? this.parentOrbUuid : this.getUUID());
        Vec3 dir = getDeltaMovement().lengthSqr() > 1e-4 ? getDeltaMovement() : new Vec3(0.0, 0.35, 0.0);
        nestedEntity.launchInDirection(dir, effectiveChild);
        level().addFreshEntity(nestedEntity);
        this.childOrbUuids.add(nestedEntity.getUUID());
    }

    private void syncTether(boolean finished) {
        if (stats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER && level() instanceof ServerLevel sl) {
            var tethers = OrbTethers.get(sl);
            tethers.update(getUUID(), stats.getDurability(), finished);
            if (getOwner() instanceof ServerPlayer player) {
                var inv = player.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) tethers.refresh(sl, inv.getItem(i));
            } else if (sourceBlockPos != null && sl.hasChunkAt(sourceBlockPos)
                    && sl.getBlockEntity(sourceBlockPos) instanceof net.minecraft.world.Container source) {
                for (int i = 0; i < source.getContainerSize(); i++) tethers.refresh(sl, source.getItem(i));
                source.setChanged();
            }
        }
    }

    private void beginRecovery() {
        if (!(level() instanceof ServerLevel server) || recoveryStarted) return;
        recoveryStarted = true;
        OrbEffects.recall(server, position(), getVisualVariant());

        // Fire deathrattles
        if (!deckEngine.getDeathrattles().isEmpty()) {
            List<CastState> dr = new ArrayList<>(deckEngine.getDeathrattles());
            deckEngine.getDeathrattles().clear();
            for (CastState cs : dr) {
                executeCastState(cs, position(), blockPosition(), Direction.UP);
            }
        }

        // Recall and clear all active split/nested child orbs
        OrbStats.RecoveryMode hostMode = stats.getRecoveryMode();
        recallChildOrbs();
        settleBackpackNestedOrbs(hostMode);

        if (hostMode == OrbStats.RecoveryMode.TETHER) {
            syncTether(true);
            if (getOwner() instanceof ServerPlayer player && player.isAlive()) {
                carriedItems.forEach(item -> OrbRecoverySavedData.giveOrDrop(player, item));
                carriedItems.clear();
            } else if (sourceBlockPos != null && server.hasChunkAt(sourceBlockPos) && !carriedItems.isEmpty()) {
                returnItemsToSourceBlock(server, sourceBlockPos, List.copyOf(carriedItems));
                carriedItems.clear();
            }
        }

        if (splitGeneration > 0 || hostMode == OrbStats.RecoveryMode.NONE || hostMode == OrbStats.RecoveryMode.TETHER) {
            for (ItemStack carried : carriedItems) {
                if (!carried.isEmpty()) {
                    ItemEntity drop = new ItemEntity(level(), getX(), getY(), getZ(), carried);
                    drop.setDefaultPickUpDelay();
                    level().addFreshEntity(drop);
                }
            }
            carriedItems.clear();
            recoveredSafely = true;
            discard();
            return;
        }

        saveDurabilityToSourceStack();

        switch (stats.getRecoveryMode()) {
            case DROP -> {
                dropOrbAndCarriedItems();
                recoveredSafely = true;
                discard();
            }
            case RETURN -> {
                this.noPhysics = true;
                this.entityData.set(DATA_RETURNING, true);
            }
            case TELEPORT -> {
                if (getOwner() instanceof ServerPlayer sp && sp.isAlive() && sp.level() == level()) {
                    OrbRecoverySavedData.giveOrDrop(sp, sourceStack.copy());
                    for (ItemStack carried : carriedItems) {
                        OrbRecoverySavedData.giveOrDrop(sp, carried);
                    }
                    carriedItems.clear();
                    if (level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.PORTAL, getX(), getY(), getZ(), 18, 0.2, 0.2, 0.2, 0.1);
                    }
                    level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.3f);
                    recoveredSafely = true;
                    discard();
                } else if (sourceBlockPos != null && level() instanceof ServerLevel sl && sl.getServer() != null) {
                    ServerLevel targetLevel = sourceDimension != null ? sl.getServer().getLevel(sourceDimension) : sl;
                    if (targetLevel != null) {
                        returnItemsToSourceBlock(targetLevel, sourceBlockPos, collectAllRecoveryItems());
                        sl.sendParticles(ParticleTypes.PORTAL, getX(), getY(), getZ(), 18, 0.2, 0.2, 0.2, 0.1);
                        targetLevel.sendParticles(ParticleTypes.PORTAL,
                                sourceBlockPos.getX() + 0.5, sourceBlockPos.getY() + 0.5, sourceBlockPos.getZ() + 0.5,
                                18, 0.25, 0.25, 0.25, 0.1);
                        targetLevel.playSound(null, sourceBlockPos, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, 0.6f, 1.3f);
                        recoveredSafely = true;
                    } else {
                        dropOrbAndCarriedItems();
                        recoveredSafely = true;
                    }
                    discard();
                } else {
                    backupToSavedData();
                    discard();
                }
            }
            case DESTROY -> {
                destroyOrbAndSalvage();
                recoveredSafely = true;
                discard();
            }
            default -> {
                recoveredSafely = true;
                discard();
            }
        }
    }

    private void settleBackpackNestedOrbs(OrbStats.RecoveryMode hostMode) {
        if (hostMode == OrbStats.RecoveryMode.TETHER || hostMode.preservesOrbOnUnload() || sourceStack.isEmpty()) return;
        OrbStats hostBase = OrbStats.fromItemStack(sourceStack);
        if (hostBase.settleNestedOrbs(hostMode)) hostBase.saveToItemStack(sourceStack);
    }

    private void recallChildOrbs() {
        if (childOrbUuids.isEmpty() || !(level() instanceof ServerLevel sl)) {
            return;
        }
        List<UUID> pending = new ArrayList<>(childOrbUuids);
        childOrbUuids.clear();
        for (UUID childId : pending) {
            if (sl.getEntity(childId) instanceof EchoBounceOrbEntity child && !child.isRemoved()) {
                if (!child.carriedItems.isEmpty()) {
                    this.carriedItems.addAll(child.carriedItems);
                    child.carriedItems.clear();
                }
                child.beginRecovery();
            }
        }
    }

    private void tickReturning() {
        if (level().isClientSide) return;
        Entity owner = getOwner();
        if (owner instanceof ServerPlayer sp) {
            if (!sp.isAlive() || sp.level() != level()) {
                backupToSavedData();
                discard();
                return;
            }
            Vec3 target = sp.getEyePosition().subtract(0, 0.3, 0);
            Vec3 diff = target.subtract(position());
            double dist = diff.length();
            if (dist < 1.35 || tickCount > 800) {
                saveDurabilityToSourceStack();
                OrbRecoverySavedData.giveOrDrop(sp, sourceStack.copy());
                for (ItemStack carried : carriedItems) {
                    OrbRecoverySavedData.giveOrDrop(sp, carried);
                }
                carriedItems.clear();
                level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 1.2f);
                recoveredSafely = true;
                discard();
                return;
            }
            Vec3 move = diff.normalize().scale(Math.min(1.6, Math.max(0.7, dist * 0.25)));
            setDeltaMovement(move);
            setPos(position().add(move));
            return;
        }

        if (sourceBlockPos != null && level() instanceof ServerLevel sl && (sourceDimension == null || sourceDimension.equals(sl.dimension()))) {
            Vec3 target = Vec3.atCenterOf(sourceBlockPos);
            Vec3 diff = target.subtract(position());
            double dist = diff.length();
            if (dist < 1.35 || tickCount > 800) {
                saveDurabilityToSourceStack();
                returnItemsToSourceBlock(sl, sourceBlockPos, collectAllRecoveryItems());
                sl.playSound(null, sourceBlockPos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6f, 1.2f);
                recoveredSafely = true;
                discard();
                return;
            }
            Vec3 move = diff.normalize().scale(Math.min(1.6, Math.max(0.7, dist * 0.25)));
            setDeltaMovement(move);
            setPos(position().add(move));
            return;
        }

        dropOrbAndCarriedItems();
        recoveredSafely = true;
        discard();
    }

    private List<ItemStack> collectAllRecoveryItems() {
        List<ItemStack> items = new ArrayList<>();
        if (!sourceStack.isEmpty()) {
            items.add(sourceStack.copy());
        }
        items.addAll(carriedItems);
        carriedItems.clear();
        return items;
    }

    private void returnItemsToSourceBlock(ServerLevel targetLevel, BlockPos targetPos, List<ItemStack> items) {
        BlockEntity be = targetLevel.getBlockEntity(targetPos);
        List<ItemStack> remaining = new ArrayList<>();
        if (be != null) {
            var handlerOpt = be.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve();
            if (handlerOpt.isPresent()) {
                IItemHandler handler = handlerOpt.get();
                for (ItemStack stack : items) {
                    if (stack.isEmpty()) continue;
                    ItemStack rem = ItemHandlerHelper.insertItemStacked(handler, stack.copy(), false);
                    if (!rem.isEmpty()) {
                        remaining.add(rem);
                    }
                }
            } else {
                remaining.addAll(items);
            }
        } else {
            remaining.addAll(items);
        }
        Vec3 dropPos = Vec3.atCenterOf(targetPos);
        for (ItemStack rem : remaining) {
            if (!rem.isEmpty()) {
                ItemEntity drop = new ItemEntity(targetLevel, dropPos.x, dropPos.y, dropPos.z, rem);
                drop.setDefaultPickUpDelay();
                targetLevel.addFreshEntity(drop);
            }
        }
    }

    private void dropOrbAndCarriedItems() {
        if (!sourceStack.isEmpty()) {
            ItemEntity drop = new ItemEntity(level(), getX(), getY(), getZ(), sourceStack.copy());
            drop.setDefaultPickUpDelay();
            level().addFreshEntity(drop);
        }
        for (ItemStack carried : carriedItems) {
            if (!carried.isEmpty()) {
                level().addFreshEntity(new ItemEntity(level(), getX(), getY(), getZ(), carried));
            }
        }
        carriedItems.clear();
    }

    /**
     * DESTROY recovery: the orb itself is consumed, carried items are ejected safely,
     * and amethyst shards are salvaged from the remaining durability (250 durability
     * per shard, capped at 4 to avoid turning a full orb into a net-positive recipe).
     */
    private void destroyOrbAndSalvage() {
        for (ItemStack carried : carriedItems) {
            if (!carried.isEmpty()) {
                ItemEntity drop = new ItemEntity(level(), getX(), getY(), getZ(), carried);
                drop.setDefaultPickUpDelay();
                level().addFreshEntity(drop);
            }
        }
        carriedItems.clear();

        int shards = stats.getDestroyShardYield();
        if (shards > 0) {
            ItemEntity salvage = new ItemEntity(level(), getX(), getY(), getZ(),
                    new ItemStack(Items.AMETHYST_SHARD, shards));
            salvage.setDefaultPickUpDelay();
            level().addFreshEntity(salvage);
        }

        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.ENCHANT, getX(), getY(), getZ(), 24, 0.35, 0.35, 0.35, 0.1);
            sl.sendParticles(ParticleTypes.END_ROD, getX(), getY(), getZ(), 8, 0.2, 0.2, 0.2, 0.02);
        }
        level().playSound(null, getX(), getY(), getZ(),
                SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.8f, 0.7f);
    }

    private EntityHitResult findHitEntity(Vec3 start, Vec3 end) {
        AABB searchBox = getBoundingBox().expandTowards(getDeltaMovement()).inflate(0.25);
        Entity closest = null;
        Vec3 closestHit = null;
        double closestDist = Double.MAX_VALUE;
        for (Entity e : level().getEntities(this, searchBox, ent -> ent.isPickable() && ent.isAlive())) {
            if (e == getOwner() && tickCount < 5) continue;
            if (e instanceof EchoBounceOrbEntity other && other.isOrbImmune()) continue;
            AABB box = e.getBoundingBox().inflate(0.2);
            var opt = box.clip(start, end);
            if (opt.isPresent()) {
                double d = start.distanceToSqr(opt.get());
                if (d < closestDist) {
                    closestDist = d;
                    closest = e;
                    closestHit = opt.get();
                }
            }
        }
        return closest != null ? new EntityHitResult(closest, closestHit) : null;
    }

    private LivingEntity findNearestTarget(double radius, Vec3 currentVel) {
        AABB box = getBoundingBox().inflate(radius);
        Vec3 forward = currentVel.normalize();
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, box)) {
            if (e == getOwner() || !e.isAlive()) continue;
            Vec3 delta = e.getBoundingBox().getCenter().subtract(position());
            double d = delta.lengthSqr();
            if (d < 1.0 || d >= bestDist) continue;
            // Require target to be within 270-degree cone in front of the orb (cos 135 deg ~= -0.707)
            if (delta.normalize().dot(forward) < -0.707) continue;
            bestDist = d;
            best = e;
        }
        return best;
    }

    public int getVisualVariant() { return entityData.get(DATA_VISUAL_VARIANT); }

    public boolean isVisualHovering() { return entityData.get(DATA_HOVERING); }

    public UUID getImpactTargetUuid() { return impactTargetUuid; }

    public int getRingColor() {
        return entityData.get(DATA_RING_COLOR);
    }

    public float getHitboxSize() {
        return entityData.get(DATA_HITBOX_SIZE);
    }

    public void addCarriedItem(ItemStack stack) {
        if (!stack.isEmpty()) {
            carriedItems.add(stack);
        }
    }

    public OrbStats getStats() {
        return stats;
    }

    public boolean isOrbImmune() {
        return orbImmune;
    }

    public int getSplitGeneration() {
        return splitGeneration;
    }

    public void enableOwnerHoming() {
        this.ownerHomingActive = true;
    }

    @Nullable
    public int getLastSampledSignal() {
        return lastSampledSignal;
    }

    public void setLastSampledSignal(int strength) {
        lastSampledSignal = Mth.clamp(strength, 0, 15);
    }

    public BlockPos getSourceBlockPos() {
        return sourceBlockPos;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (!sourceStack.isEmpty()) {
            tag.put("SourceStack", sourceStack.save(new CompoundTag()));
        }
        tag.put("OrbStats", stats.save());
        tag.put("DeckEngine", deckEngine.save());
        tag.putInt("BounceCount", bounceCount);
        tag.putInt("VisualVariant", getVisualVariant());
        if (impactTargetUuid != null) tag.putUUID("ImpactTarget", impactTargetUuid);
        tag.putInt("SpentNestedBounces", spentNestedBounces);
        tag.putInt("SplitGeneration", splitGeneration);
        if (parentOrbUuid != null) {
            tag.putUUID("ParentOrbUuid", parentOrbUuid);
        }
        if (rootOrbUuid != null) {
            tag.putUUID("RootOrbUuid", rootOrbUuid);
        }
        if (sourceBlockPos != null) {
            tag.put("SourceBlockPos", NbtUtils.writeBlockPos(sourceBlockPos));
        }
        if (sourceDimension != null) {
            tag.putString("SourceDimension", sourceDimension.location().toString());
        }
        tag.putBoolean("Returning", entityData.get(DATA_RETURNING));

        ListTag carriedTag = new ListTag();
        for (ItemStack s : carriedItems) {
            if (!s.isEmpty()) carriedTag.add(s.save(new CompoundTag()));
        }
        tag.put("CarriedItems", carriedTag);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("SourceStack", Tag.TAG_COMPOUND)) {
            sourceStack = ItemStack.of(tag.getCompound("SourceStack"));
        }
        entityData.set(DATA_VISUAL_VARIANT, tag.contains("VisualVariant") ? tag.getInt("VisualVariant")
                : OrbVisuals.variantOf(sourceStack));
        impactTargetUuid = tag.hasUUID("ImpactTarget") ? tag.getUUID("ImpactTarget") : null;
        if (tag.contains("OrbStats", Tag.TAG_COMPOUND)) {
            stats.load(tag.getCompound("OrbStats"));
            entityData.set(DATA_HITBOX_SIZE, stats.getHitboxSize());
            refreshDimensions();
        }
        deckEngine.initFromStats(stats, level().random, false);
        if (tag.contains("DeckEngine", Tag.TAG_COMPOUND)) {
            deckEngine.load(tag.getCompound("DeckEngine"));
        }
        entityData.set(DATA_RING_COLOR, deckEngine.peekNextRuneColor(stats));
        orbImmune = deckEngine.hasModifier("mod_orb_immune") || stats.getNonEmptyRunes().contains("mod_orb_immune");
        groundHugActive = deckEngine.hasModifier("ground_hug") || stats.getNonEmptyRunes().contains("ground_hug");
        bounceCount = tag.getInt("BounceCount");
        spentNestedBounces = tag.getInt("SpentNestedBounces");
        splitGeneration = tag.getInt("SplitGeneration");
        parentOrbUuid = tag.hasUUID("ParentOrbUuid") ? tag.getUUID("ParentOrbUuid") : null;
        rootOrbUuid = tag.hasUUID("RootOrbUuid") ? tag.getUUID("RootOrbUuid") : null;
        sourceBlockPos = tag.contains("SourceBlockPos", Tag.TAG_COMPOUND)
                ? NbtUtils.readBlockPos(tag.getCompound("SourceBlockPos"))
                : null;
        sourceDimension = tag.contains("SourceDimension", Tag.TAG_STRING)
                ? ResourceKey.create(Registries.DIMENSION, new ResourceLocation(tag.getString("SourceDimension")))
                : null;
        entityData.set(DATA_RETURNING, tag.getBoolean("Returning"));
        recoveryStarted = tag.getBoolean("Returning");

        carriedItems.clear();
        ListTag carriedTag = tag.getList("CarriedItems", Tag.TAG_COMPOUND);
        for (int i = 0; i < carriedTag.size(); i++) {
            ItemStack s = ItemStack.of(carriedTag.getCompound(i));
            if (!s.isEmpty()) carriedItems.add(s);
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
