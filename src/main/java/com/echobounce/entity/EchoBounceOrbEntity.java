package com.echobounce.entity;

import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
import com.echobounce.engine.OrbDeckEngine;
import com.echobounce.registry.ModEntities;
import com.echobounce.rune.RuneExecutor;
import com.echobounce.safety.OrbRecoverySavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Programmable bouncing orb entity with Noita deck engine, dynamic hitbox,
 * 4 recovery modes, anti-loss insurance, magnet item storage, and split safety.
 */
public class EchoBounceOrbEntity extends Projectile {

    private static final EntityDataAccessor<Float> DATA_HITBOX_SIZE =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_RING_COLOR =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_WRAP_DELAY =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_RETURNING =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_HOVERING =
            SynchedEntityData.defineId(EchoBounceOrbEntity.class, EntityDataSerializers.BOOLEAN);

    private static final double MAX_SPEED = 2.5;
    private static final int MIN_BOUNCE_INTERVAL = 2;
    private static final int MAX_SPLIT_GENERATION = 2;

    private ItemStack sourceStack = ItemStack.EMPTY;
    private OrbStats stats = new OrbStats();
    private final OrbDeckEngine deckEngine = new OrbDeckEngine();
    private final List<ItemStack> carriedItems = new ArrayList<>();

    private int bounceCount = 0;
    private int splitGeneration = 0;
    private UUID parentOrbUuid = null;
    private long lastBounceTick = -100L;
    private int hoverTicksRemaining = 0;
    private Vec3 savedHoverVelocity = Vec3.ZERO;
    private int phaseThroughTicks = 0;
    private boolean homingActive = false;
    private boolean groundHugActive = false;
    private boolean orbImmune = false;
    private boolean recoveredSafely = false;
    private boolean trackedCount = false;

    public EchoBounceOrbEntity(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
        this.noPhysics = false;
    }

    public EchoBounceOrbEntity(Level level, LivingEntity owner, ItemStack sourceStack, OrbStats stats) {
        this(ModEntities.ECHO_BOUNCE_ORB.get(), level);
        this.setOwner(owner);
        this.setPos(owner.getX(), owner.getEyeY() - 0.15, owner.getZ());
        this.sourceStack = sourceStack.copy();
        this.stats = stats;
        this.deckEngine.initFromStats(stats, level.random);
        this.orbImmune = this.deckEngine.hasModifier("mod_orb_immune");

        this.entityData.set(DATA_HITBOX_SIZE, stats.getHitboxSize());
        this.entityData.set(DATA_RING_COLOR, deckEngine.peekNextRuneColor(stats));
        this.entityData.set(DATA_WRAP_DELAY, false);
        this.refreshDimensions();
    }

    public void launchFromPlayer(LivingEntity shooter, OrbStats stats) {
        Vec3 look = shooter.getLookAngle();
        double speed = Mth.clamp(stats.getLaunchSpeed(), 0.4, MAX_SPEED);
        float spreadRad = (float) Math.toRadians(Math.max(0.0f, stats.getSpread()));
        Vec3 dir = look.add(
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
        this.entityData.define(DATA_WRAP_DELAY, false);
        this.entityData.define(DATA_RETURNING, false);
        this.entityData.define(DATA_HOVERING, false);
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
            if (trackedCount && getOwner() != null) {
                OrbRecoverySavedData.decrementActiveOrbCount(getOwner().getUUID());
                trackedCount = false;
            }
            // Anti-loss insurance for recoverable orbs
            if (!recoveredSafely && splitGeneration == 0 && stats.getRecoveryMode() != OrbStats.RecoveryMode.NONE) {
                if (reason == RemovalReason.UNLOADED_TO_CHUNK
                        || reason == RemovalReason.CHANGED_DIMENSION
                        || reason == RemovalReason.UNLOADED_WITH_PLAYER) {
                    backupToSavedData();
                }
            }
        }
        super.remove(reason);
    }

