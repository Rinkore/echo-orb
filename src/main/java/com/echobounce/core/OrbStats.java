package com.echobounce.core;

import com.echobounce.rune.RuneRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Stores and manages all programmable orb attributes in ItemStack NBT.
 * Uses an N x N backpack grid (2x2 up to 6x6) and lazy resonance regeneration.
 */
public class OrbStats {

    public static final String NBT_ROOT = "OrbStats";
    public static final int MIN_GRID_SIZE = 2;
    public static final int MAX_GRID_SIZE = 6;

    public enum FluidMode {
        NORMAL,
        PASS,
        BOUNCE;

        public static FluidMode fromName(String name) {
            for (FluidMode mode : values()) {
                if (mode.name().equalsIgnoreCase(name)) {
                    return mode;
                }
            }
            return NORMAL;
        }
    }

    public enum RecoveryMode {
        NONE,
        DROP,
        RETURN,
        TELEPORT;

        public static RecoveryMode fromName(String name) {
            for (RecoveryMode mode : values()) {
                if (mode.name().equalsIgnoreCase(name)) {
                    return mode;
                }
            }
            return DROP;
        }
    }

    // Backpack grid & resonance attributes
    private int gridSize = 3; // 3x3 = 9 slots
    private float maxResonance = 100.0f;
    private float resonance = 100.0f;
    private float regenPerTick = 0.5f;
    private long lastRegenTime = 0L;
    private final List<String> alwaysCast = new ArrayList<>();
    private float spread = 2.0f;

    // Physics & ballistics attributes
    private float elasticity = 0.85f;
    private int maxBounces = 2;
    private float gravity = 0.04f;
    private float launchSpeed = 1.35f;
    private float hitboxSize = 0.35f;
    private FluidMode fluidMode = FluidMode.NORMAL;
    private boolean pierceEntities = false;

    // Recovery mode
    private RecoveryMode recoveryMode = RecoveryMode.DROP;

    // Socketed runes (fixed size == gridSize * gridSize, "" for empty)
    private final List<String> runes = new ArrayList<>();

    public OrbStats() {
        ensureCapacitySize();
    }

    public static OrbStats fromItemStack(ItemStack stack) {
        OrbStats stats = new OrbStats();
        CompoundTag root = stack.getTag();
        if (root != null && root.contains(NBT_ROOT, Tag.TAG_COMPOUND)) {
            stats.load(root.getCompound(NBT_ROOT));
        } else {
            stats.ensureCapacitySize();
        }
        return stats;
    }

    public void saveToItemStack(ItemStack stack) {
        stack.getOrCreateTag().put(NBT_ROOT, save());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("GridSize", gridSize);
        tag.putInt("Capacity", getCapacity());
        tag.putFloat("MaxResonance", maxResonance);
        tag.putFloat("Resonance", resonance);
        tag.putFloat("RegenPerTick", regenPerTick);
        tag.putLong("LastRegenTime", lastRegenTime);
        tag.putFloat("Spread", spread);

        ListTag alwaysTag = new ListTag();
        for (String r : alwaysCast) {
            if (r != null && !r.isEmpty()) {
                alwaysTag.add(StringTag.valueOf(r));
            }
        }
        tag.put("AlwaysCast", alwaysTag);

        tag.putFloat("Elasticity", elasticity);
        tag.putInt("MaxBounces", maxBounces);
        tag.putFloat("Gravity", gravity);
        tag.putFloat("LaunchSpeed", launchSpeed);
        tag.putFloat("HitboxSize", hitboxSize);
        tag.putString("FluidMode", fluidMode.name());
        tag.putBoolean("PierceEntities", pierceEntities);
        tag.putString("RecoveryMode", recoveryMode.name());

        ensureCapacitySize();
        ListTag runesTag = new ListTag();
        for (String r : runes) {
            runesTag.add(StringTag.valueOf(r == null ? "" : r));
        }
        tag.put("Runes", runesTag);
        return tag;
    }

