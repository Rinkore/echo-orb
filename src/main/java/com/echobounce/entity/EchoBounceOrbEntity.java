package com.echobounce.entity;

import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
import com.echobounce.engine.OrbDeckEngine;
import com.echobounce.engine.OrbRuntimeContext;
import com.echobounce.fx.OrbEffects;
import com.echobounce.fx.OrbVisuals;
import com.echobounce.item.RuneItem;
import com.echobounce.registry.ModEntities;
import com.echobounce.registry.ModItems;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraftforge.fluids.FluidType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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
    private static final EntityDataAccessor<Boolean> DATA_FLUID_PASS =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Integer> DATA_VISUAL_VARIANT =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.INT);

    private static final double MAX_SPEED = 2.5;
    private static final int MIN_BOUNCE_INTERVAL = 2;
    private static final int MAX_SPLIT_GENERATION = 2;
    private static final float SPLIT_HITBOX_SCALE = 0.8f;

    private ItemStack sourceStack = ItemStack.EMPTY;
    private OrbStats stats = new OrbStats();
    private final OrbDeckEngine deckEngine = new OrbDeckEngine();
    private final List<ItemStack> carriedItems = new ArrayList<>();
    private final List<UUID> childOrbUuids = new ArrayList<>();
    private final Set<Integer> launchedNestedSlots = new HashSet<>();

    private int bounceCount = 0;
    private int spentNestedBounces = 0;
    private int lastSampledSignal = 0;
    private boolean hasSampledSignal;
    private int splitGeneration = 0;
    private UUID ownerUuid;
    // The entity UUID is also the original flight ID (and the historical TETHER lock key).
    private UUID flightUuid;
    private UUID parentOrbUuid = null;
    private UUID rootOrbUuid = null;
    private long lastBounceTick = -100L;
    private int hoverTicksRemaining = 0;
    private Vec3 savedHoverVelocity = Vec3.ZERO;
    @Nullable
    private Vec3 radarCastVelocity; // Scoped to synchronous casts; never rewrites ballistic velocity.
    private int phaseThroughTicks = 0;
    private boolean homingActive = false;
    private UUID impactTargetUuid;
    private boolean ownerHomingActive = false;
    private boolean trackMotherActive = false;
    private boolean groundHugActive = false;
    private boolean orbImmune = false;
    private boolean recoveredSafely = false;
    private boolean recoveryStarted;
    private UUID countedOwnerUuid;
    private boolean removalHandled;
    @Nullable
    private List<ItemStack> pendingRecoveryItems;
    private boolean mailOnlyRecovery;
    @Nullable
    private BlockPos sourceBlockPos = null;
    @Nullable
    private ResourceKey<Level> sourceDimension = null;

    public EchoBounceOrbEntity(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
        this.noPhysics = false;
        if (!level.isClientSide) setLevelCallback(EntityInLevelCallback.NULL);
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
        this.entityData.set(DATA_FLUID_PASS, stats.getFluidMode() == OrbStats.FluidMode.PASS);
        this.deckEngine.initFromStats(stats, level().random, false);
        this.orbImmune = this.deckEngine.hasModifier("mod_orb_immune");
        this.groundHugActive = this.deckEngine.hasModifier("ground_hug");

        this.entityData.set(DATA_HITBOX_SIZE, OrbStats.BASE_HITBOX_SIZE);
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
        this.entityData.define(DATA_HITBOX_SIZE, OrbStats.BASE_HITBOX_SIZE);
        this.entityData.define(DATA_RING_COLOR, 0xFF38BDF8);
        this.entityData.define(DATA_RETURNING, false);
        this.entityData.define(DATA_HOVERING, false);
        this.entityData.define(DATA_FLUID_PASS, false);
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
    public void setOwner(@Nullable Entity owner) {
        super.setOwner(owner);
        if (owner != null) ownerUuid = owner.getUUID();
    }

    @Nullable
    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    @Override
    @Nullable
    public Entity getOwner() {
        Entity owner = super.getOwner();
        if (owner != null && owner.level() == level()) return owner;
        return ownerUuid != null && level() instanceof ServerLevel server ? server.getEntity(ownerUuid) : null;
    }

    private UUID flightUuid() {
        if (flightUuid == null) flightUuid = getUUID();
        return flightUuid;
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (level() instanceof ServerLevel server) {
            removalHandled = false;
            if (ownerUuid != null && countedOwnerUuid == null) {
                countedOwnerUuid = ownerUuid;
                OrbRecoverySavedData.incrementActiveOrbCount(countedOwnerUuid);
            }
            if (stats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER) OrbTethers.get(server).resume(server, flightUuid());
        }
    }

    @Override
    public void setLevelCallback(EntityInLevelCallback callback) {
        if (level().isClientSide || isRemoved()) {
            super.setLevelCallback(callback);
            return;
        }
        // Entity.setRemoved is final; vanilla's direct unload/transfer paths call this callback.
        super.setLevelCallback(new EntityInLevelCallback() {
            @Override
            public void onMove() {
                callback.onMove();
            }

            @Override
            public void onRemove(RemovalReason reason) {
                try {
                    handleRemoval(getRemovalReason());
                } finally {
                    callback.onRemove(reason);
                }
            }
        });
    }

    private void handleRemoval(RemovalReason reason) {
        if (removalHandled) return;
        removalHandled = true;
        OrbRecoverySavedData.decrementActiveOrbCount(countedOwnerUuid);
        countedOwnerUuid = null;
        if (reason == RemovalReason.UNLOADED_TO_CHUNK) {
            if (stats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER && level() instanceof ServerLevel server) {
                OrbTethers.get(server).pause(server, flightUuid());
            }
            return;
        }
        if (reason == RemovalReason.CHANGED_DIMENSION || reason == RemovalReason.UNLOADED_WITH_PLAYER) {
            recoverWithoutDeathrattle();
        } else if (!recoveredSafely && stats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER) {
            syncTether(true);
        }
    }

    @Override
    protected void onBelowWorld() {
        if (level() instanceof ServerLevel server && !recoverWithoutDeathrattle()) {
            // A flight with unaddressable assets must survive the void; retry from a safe height.
            setPos(getX(), Math.max(getY(), server.getMinBuildHeight() + 1), getZ());
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        super.onBelowWorld();
    }

    private boolean recoverWithoutDeathrattle() {
        if (recoveredSafely || !(level() instanceof ServerLevel server)) return true;
        var data = OrbRecoverySavedData.get(server.getServer());
        if (data.isFlightSettled(flightUuid())) {
            recoveredSafely = true;
            return true;
        }
        boolean tether = stats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER;
        if (pendingRecoveryItems == null) {
            if (!recoveryStarted) recallChildOrbs(false);
            prepareRecoveryBatch(splitGeneration == 0 && stats.getRecoveryMode().preservesOrbOnUnload(), false);
        }
        pendingRecoveryItems = data.latestRecoveryBatch(flightUuid(), pendingRecoveryItems);
        mailOnlyRecovery = true;
        if (tether) syncTether(true);
        if (storeRecoveryBatch(data) || pendingRecoveryItems.isEmpty()) {
            if (tether || data.hasPartialDelivery(flightUuid())) data.claimFlight(flightUuid());
            recoveredSafely = true;
            return true;
        }
        // No address for insurance. Preserve the batch for a retry at a viable location.
        return false;
    }

    private void saveDurabilityToSourceStack() {
        if (sourceStack.isEmpty()) return;
        OrbStats base = OrbStats.fromItemStack(sourceStack);
        base.setDurability(stats.getDurability());
        base.saveToItemStack(sourceStack);
    }

    private boolean storeRecoveryBatch(OrbRecoverySavedData data) {
        if (pendingRecoveryItems.isEmpty()) return false;
        return ownerUuid != null ? data.storeForPlayer(ownerUuid, flightUuid(), pendingRecoveryItems)
                : data.storeForSource(sourceDimension == null ? level().dimension() : sourceDimension,
                        sourceBlockPos, flightUuid(), pendingRecoveryItems, isSelfDestructing());
    }

    private boolean isSelfDestructing() {
        return splitGeneration == 0 && stats.getRecoveryMode() == OrbStats.RecoveryMode.DESTROY;
    }

    private void prepareRecoveryBatch(boolean includeOrb, boolean salvage) {
        recoveryStarted = true;
        pendingRecoveryItems = new ArrayList<>();
        boolean destroy = isSelfDestructing();
        if (!sourceStack.isEmpty()) {
            if (includeOrb) {
                saveDurabilityToSourceStack();
                pendingRecoveryItems.add(sourceStack.copy());
            } else if (destroy) {
                OrbStats backpack = OrbStats.fromItemStack(sourceStack);
                for (int slot = 0; slot < backpack.getCapacity(); slot++) {
                    // Successful nested launches already remove their item from sourceStack.
                    addDestroyCargo(backpack.getNestedOrbAt(slot));
                    addDestroyCargo(backpack.getStoredItemAt(slot));
                }
            }
        }
        // Disown the original fields after moving their assets into the persisted batch.
        sourceStack = ItemStack.EMPTY;
        for (ItemStack item : carriedItems) {
            if (destroy) addDestroyCargo(item);
            else if (!item.isEmpty()) pendingRecoveryItems.add(item);
        }
        carriedItems.clear();
        int shards = salvage ? stats.getDestroyShardYield() : 0;
        if (shards > 0) pendingRecoveryItems.add(new ItemStack(Items.AMETHYST_SHARD, shards));
        setDeltaMovement(Vec3.ZERO);
    }

    private void addDestroyCargo(ItemStack stack) {
        if (!stack.isEmpty() && !(stack.getItem() instanceof RuneItem) && !stack.is(ModItems.BLANK_RUNE.get())) {
            pendingRecoveryItems.add(stack);
        }
    }

    private boolean passesFluid() {
        return stats != null && entityData.get(DATA_FLUID_PASS);
    }

    @Override
    public boolean isPushedByFluid() {
        return !passesFluid() && super.isPushedByFluid();
    }

    @Override
    public boolean isPushedByFluid(FluidType type) {
        return !passesFluid() && super.isPushedByFluid(type);
    }

    @Override
    public void tick() {
        super.tick();
        if (isRemoved()) return;

        if (level() instanceof ServerLevel server) {
            var data = OrbRecoverySavedData.get(server.getServer());
            if (data.isFlightSettled(flightUuid())) {
                // An older snapshot must not replay an already-settled flight.
                recoveredSafely = true;
                discard();
                return;
            }
            if (pendingRecoveryItems == null && data.hasPartialDelivery(flightUuid())) {
                // Restore the journal before this older entity snapshot can recast or recreate assets.
                pendingRecoveryItems = data.latestRecoveryBatch(flightUuid(), List.of());
                sourceStack = ItemStack.EMPTY;
                carriedItems.clear();
                recoveryStarted = true;
            }
            if (pendingRecoveryItems != null) {
                if (entityData.get(DATA_RETURNING) && !mailOnlyRecovery) tickReturning();
                else finishRecovery(server);
                return;
            }
            if (stats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER
                    && !OrbTethers.get(server).isFlying(server, flightUuid())) {
                if (recoverWithoutDeathrattle()) discard();
                return;
            }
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
                    // A timer has no collision of its own: scan along current motion at its firing point.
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
        boolean inFluid = isInWater() || isInLava();
        double drag = inFluid ? (passesFluid() ? 1.0 : 0.92) : 0.988;
        vel = vel.scale(drag);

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
            if (isRemoved() || entityData.get(DATA_RETURNING)) return;
            if (!stats.isPierceEntities() && !level().isClientSide) {
                setPos(entityHit.getLocation());
                setDeltaMovement(vel.scale(-stats.getElasticity()));
                hasImpulse = true;
                return;
            }
        }

        // Solids and liquid surfaces have independent collision rules.
        if (phaseThroughTicks <= 0) {
            var impact = traceImpact(start, end);
            if (impact != null) {
                if (impact.waterSkip()) onWaterSkip(impact.hit(), vel);
                else onBounceBlock(impact.hit(), impact.lavaBounce(), vel);
                return;
            }
        }

        setPos(end);
    }

    private record Impact(BlockHitResult hit, boolean waterSkip, boolean lavaBounce) {}

    private Impact traceImpact(Vec3 start, Vec3 end) {
        var solid = level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Impact impact = solid.getType() == HitResult.Type.MISS ? null : new Impact(solid, false, false);
        if (passesFluid() || stats.getFluidMode() != OrbStats.FluidMode.BOUNCE) return impact;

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

    private void onWaterSkip(BlockHitResult hit, Vec3 incoming) {
        Vec3 reflected = WaterSkip.rebound(getDeltaMovement(), stats.getElasticity(), stats.getGravity());
        setPos(hit.getLocation().add(0, 0.045, 0));
        setDeltaMovement(reflected);
        finishBounce(hit, new Vec3(0, 1, 0), true, true, incoming);
    }

    private void onBounceBlock(BlockHitResult hit, boolean isFluid, Vec3 incoming) {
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
        finishBounce(hit, normal, isFluid, false, incoming);
    }

    private void finishBounce(BlockHitResult hit, Vec3 normal, boolean isFluid, boolean waterSkip, Vec3 incoming) {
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

        // Even if a paid modifier or recovery changes velocity, this collision's scans use the ray's input.
        Vec3 previousRadarVelocity = radarCastVelocity;
        radarCastVelocity = incoming;
        try {
            handleBounceCast(hit.getLocation(), hit.getBlockPos(), hit.getDirection(), isFluid, incoming.length());

            if (!entityData.get(DATA_RETURNING) && !isRemoved() && bounceCount + spentNestedBounces >= stats.getMaxBounces()) {
                beginRecovery();
            }
        } finally {
            radarCastVelocity = previousRadarVelocity;
        }
    }

    private EchoBounceOrbEntity resolveDurabilitySourceOrb() {
        UUID durabilityOwnerId = rootOrbUuid != null ? rootOrbUuid : (splitGeneration > 0 ? parentOrbUuid : null);
        if (durabilityOwnerId == null) {
            return this;
        }
        return findFlightOrb(durabilityOwnerId);
    }

    @Nullable
    private EchoBounceOrbEntity findFlightOrb(@Nullable UUID id) {
        if (id != null && level() instanceof ServerLevel sl
                && sl.getEntity(id) instanceof EchoBounceOrbEntity orb && orb.isAlive()) return orb;
        return null;
    }

    private void handleBounceCast(Vec3 pos, BlockPos blockPos, Direction face, boolean hitFluid, double incomingSpeed) {
        EchoBounceOrbEntity durabilityOrb = resolveDurabilitySourceOrb();
        OrbStats reservoir = durabilityOrb == null ? stats : durabilityOrb.stats;
        float ratio = reservoir.getMaxDurability() == 0 ? 0.0f
                : Mth.clamp((float) reservoir.getDurability() / reservoir.getMaxDurability(), 0.0f, 1.0f);
        OrbRuntimeContext context = new OrbRuntimeContext(bounceCount, incomingSpeed,
                getY(), hitFluid, ratio, getLastSampledSignal());
        EchoBounceOrbEntity programOrb = splitGeneration > 0 ? findFlightOrb(parentOrbUuid) : this;
        OrbDeckEngine usageSource = programOrb == null ? null : programOrb.deckEngine;
        List<CastState> states = deckEngine.drawBounceBlock(reservoir, context, splitGeneration > 0, usageSource);
        entityData.set(DATA_RING_COLOR, deckEngine.peekNextRuneColor(stats));

        for (CastState state : states) {
            int cost = state.getEffectiveDurabilityCost();
            if (cost > 0 && (durabilityOrb == null || !durabilityOrb.stats.consumeDurability(cost))) {
                // Do not arm effects that did not pay, or roll back earlier MAINs.
                if (level() instanceof ServerLevel sl) OrbEffects.fizzle(sl, pos, getVisualVariant());
                recoverCastOrbs(durabilityOrb);
                return;
            }
            deckEngine.commitTriggers(state, usageSource);
            if (cost > 0) durabilityOrb.syncTether(false);
            applyPaidCast(state, pos, blockPos, face);
            if (isRemoved() || entityData.get(DATA_RETURNING)) return;
        }

        if (!states.isEmpty() && durabilityOrb != null && durabilityOrb.stats.getMaxDurability() > 0
                && durabilityOrb.stats.getDurability() <= 0) {
            recoverCastOrbs(durabilityOrb);
        }
    }

    private void recoverCastOrbs(EchoBounceOrbEntity durabilityOrb) {
        if (durabilityOrb != null && durabilityOrb != this && !durabilityOrb.entityData.get(DATA_RETURNING)
                && !durabilityOrb.isRemoved()) {
            durabilityOrb.beginRecovery();
        }
        if (!entityData.get(DATA_RETURNING) && !isRemoved()) beginRecovery();
    }

    private void applyPaidCast(CastState state, Vec3 pos, BlockPos blockPos, Direction face) {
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
            Vec3 previousRadarVelocity = radarCastVelocity;
            radarCastVelocity = getDeltaMovement();
            try {
                for (CastState cs : triggers) {
                    executeCastState(cs, result.getLocation(), hit.blockPosition(), Direction.UP);
                }
            } finally {
                radarCastVelocity = previousRadarVelocity;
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
        if (ownerUuid != null && OrbRecoverySavedData.getActiveOrbCount(ownerUuid) + count
                > OrbRecoverySavedData.getMaxActiveOrbsPerPlayer()) {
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
            child.ownerUuid = ownerUuid;
            child.entityData.set(DATA_FLUID_PASS, passesFluid());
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
            child.entityData.set(DATA_HITBOX_SIZE, OrbStats.BASE_HITBOX_SIZE * SPLIT_HITBOX_SCALE);
            child.refreshDimensions();

            double angle = (2.0 * Math.PI * i) / count;
            Vec3 offset = new Vec3(Math.cos(angle) * 0.4, 0.25, Math.sin(angle) * 0.4);
            child.setDeltaMovement(baseVel.normalize().add(offset).normalize().scale(speed * 0.9));
            if (!level().addFreshEntity(child)) continue;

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
        RuneExecutor.execute(this, state, pos, blockPos, face,
                radarCastVelocity != null ? radarCastVelocity : getDeltaMovement());
        if (!level().isClientSide && !state.nestedOrbs.isEmpty()) {
            for (CastState.NestedOrbEntry entry : state.nestedOrbs) {
                if (!launchedNestedSlots.contains(entry.slotIndex())) {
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
        if (ownerUuid != null && OrbRecoverySavedData.getActiveOrbCount(ownerUuid)
                >= OrbRecoverySavedData.getMaxActiveOrbsPerPlayer()) return;
        OrbStats childBaseStats = orbItem.getOrCreateStats(nestedStack.copy());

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
        nestedEntity.ownerUuid = ownerUuid;
        nestedEntity.rootOrbUuid = this.rootOrbUuid != null ? this.rootOrbUuid
                : (this.parentOrbUuid != null ? this.parentOrbUuid : this.getUUID());
        Vec3 dir = getDeltaMovement().lengthSqr() > 1e-4 ? getDeltaMovement() : new Vec3(0.0, 0.35, 0.0);
        nestedEntity.launchInDirection(dir, effectiveChild);
        if (!level().addFreshEntity(nestedEntity)) return;

        // Commit only on successful spawn; quota/event rejection leaves the slot and budget untouched.
        spentNestedBounces++;
        launchedNestedSlots.add(slotIndex);
        childOrbUuids.add(nestedEntity.getUUID());
        if (!stats.getRecoveryMode().preservesOrbOnUnload()
                && stats.getRecoveryMode() != OrbStats.RecoveryMode.TETHER && !sourceStack.isEmpty()) {
            OrbStats hostBase = OrbStats.fromItemStack(sourceStack);
            hostBase.clearNestedOrbAt(slotIndex);
            hostBase.saveToItemStack(sourceStack);
        }
    }

    private void syncTether(boolean finished) {
        if (stats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER && level() instanceof ServerLevel sl) {
            var tethers = OrbTethers.get(sl);
            tethers.update(flightUuid(), stats.getDurability(), finished);
            ServerPlayer player = ownerUuid == null ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
            if (player != null) {
                var inv = player.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) tethers.refresh(sl, inv.getItem(i));
            }
            ServerLevel sourceLevel = sourceDimension == null ? sl : sl.getServer().getLevel(sourceDimension);
            if (sourceLevel != null && sourceBlockPos != null && sourceLevel.hasChunkAt(sourceBlockPos)
                    && sourceLevel.getBlockEntity(sourceBlockPos) instanceof net.minecraft.world.Container source) {
                for (int i = 0; i < source.getContainerSize(); i++) tethers.refresh(sl, source.getItem(i));
                source.setChanged();
            }
        }
    }

    private void beginRecovery() {
        if (!(level() instanceof ServerLevel server) || recoveryStarted || isRemoved()) return;
        recoveryStarted = true;
        if (OrbRecoverySavedData.get(server.getServer()).isFlightSettled(flightUuid())) {
            recoveredSafely = true;
            discard();
            return;
        }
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
        recallChildOrbs(true);
        settleBackpackNestedOrbs(hostMode);

        prepareRecoveryBatch(splitGeneration == 0 && hostMode.preservesOrbOnUnload(),
                splitGeneration == 0 && hostMode == OrbStats.RecoveryMode.DESTROY);
        if (splitGeneration == 0 && hostMode == OrbStats.RecoveryMode.RETURN) {
            this.noPhysics = true;
            this.entityData.set(DATA_RETURNING, true);
        } else {
            finishRecovery(server);
        }
    }

    private void finishRecovery(ServerLevel server) {
        var data = OrbRecoverySavedData.get(server.getServer());
        var mode = stats.getRecoveryMode();
        boolean tether = mode == OrbStats.RecoveryMode.TETHER;
        boolean teleport = splitGeneration == 0 && mode == OrbStats.RecoveryMode.TELEPORT;
        boolean returning = splitGeneration == 0 && mode == OrbStats.RecoveryMode.RETURN;
        boolean destroying = isSelfDestructing();
        if (tether) syncTether(true);

        ServerPlayer player = null;
        ServerLevel source = null;
        boolean deliverInWorld = true;
        if (mailOnlyRecovery || tether || teleport || returning) {
            if (!mailOnlyRecovery && getOwner() instanceof ServerPlayer candidate
                    && candidate.isAlive() && candidate.level() == server) player = candidate;
            if (!mailOnlyRecovery && player == null && sourceBlockPos != null) {
                ServerLevel target = sourceDimension == null ? server : server.getServer().getLevel(sourceDimension);
                if (target != null && target.hasChunkAt(sourceBlockPos)) source = target;
            }
            // Prefer insurance for an absent recipient; without any address, drop at the orb.
            deliverInWorld = player != null || source != null || ownerUuid == null && sourceBlockPos == null;
        }

        pendingRecoveryItems = data.latestRecoveryBatch(flightUuid(), pendingRecoveryItems);
        boolean hadAssets = !pendingRecoveryItems.isEmpty();
        Vec3 dropPos = player != null ? player.position() : source != null ? Vec3.atCenterOf(sourceBlockPos) : position();
        if (hadAssets && deliverInWorld && destroying) {
            dropPos = OrbRecoverySavedData.findSafeDropPos(server, blockPosition());
            deliverInWorld = dropPos != null;
        }
        if (hadAssets && deliverInWorld) {
            ServerLevel target = source == null ? server : source;
            List<ItemStack> remainder = new ArrayList<>();
            boolean deliveredAny = false;
            for (ItemStack stack : pendingRecoveryItems) {
                ItemStack rest = player != null ? OrbRecoverySavedData.insertIntoPlayer(player, stack)
                        : source != null ? OrbRecoverySavedData.insertIntoSource(source, sourceBlockPos, stack) : stack;
                if (OrbRecoverySavedData.tryDrop(target, dropPos, rest, player != null, destroying)) rest = ItemStack.EMPTY;
                if (!rest.isEmpty()) remainder.add(rest);
                deliveredAny |= rest.getCount() < stack.getCount();
            }
            pendingRecoveryItems = remainder;
            // Persist a partially delivered transaction, so a stale chunk cannot recreate the amounts already sent.
            if (deliveredAny && !remainder.isEmpty()) data.recordPartialDelivery(flightUuid(), remainder);
        }
        if (!pendingRecoveryItems.isEmpty()) {
            // Direct delivery was rejected: players can fall back to their persistent mailbox.
            // A loaded ownerless source/drop instead retains its entity and exact remainder for retry.
            if (ownerUuid != null) {
                if (!data.storeForPlayer(ownerUuid, flightUuid(), pendingRecoveryItems)) return;
            } else if ((deliverInWorld && !destroying) || !storeRecoveryBatch(data)) {
                return;
            }
        } else if (hadAssets || tether || data.hasPartialDelivery(flightUuid())) {
            data.claimFlight(flightUuid());
        }

        if (teleport && (player != null || source != null)) {
            server.sendParticles(ParticleTypes.PORTAL, getX(), getY(), getZ(), 18, 0.2, 0.2, 0.2, 0.1);
            if (player != null) {
                server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT,
                        SoundSource.PLAYERS, 0.6f, 1.3f);
            } else {
                Vec3 center = Vec3.atCenterOf(sourceBlockPos);
                source.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z, 18, 0.25, 0.25, 0.25, 0.1);
                source.playSound(null, sourceBlockPos, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, 0.6f, 1.3f);
            }
        } else if (returning && (player != null || source != null)) {
            Vec3 center = player != null ? player.position() : Vec3.atCenterOf(sourceBlockPos);
            (source == null ? server : source).playSound(null, center.x, center.y, center.z,
                    SoundEvents.ITEM_PICKUP, player != null ? SoundSource.PLAYERS : SoundSource.BLOCKS, 0.6f, 1.2f);
        } else if (mode == OrbStats.RecoveryMode.DESTROY && !mailOnlyRecovery) {
            server.sendParticles(ParticleTypes.ENCHANT, getX(), getY(), getZ(), 24, 0.35, 0.35, 0.35, 0.1);
            server.sendParticles(ParticleTypes.END_ROD, getX(), getY(), getZ(), 8, 0.2, 0.2, 0.2, 0.02);
            server.playSound(null, getX(), getY(), getZ(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.8f, 0.7f);
        }
        pendingRecoveryItems = null;
        recoveredSafely = true;
        discard();
    }

    private void settleBackpackNestedOrbs(OrbStats.RecoveryMode hostMode) {
        // DESTROY moves unlaunched nested orbs into its recovery batch instead of clearing them here.
        if (hostMode != OrbStats.RecoveryMode.NONE || sourceStack.isEmpty()) return;
        OrbStats hostBase = OrbStats.fromItemStack(sourceStack);
        if (hostBase.settleNestedOrbs(hostMode)) hostBase.saveToItemStack(sourceStack);
    }

    private void recallChildOrbs(boolean triggerDeathrattles) {
        if (childOrbUuids.isEmpty() || !(level() instanceof ServerLevel sl)) {
            return;
        }
        List<UUID> pending = new ArrayList<>(childOrbUuids);
        childOrbUuids.clear();
        var data = OrbRecoverySavedData.get(sl.getServer());
        for (UUID childId : pending) {
            if (sl.getEntity(childId) instanceof EchoBounceOrbEntity child && !child.isRemoved()) {
                if (data.isFlightSettled(child.flightUuid())) {
                    child.recoveredSafely = true;
                    child.discard();
                    continue;
                }
                // A child already settling owns its own persisted remainder. Do not transfer stale cargo.
                if (child.pendingRecoveryItems != null || data.hasPartialDelivery(child.flightUuid())) continue;
                if (!child.carriedItems.isEmpty()) {
                    this.carriedItems.addAll(child.carriedItems);
                    child.carriedItems.clear();
                }
                if (triggerDeathrattles) child.beginRecovery();
                else child.discard();
            }
        }
    }

    private void tickReturning() {
        if (!(level() instanceof ServerLevel server)) return;
        Vec3 target = null;
        if (getOwner() instanceof ServerPlayer player && player.isAlive() && player.level() == server) {
            target = player.getEyePosition().subtract(0, 0.3, 0);
        } else if (sourceBlockPos != null && (sourceDimension == null || sourceDimension.equals(server.dimension()))
                && server.hasChunkAt(sourceBlockPos)) {
            target = Vec3.atCenterOf(sourceBlockPos);
        }
        Vec3 diff = target == null ? Vec3.ZERO : target.subtract(position());
        double dist = diff.length();
        if (dist < 1.35 || tickCount > 800) {
            setDeltaMovement(Vec3.ZERO);
            finishRecovery(server);
            return;
        }
        Vec3 move = diff.normalize().scale(Math.min(1.6, Math.max(0.7, dist * 0.25)));
        setDeltaMovement(move);
        setPos(position().add(move));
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

    private EchoBounceOrbEntity signalMemory() {
        EchoBounceOrbEntity mother = splitGeneration > 0 ? findFlightOrb(parentOrbUuid) : null;
        return mother == null ? this : mother;
    }

    public int getLastSampledSignal() {
        return signalMemory().lastSampledSignal;
    }

    public int getRedstonePulseStrength() {
        var memory = signalMemory();
        return memory.hasSampledSignal ? memory.lastSampledSignal : 15;
    }

    public void setLastSampledSignal(int strength) {
        var memory = signalMemory();
        memory.lastSampledSignal = Mth.clamp(strength, 0, 15);
        memory.hasSampledSignal = true;
    }

    public void amplifyCurrentSpeed(float powerMultiplier) {
        if (!Float.isFinite(powerMultiplier) || powerMultiplier <= 0) return;
        // A hovered ball is stationary but has a saved velocity to apply when released.
        boolean hovering = hoverTicksRemaining > 0;
        Vec3 speed = hovering ? savedHoverVelocity : getDeltaMovement();
        Vec3 accelerated = speed.scale(1.0 + 0.10 * powerMultiplier);
        if (accelerated.lengthSqr() > MAX_SPEED * MAX_SPEED) {
            accelerated = accelerated.normalize().scale(MAX_SPEED);
        }
        if (hovering) savedHoverVelocity = accelerated;
        else setDeltaMovement(accelerated);
    }

    @Nullable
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
        if (pendingRecoveryItems != null) {
            ListTag pending = new ListTag();
            pendingRecoveryItems.forEach(stack -> pending.add(stack.save(new CompoundTag())));
            tag.put("PendingRecoveryItems", pending);
            tag.putBoolean("MailOnlyRecovery", mailOnlyRecovery);
        }
        tag.putBoolean("RecoveryStarted", recoveryStarted);
        tag.putInt("FlightAge", tickCount);
        if (ownerUuid != null) tag.putUUID("OwnerUuid", ownerUuid);
        tag.putUUID("FlightUuid", flightUuid());
        tag.putFloat("HitboxSize", getHitboxSize());
        tag.putInt("HoverTicksRemaining", hoverTicksRemaining);
        CompoundTag hoverVelocity = new CompoundTag();
        hoverVelocity.putDouble("X", savedHoverVelocity.x);
        hoverVelocity.putDouble("Y", savedHoverVelocity.y);
        hoverVelocity.putDouble("Z", savedHoverVelocity.z);
        tag.put("SavedHoverVelocity", hoverVelocity);
        tag.putInt("PhaseThroughTicks", phaseThroughTicks);
        tag.putBoolean("HomingActive", homingActive);
        tag.putBoolean("OwnerHomingActive", ownerHomingActive);
        tag.putBoolean("TrackMotherActive", trackMotherActive);
        tag.putBoolean("GroundHugActive", groundHugActive);
        tag.putLong("LastBounceTick", lastBounceTick);
        tag.putInt("LastSampledSignal", lastSampledSignal);
        tag.putBoolean("HasSampledSignal", hasSampledSignal);
        tag.putIntArray("LaunchedNestedSlots", launchedNestedSlots.stream().mapToInt(Integer::intValue).sorted().toArray());
        ListTag children = new ListTag();
        childOrbUuids.forEach(id -> children.add(NbtUtils.createUUID(id)));
        tag.put("ChildOrbUuids", children);

        ListTag carriedTag = new ListTag();
        for (ItemStack s : carriedItems) {
            if (!s.isEmpty()) carriedTag.add(s.save(new CompoundTag()));
        }
        tag.put("CarriedItems", carriedTag);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        sourceStack = ItemStack.of(tag.getCompound("SourceStack"));
        ownerUuid = tag.hasUUID("OwnerUuid") ? tag.getUUID("OwnerUuid")
                : tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        flightUuid = tag.hasUUID("FlightUuid") ? tag.getUUID("FlightUuid") : getUUID();
        entityData.set(DATA_VISUAL_VARIANT, tag.contains("VisualVariant") ? tag.getInt("VisualVariant")
                : OrbVisuals.variantOf(sourceStack));
        impactTargetUuid = tag.hasUUID("ImpactTarget") ? tag.getUUID("ImpactTarget") : null;
        if (tag.contains("OrbStats", Tag.TAG_COMPOUND)) {
            stats.load(tag.getCompound("OrbStats"));
            entityData.set(DATA_FLUID_PASS, stats.getFluidMode() == OrbStats.FluidMode.PASS);
        }
        deckEngine.initFromStats(stats, level().random, false);
        if (tag.contains("DeckEngine", Tag.TAG_COMPOUND)) {
            deckEngine.load(tag.getCompound("DeckEngine"));
        }
        entityData.set(DATA_RING_COLOR, deckEngine.peekNextRuneColor(stats));
        orbImmune = deckEngine.hasModifier("mod_orb_immune") || stats.getNonEmptyRunes().contains("mod_orb_immune");
        groundHugActive = tag.contains("GroundHugActive") ? tag.getBoolean("GroundHugActive")
                : deckEngine.hasModifier("ground_hug") || stats.getNonEmptyRunes().contains("ground_hug");
        bounceCount = tag.getInt("BounceCount");
        spentNestedBounces = tag.getInt("SpentNestedBounces");
        splitGeneration = tag.getInt("SplitGeneration");
        float size = OrbStats.BASE_HITBOX_SIZE;
        if (splitGeneration > 0) {
            size *= SPLIT_HITBOX_SCALE;
            if (tag.contains("HitboxSize", Tag.TAG_ANY_NUMERIC) && Float.isFinite(tag.getFloat("HitboxSize"))) {
                size = OrbStats.clampHitboxSize(tag.getFloat("HitboxSize"));
            }
        }
        entityData.set(DATA_HITBOX_SIZE, size);
        refreshDimensions();
        hoverTicksRemaining = Math.max(0, tag.getInt("HoverTicksRemaining"));
        CompoundTag hoverVelocity = tag.getCompound("SavedHoverVelocity");
        savedHoverVelocity = new Vec3(hoverVelocity.getDouble("X"), hoverVelocity.getDouble("Y"), hoverVelocity.getDouble("Z"));
        entityData.set(DATA_HOVERING, hoverTicksRemaining > 0);
        phaseThroughTicks = Math.max(0, tag.getInt("PhaseThroughTicks"));
        homingActive = tag.getBoolean("HomingActive");
        ownerHomingActive = tag.getBoolean("OwnerHomingActive");
        trackMotherActive = tag.getBoolean("TrackMotherActive");
        lastBounceTick = tag.contains("LastBounceTick", Tag.TAG_ANY_NUMERIC) ? tag.getLong("LastBounceTick") : -100L;
        lastSampledSignal = Mth.clamp(tag.getInt("LastSampledSignal"), 0, 15);
        // Old saves used zero for both an absent sample and a real zero sample.
        hasSampledSignal = tag.contains("HasSampledSignal", Tag.TAG_BYTE)
                ? tag.getBoolean("HasSampledSignal") : lastSampledSignal != 0;
        launchedNestedSlots.clear();
        for (int slot : tag.getIntArray("LaunchedNestedSlots")) {
            if (slot >= 0 && slot < stats.getCapacity()) launchedNestedSlots.add(slot);
        }
        childOrbUuids.clear();
        for (Tag id : tag.getList("ChildOrbUuids", Tag.TAG_INT_ARRAY)) {
            if (((net.minecraft.nbt.IntArrayTag) id).size() == 4) childOrbUuids.add(NbtUtils.loadUUID(id));
        }
        parentOrbUuid = tag.hasUUID("ParentOrbUuid") ? tag.getUUID("ParentOrbUuid") : null;
        rootOrbUuid = tag.hasUUID("RootOrbUuid") ? tag.getUUID("RootOrbUuid") : null;
        sourceBlockPos = tag.contains("SourceBlockPos", Tag.TAG_COMPOUND)
                ? NbtUtils.readBlockPos(tag.getCompound("SourceBlockPos"))
                : null;
        sourceDimension = tag.contains("SourceDimension", Tag.TAG_STRING)
                ? ResourceKey.create(Registries.DIMENSION, new ResourceLocation(tag.getString("SourceDimension")))
                : null;
        boolean returning = tag.getBoolean("Returning");
        entityData.set(DATA_RETURNING, returning);
        noPhysics = returning;
        recoveryStarted = returning || tag.getBoolean("RecoveryStarted");
        pendingRecoveryItems = null;
        mailOnlyRecovery = tag.getBoolean("MailOnlyRecovery");
        tickCount = Math.max(0, tag.getInt("FlightAge"));

        carriedItems.clear();
        ListTag carriedTag = tag.getList("CarriedItems", Tag.TAG_COMPOUND);
        for (int i = 0; i < carriedTag.size(); i++) {
            ItemStack s = ItemStack.of(carriedTag.getCompound(i));
            if (!s.isEmpty()) carriedItems.add(s);
        }
        if (tag.contains("PendingRecoveryItems", Tag.TAG_LIST)) {
            pendingRecoveryItems = new ArrayList<>();
            for (Tag value : tag.getList("PendingRecoveryItems", Tag.TAG_COMPOUND)) {
                ItemStack item = ItemStack.of((CompoundTag) value);
                if (!item.isEmpty()) pendingRecoveryItems.add(item);
            }
            recoveryStarted = true;
        } else if (returning || tag.getBoolean("PendingTeleportRecovery")) {
            prepareRecoveryBatch(true, false);
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