    private void backupToSavedData() {
        Entity owner = getOwner();
        UUID ownerId = owner != null ? owner.getUUID() : null;
        if (ownerId == null || !(level() instanceof ServerLevel sl) || sl.getServer() == null) return;
        OrbRecoverySavedData data = OrbRecoverySavedData.get(sl.getServer());
        stats.syncResonance(level().getGameTime());
        stats.saveToItemStack(sourceStack);
        data.storeForPlayer(ownerId, sourceStack);
        for (ItemStack carried : carriedItems) {
            data.storeForPlayer(ownerId, carried);
        }
        carriedItems.clear();
        recoveredSafely = true;
    }

    @Override
    public void tick() {
        super.tick();

        int maxLifeTicks = Math.max(600, stats.getMaxBounces() * 120);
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
                level().addParticle(ParticleTypes.END_ROD, getX(), getY(), getZ(), 0, 0.01, 0);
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
        // Apply gravity
        vel = vel.add(0.0, -stats.getGravity(), 0.0);

        // Homing modifier
        if (!level().isClientSide && homingActive) {
            LivingEntity target = findNearestTarget(10.0);
            if (target != null) {
                Vec3 toTarget = target.getEyePosition().subtract(position()).normalize().scale(vel.length());
                vel = vel.lerp(toTarget, 0.22);
            }
        }

        // Ground hug modifier
        if (groundHugActive) {
            BlockPos below = BlockPos.containing(getX(), getY() - 0.6, getZ());
            if (!level().getBlockState(below).isAir()) {
                vel = new Vec3(vel.x, Math.max(vel.y, 0.02), vel.z);
            }
        }

        // Clamp speed to MAX_SPEED (2.5 blocks/tick)
        if (vel.length() > MAX_SPEED) {
            vel = vel.normalize().scale(MAX_SPEED);
        }
        setDeltaMovement(vel);

        Vec3 start = position();
        Vec3 end = start.add(vel);

        // Check entity hit
        EntityHitResult entityHit = findHitEntity(start, end);
        if (entityHit != null) {
            onHitEntity(entityHit);
            if (!stats.isPierceEntities() && !level().isClientSide) {
                Vec3 bounced = vel.scale(-stats.getElasticity());
                setDeltaMovement(bounced);
            }
        }

        // Check block / fluid hit
        if (phaseThroughTicks <= 0) {
            ClipContext.Fluid fluidClip = stats.getFluidMode() == OrbStats.FluidMode.BOUNCE
                    ? ClipContext.Fluid.ANY
                    : ClipContext.Fluid.NONE;
            BlockHitResult blockHit = level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, fluidClip, this));
            if (blockHit.getType() != HitResult.Type.MISS) {
                BlockState hitState = level().getBlockState(blockHit.getBlockPos());
                boolean isFluid = !hitState.getFluidState().isEmpty();
                if (isFluid && stats.getFluidMode() == OrbStats.FluidMode.PASS) {
                    setPos(end);
                } else {
                    onBounceBlock(blockHit, isFluid);
                    return;
                }
            }
        }

        setPos(end);

        if (level().isClientSide && tickCount % 2 == 0) {
            int c = entityData.get(DATA_RING_COLOR);
            level().addParticle(ParticleTypes.ENCHANT, getX(), getY(), getZ(), 0, 0, 0);
        }
    }

    private void onBounceBlock(BlockHitResult hit, boolean isFluid) {
        Vec3 vel = getDeltaMovement();
        Direction face = hit.getDirection();
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());

        // Reflect velocity: v' = v - 2(v.n)n
        double dot = vel.dot(normal);
        Vec3 reflected = vel.subtract(normal.scale(2.0 * dot)).scale(stats.getElasticity());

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

        if (level().isClientSide) return;

        // Global bounce debounce: minBounceInterval = 2 ticks
        long now = level().getGameTime();
        if (now - lastBounceTick < MIN_BOUNCE_INTERVAL) {
            return;
        }
        lastBounceTick = now;
        bounceCount++;

        if (isFluid && stats.getFluidMode() == OrbStats.FluidMode.BOUNCE) {
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL, 0.5f, 1.4f);
        }

        // Execute deck draw on bounce
        handleBounceCast(hit.getLocation(), hit.getBlockPos(), hit.getDirection());

        if (bounceCount >= stats.getMaxBounces()) {
            beginRecovery();
        }
    }

    private EchoBounceOrbEntity resolveEnergySourceOrb() {
        if (splitGeneration <= 0) {
            return this;
        }
        if (parentOrbUuid != null && level() instanceof ServerLevel sl) {
            Entity parent = sl.getEntity(parentOrbUuid);
            if (parent instanceof EchoBounceOrbEntity mother && mother.isAlive()) {
                return mother;
            }
        }
        return null;
    }

    private void handleBounceCast(Vec3 pos, BlockPos blockPos, Direction face) {
        EchoBounceOrbEntity energyOrb = resolveEnergySourceOrb();
        float resRatio = 0.0f;
        if (energyOrb != null) {
            energyOrb.stats.syncResonance(level().getGameTime());
            resRatio = energyOrb.stats.getMaxResonance() > 0
                    ? energyOrb.stats.getResonance() / energyOrb.stats.getMaxResonance()
                    : 0.0f;
        }
        OrbDeckEngine.BounceResult result = deckEngine.drawBounceBlock(stats, random, resRatio);

        entityData.set(DATA_WRAP_DELAY, result.wrapDelayRemaining > 0);
        entityData.set(DATA_RING_COLOR, deckEngine.peekNextRuneColor(stats));

        if (result.skippedWrapDelay) {
            level().playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_CLUSTER_STEP, SoundSource.PLAYERS, 0.5f, 0.6f);
            return;
        }

        CastState state = result.immediateCast;
        if (state == null || state.isEmpty()) return;

        float cost = state.getEffectiveResonanceCost();
        boolean paid = cost <= 0.0f || (energyOrb != null && energyOrb.stats.consumeResonance(cost, level().getGameTime()));
        if (!paid && state.bloodPact && getOwner() instanceof LivingEntity living && living.getHealth() > 2.0f) {
            float hpCost = Math.max(1.0f, cost * 0.1f);
            living.hurt(level().damageSources().magic(), Math.min(hpCost, living.getHealth() - 1.0f));
            paid = true;
        }

        if (!paid) {
            // Low dull thud + gray smoke particles
            level().playSound(null, pos.x, pos.y, pos.z, SoundEvents.NOTE_BLOCK_BASS.get(), SoundSource.PLAYERS, 0.8f, 0.5f);
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 6, 0.15, 0.15, 0.15, 0.02);
            }
            return;
        }

        // Ascending amethyst chime
        float pitch = 0.8f + (bounceCount % 8) * 0.1f;
        level().playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7f, pitch);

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

        // Split pattern
        if (!"NONE".equals(state.splitPattern) && splitGeneration < MAX_SPLIT_GENERATION) {
            spawnSplitChildren(state.splitPattern, pos);
        }

        executeCastState(state, pos, blockPos, face);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (level().isClientSide) return;
        Entity hit = result.getEntity();
        if (hit == getOwner() && tickCount < 5) return;

        // Trigger on-hit payloads
        if (!deckEngine.getOnHitTriggers().isEmpty()) {
            List<CastState> triggers = new ArrayList<>(deckEngine.getOnHitTriggers());
            deckEngine.getOnHitTriggers().clear();
            for (CastState cs : triggers) {
                executeCastState(cs, result.getLocation(), hit.blockPosition(), Direction.UP);
            }
        }
    }

    private void spawnSplitChildren(String pattern, Vec3 pos) {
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

        Vec3 baseVel = getDeltaMovement();
        double speed = Math.max(0.6, baseVel.length());
        for (int i = 0; i < count; i++) {
            OrbStats childStats = new OrbStats();
            childStats.load(stats.save());
            // Force NONE recovery and zero own energy on all split children (they consume mother orb's energy)
            childStats.setRecoveryMode(OrbStats.RecoveryMode.NONE);
            childStats.setMaxBounces(Math.max(1, stats.getMaxBounces() / 2));
            childStats.setMaxResonance(0.0f);
            childStats.setResonance(0.0f);
            childStats.setRegenPerTick(0.0f);

            EchoBounceOrbEntity child = new EchoBounceOrbEntity(ModEntities.ECHO_BOUNCE_ORB.get(), level());
            child.setOwner(getOwner());
            child.setPos(pos.x, pos.y, pos.z);
            child.stats = childStats;
            child.splitGeneration = this.splitGeneration + 1;
            child.parentOrbUuid = this.parentOrbUuid != null ? this.parentOrbUuid : this.getUUID();
            child.deckEngine.initFromStats(childStats, random);
            child.entityData.set(DATA_HITBOX_SIZE, Math.max(0.25f, childStats.getHitboxSize() * 0.8f));
            child.refreshDimensions();

            double angle = (2.0 * Math.PI * i) / count;
            Vec3 offset = new Vec3(Math.cos(angle) * 0.4, 0.25, Math.sin(angle) * 0.4);
            child.setDeltaMovement(baseVel.normalize().add(offset).normalize().scale(speed * 0.9));
            level().addFreshEntity(child);
        }
    }

    /**
     * Dispatches active rune effects. Implemented in full in Stage 3.
     */
    protected void executeCastState(CastState state, Vec3 pos, BlockPos blockPos, Direction face) {
        RuneExecutor.execute(this, state, pos, blockPos, face);
    }

    private void beginRecovery() {
        if (level().isClientSide) return;

        // Fire deathrattles
        if (!deckEngine.getDeathrattles().isEmpty()) {
            List<CastState> dr = new ArrayList<>(deckEngine.getDeathrattles());
            deckEngine.getDeathrattles().clear();
            for (CastState cs : dr) {
                executeCastState(cs, position(), blockPosition(), Direction.UP);
            }
        }

        if (splitGeneration > 0 || stats.getRecoveryMode() == OrbStats.RecoveryMode.NONE) {
            recoveredSafely = true;
            discard();
            return;
        }

        stats.syncResonance(level().getGameTime());
        stats.saveToItemStack(sourceStack);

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
                } else {
                    backupToSavedData();
                    discard();
                }
            }
            default -> {
                recoveredSafely = true;
                discard();
            }
        }
    }

    private void tickReturning() {
        if (level().isClientSide) return;
        Entity owner = getOwner();
        if (!(owner instanceof ServerPlayer sp) || !sp.isAlive() || sp.level() != level()) {
            backupToSavedData();
            discard();
            return;
        }
        Vec3 target = sp.getEyePosition().subtract(0, 0.3, 0);
        Vec3 diff = target.subtract(position());
        double dist = diff.length();
        if (dist < 1.35 || tickCount > 800) {
            stats.syncResonance(level().getGameTime());
            stats.saveToItemStack(sourceStack);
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

    private LivingEntity findNearestTarget(double radius) {
        AABB box = getBoundingBox().inflate(radius);
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, box)) {
            if (e == getOwner() || !e.isAlive()) continue;
            double d = e.distanceToSqr(this);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }

    public int getRingColor() {
        return entityData.get(DATA_RING_COLOR);
    }

    public boolean isWrapDelayActive() {
        return entityData.get(DATA_WRAP_DELAY);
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

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (!sourceStack.isEmpty()) {
            tag.put("SourceStack", sourceStack.save(new CompoundTag()));
        }
        tag.put("OrbStats", stats.save());
        tag.put("DeckEngine", deckEngine.save());
        tag.putInt("BounceCount", bounceCount);
        tag.putInt("SplitGeneration", splitGeneration);
        if (parentOrbUuid != null) {
            tag.putUUID("ParentOrbUuid", parentOrbUuid);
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
        if (tag.contains("OrbStats", Tag.TAG_COMPOUND)) {
            stats.load(tag.getCompound("OrbStats"));
            entityData.set(DATA_HITBOX_SIZE, stats.getHitboxSize());
            refreshDimensions();
        }
        if (tag.contains("DeckEngine", Tag.TAG_COMPOUND)) {
            deckEngine.load(tag.getCompound("DeckEngine"));
        }
        orbImmune = deckEngine.hasModifier("mod_orb_immune") || stats.getNonEmptyRunes().contains("mod_orb_immune");
        bounceCount = tag.getInt("BounceCount");
        splitGeneration = tag.getInt("SplitGeneration");
        parentOrbUuid = tag.hasUUID("ParentOrbUuid") ? tag.getUUID("ParentOrbUuid") : null;
        entityData.set(DATA_RETURNING, tag.getBoolean("Returning"));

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