    public void load(CompoundTag tag) {
        if (tag.contains("GridSize")) {
            gridSize = Mth.clamp(tag.getInt("GridSize"), MIN_GRID_SIZE, MAX_GRID_SIZE);
        } else if (tag.contains("Capacity")) {
            int cap = tag.getInt("Capacity");
            gridSize = Mth.clamp((int) Math.ceil(Math.sqrt(cap)), MIN_GRID_SIZE, MAX_GRID_SIZE);
        }
        if (tag.contains("MaxResonance")) maxResonance = Math.max(0.0f, tag.getFloat("MaxResonance"));
        if (tag.contains("Resonance")) resonance = Mth.clamp(tag.getFloat("Resonance"), 0.0f, maxResonance);
        if (tag.contains("RegenPerTick")) regenPerTick = Math.max(0.0f, tag.getFloat("RegenPerTick"));
        if (tag.contains("LastRegenTime")) lastRegenTime = Math.max(0L, tag.getLong("LastRegenTime"));
        if (tag.contains("Spread")) spread = Mth.clamp(tag.getFloat("Spread"), -15.0f, 45.0f);

        alwaysCast.clear();
        if (tag.contains("AlwaysCast", Tag.TAG_LIST)) {
            ListTag alwaysTag = tag.getList("AlwaysCast", Tag.TAG_STRING);
            for (int i = 0; i < alwaysTag.size(); i++) {
                String id = alwaysTag.getString(i);
                if (!id.isEmpty()) alwaysCast.add(id);
            }
        }

        if (tag.contains("Elasticity")) elasticity = Mth.clamp(tag.getFloat("Elasticity"), 0.70f, 1.05f);
        if (tag.contains("MaxBounces")) maxBounces = Math.max(1, tag.getInt("MaxBounces"));
        if (tag.contains("Gravity")) gravity = Mth.clamp(tag.getFloat("Gravity"), -0.08f, 0.12f);
        if (tag.contains("LaunchSpeed")) launchSpeed = Mth.clamp(tag.getFloat("LaunchSpeed"), 0.4f, 2.4f);
        if (tag.contains("HitboxSize")) hitboxSize = Mth.clamp(tag.getFloat("HitboxSize"), 0.25f, 1.0f);
        if (tag.contains("FluidMode")) fluidMode = FluidMode.fromName(tag.getString("FluidMode"));
        if (tag.contains("PierceEntities")) pierceEntities = tag.getBoolean("PierceEntities");
        if (tag.contains("RecoveryMode")) recoveryMode = RecoveryMode.fromName(tag.getString("RecoveryMode"));

        runes.clear();
        int cap = getCapacity();
        if (tag.contains("Runes", Tag.TAG_LIST)) {
            ListTag runesTag = tag.getList("Runes", Tag.TAG_STRING);
            for (int i = 0; i < runesTag.size() && i < cap; i++) {
                runes.add(runesTag.getString(i));
            }
        }
        ensureCapacitySize();
    }

    public void ensureCapacitySize() {
        gridSize = Mth.clamp(gridSize, MIN_GRID_SIZE, MAX_GRID_SIZE);
        int cap = getCapacity();
        while (runes.size() < cap) {
            runes.add("");
        }
        while (runes.size() > cap) {
            runes.remove(runes.size() - 1);
        }
    }

    public float getCurrentResonance(long currentGameTime) {
        if (lastRegenTime <= 0L) {
            return Mth.clamp(resonance, 0.0f, maxResonance);
        }
        long elapsed = Math.max(0L, currentGameTime - lastRegenTime);
        return Mth.clamp(resonance + elapsed * regenPerTick, 0.0f, maxResonance);
    }

    public void syncResonance(long currentGameTime) {
        this.resonance = getCurrentResonance(currentGameTime);
        this.lastRegenTime = currentGameTime;
    }

    public boolean consumeResonance(float cost, long currentGameTime) {
        float current = getCurrentResonance(currentGameTime);
        if (current < cost) {
            this.resonance = current;
            this.lastRegenTime = currentGameTime;
            return false;
        }
        this.resonance = Mth.clamp(current - cost, 0.0f, maxResonance);
        this.lastRegenTime = currentGameTime;
        return true;
    }

    public static OrbStats createConsumable() {
        OrbStats stats = new OrbStats();
        stats.setGridSize(2); // 2x2
        stats.setMaxResonance(80.0f);
        stats.setResonance(80.0f);
        stats.setRegenPerTick(0.45f);
        stats.setSpread(3.0f);
        stats.setElasticity(0.82f);
        stats.setMaxBounces(1);
        stats.setGravity(0.045f);
        stats.setLaunchSpeed(1.25f);
        stats.setHitboxSize(0.32f);
        stats.setFluidMode(FluidMode.NORMAL);
        stats.setRecoveryMode(RecoveryMode.NONE);
        return stats;
    }

    public static OrbStats createApprentice() {
        OrbStats stats = new OrbStats();
        stats.setGridSize(3); // 3x3
        stats.setMaxResonance(120.0f);
        stats.setResonance(120.0f);
        stats.setRegenPerTick(0.65f);
        stats.setSpread(2.0f);
        stats.setElasticity(0.86f);
        stats.setMaxBounces(2);
        stats.setGravity(0.04f);
        stats.setLaunchSpeed(1.35f);
        stats.setHitboxSize(0.35f);
        stats.setFluidMode(FluidMode.NORMAL);
        stats.setRecoveryMode(RecoveryMode.DROP);
        return stats;
    }

    public static OrbStats createRandomTiered(RandomSource random, int tier, RecoveryMode recoveryMode) {
        int t = Mth.clamp(tier, 1, 4);
        OrbStats stats = new OrbStats();
        int gSize = Mth.clamp(2 + (t + 1) / 2, MIN_GRID_SIZE, 5);
        float baseMaxRes = 100.0f + t * 55.0f + random.nextFloat() * 40.0f;
        float baseRegen = 0.55f + t * 0.45f + random.nextFloat() * 0.35f;

        stats.setGridSize(gSize);
        stats.setMaxResonance(Math.round(baseMaxRes));
        stats.setResonance(stats.getMaxResonance());
        stats.setRegenPerTick(Math.round(baseRegen * 100.0f) / 100.0f);
        stats.setSpread(Math.round((random.nextFloat() * 8.0f - 2.0f) * 10.0f) / 10.0f);
        stats.setElasticity(0.78f + random.nextFloat() * 0.25f);
        stats.setMaxBounces(t);
        stats.setGravity(random.nextFloat() < 0.15f ? 0.0f : 0.025f + random.nextFloat() * 0.035f);
        stats.setLaunchSpeed(1.2f + random.nextFloat() * 0.6f);
        stats.setHitboxSize(0.30f + random.nextFloat() * 0.30f);
        stats.setFluidMode(FluidMode.values()[random.nextInt(FluidMode.values().length)]);
        stats.setPierceEntities(random.nextFloat() < (0.1f * t));
        stats.setRecoveryMode(recoveryMode);

        if (t >= 2 && random.nextFloat() < (0.20f * t)) {
            List<String> pool = RuneRegistry.getRuneIdsByMaxTier(t);
            if (!pool.isEmpty()) {
                stats.getAlwaysCast().add(pool.get(random.nextInt(pool.size())));
            }
        }
        return stats;
    }

    public int getGridSize() { return gridSize; }
    public void setGridSize(int gridSize) {
        this.gridSize = Mth.clamp(gridSize, MIN_GRID_SIZE, MAX_GRID_SIZE);
        ensureCapacitySize();
    }

    public int getCapacity() { return gridSize * gridSize; }

    public float getMaxResonance() { return maxResonance; }
    public void setMaxResonance(float maxResonance) {
        this.maxResonance = Math.max(0.0f, maxResonance);
        this.resonance = Math.min(this.resonance, this.maxResonance);
    }

    public float getResonance() { return resonance; }
    public void setResonance(float resonance) { this.resonance = Mth.clamp(resonance, 0.0f, maxResonance); }

    public float getRegenPerTick() { return regenPerTick; }
    public void setRegenPerTick(float regenPerTick) { this.regenPerTick = Math.max(0.0f, regenPerTick); }

    public long getLastRegenTime() { return lastRegenTime; }
    public void setLastRegenTime(long lastRegenTime) { this.lastRegenTime = Math.max(0L, lastRegenTime); }

    public List<String> getAlwaysCast() { return alwaysCast; }

    public float getSpread() { return spread; }
    public void setSpread(float spread) { this.spread = Mth.clamp(spread, -15.0f, 45.0f); }

    public float getElasticity() { return elasticity; }
    public void setElasticity(float elasticity) { this.elasticity = Mth.clamp(elasticity, 0.70f, 1.05f); }

    public int getMaxBounces() { return maxBounces; }
    public void setMaxBounces(int maxBounces) { this.maxBounces = Math.max(1, maxBounces); }

    public float getGravity() { return gravity; }
    public void setGravity(float gravity) { this.gravity = Mth.clamp(gravity, -0.08f, 0.12f); }

    public float getLaunchSpeed() { return launchSpeed; }
    public void setLaunchSpeed(float launchSpeed) { this.launchSpeed = Mth.clamp(launchSpeed, 0.4f, 2.4f); }

    public float getHitboxSize() { return hitboxSize; }
    public void setHitboxSize(float hitboxSize) { this.hitboxSize = Mth.clamp(hitboxSize, 0.25f, 1.0f); }

    public FluidMode getFluidMode() { return fluidMode; }
    public void setFluidMode(FluidMode fluidMode) { this.fluidMode = fluidMode; }

    public boolean isPierceEntities() { return pierceEntities; }
    public void setPierceEntities(boolean pierceEntities) { this.pierceEntities = pierceEntities; }

    public RecoveryMode getRecoveryMode() { return recoveryMode; }
    public void setRecoveryMode(RecoveryMode recoveryMode) { this.recoveryMode = recoveryMode; }

    public List<String> getRunes() { return runes; }

    public List<String> getNonEmptyRunes() {
        List<String> list = new ArrayList<>();
        for (String r : runes) {
            if (r != null && !r.isEmpty()) {
                list.add(r);
            }
        }
        return Collections.unmodifiableList(list);
    }

    public String getRuneAt(int index) {
        if (index < 0 || index >= runes.size()) return "";
        return runes.get(index);
    }

    public void setRuneAt(int index, String runeId) {
        ensureCapacitySize();
        if (index >= 0 && index < runes.size()) {
            runes.set(index, runeId == null ? "" : runeId);
        }
    }
}
