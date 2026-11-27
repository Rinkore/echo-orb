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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stores and manages all programmable orb attributes in ItemStack NBT.
 * Uses an N x N backpack grid (2x2 up to 6x6) and durability-based casting.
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
        TELEPORT,
        DESTROY;

        public static RecoveryMode fromName(String name) {
            for (RecoveryMode mode : values()) {
                if (mode.name().equalsIgnoreCase(name)) {
                    return mode;
                }
            }
            return NONE;
        }

        /**
         * Whether a chunk-unload/logout should preserve the orb for later recovery.
         * DESTROY and NONE intentionally do not create an insurance copy.
         */
        public boolean preservesOrbOnUnload() {
            return this == DROP || this == RETURN || this == TELEPORT;
        }
    }

    // Backpack grid & durability attributes
    private int gridSize = 3; // 3x3 = 9 slots
    private int maxDurability = 1000;
    private int durability = 1000;
    private final List<String> alwaysCast = new ArrayList<>();
    private float spread = 3.0f;

    // Physics & ballistics attributes (normalized baseline across all tiers)
    private float elasticity = 0.65f;
    private int maxBounces = 1;
    private float gravity = 0.045f;
    private float launchSpeed = 1.25f;
    private float hitboxSize = 0.32f;
    private FluidMode fluidMode = FluidMode.NORMAL;
    private boolean pierceEntities = false;

    // Recovery mode (all orbs default to consumable NONE unless modified by a recovery rune)
    private RecoveryMode recoveryMode = RecoveryMode.NONE;

    // Socketed runes (fixed size == gridSize * gridSize, "" for empty)
    private final List<String> runes = new ArrayList<>();
    // Nested lower-tier Echo Orbs stored in backpack slots (slotIndex -> ItemStack)
    private final Map<Integer, ItemStack> nestedOrbs = new LinkedHashMap<>();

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
        tag.putInt("MaxDurability", maxDurability);
        tag.putInt("Durability", durability);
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

        ListTag nestedList = new ListTag();
        for (Map.Entry<Integer, ItemStack> entry : nestedOrbs.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                CompoundTag nt = new CompoundTag();
                nt.putInt("Slot", entry.getKey());
                nt.put("Stack", entry.getValue().save(new CompoundTag()));
                nestedList.add(nt);
            }
        }
        tag.put("NestedOrbs", nestedList);
        return tag;
    }

    public void load(CompoundTag tag) {
        if (tag.contains("GridSize")) {
            gridSize = Mth.clamp(tag.getInt("GridSize"), MIN_GRID_SIZE, MAX_GRID_SIZE);
        } else if (tag.contains("Capacity")) {
            int cap = tag.getInt("Capacity");
            gridSize = Mth.clamp((int) Math.ceil(Math.sqrt(cap)), MIN_GRID_SIZE, MAX_GRID_SIZE);
        }
        if (tag.contains("MaxDurability")) maxDurability = Math.max(0, tag.getInt("MaxDurability"));
        if (tag.contains("Durability")) durability = Mth.clamp(tag.getInt("Durability"), 0, maxDurability);
        if (tag.contains("Spread")) spread = Mth.clamp(tag.getFloat("Spread"), -15.0f, 45.0f);

        alwaysCast.clear();
        if (tag.contains("AlwaysCast", Tag.TAG_LIST)) {
            ListTag alwaysTag = tag.getList("AlwaysCast", Tag.TAG_STRING);
            for (int i = 0; i < alwaysTag.size(); i++) {
                String id = alwaysTag.getString(i);
                if (!id.isEmpty()) alwaysCast.add(id);
            }
        }

        if (tag.contains("Elasticity")) elasticity = Mth.clamp(tag.getFloat("Elasticity"), 0.30f, 0.88f);
        if (tag.contains("MaxBounces")) maxBounces = Math.max(1, tag.getInt("MaxBounces"));
        if (tag.contains("Gravity")) gravity = Mth.clamp(tag.getFloat("Gravity"), 0.005f, 0.12f);
        if (tag.contains("LaunchSpeed")) launchSpeed = Mth.clamp(tag.getFloat("LaunchSpeed"), 0.4f, 2.0f);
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

        nestedOrbs.clear();
        if (tag.contains("NestedOrbs", Tag.TAG_LIST)) {
            ListTag nestedList = tag.getList("NestedOrbs", Tag.TAG_COMPOUND);
            for (int i = 0; i < nestedList.size(); i++) {
                CompoundTag nt = nestedList.getCompound(i);
                int slot = nt.getInt("Slot");
                ItemStack s = ItemStack.of(nt.getCompound("Stack"));
                if (slot >= 0 && slot < getCapacity() && !s.isEmpty()) {
                    nestedOrbs.put(slot, s);
                }
            }
        }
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

    public boolean consumeDurability(int cost) {
        if (cost <= 0) return true;
        if (durability < cost) return false;
        durability = Mth.clamp(durability - cost, 0, maxDurability);
        return true;
    }

    public void repairDurability(int amount) {
        if (amount <= 0) return;
        durability = Mth.clamp(durability + amount, 0, maxDurability);
    }

    private static void applyNormalizedBaseline(OrbStats stats) {
        stats.setMaxDurability(1000);
        stats.setDurability(1000);
        stats.setSpread(3.0f);
        stats.setElasticity(0.65f);
        stats.setMaxBounces(1);
        stats.setGravity(0.045f);
        stats.setLaunchSpeed(1.25f);
        stats.setHitboxSize(0.32f);
        stats.setFluidMode(FluidMode.NORMAL);
        stats.setPierceEntities(false);
    }

    public static OrbStats createConsumable() {
        OrbStats stats = new OrbStats();
        applyNormalizedBaseline(stats);
        stats.setGridSize(2); // 2x2
        stats.setRecoveryMode(RecoveryMode.NONE);
        return stats;
    }

    public static OrbStats createApprentice() {
        OrbStats stats = new OrbStats();
        applyNormalizedBaseline(stats);
        stats.setGridSize(3); // 3x3
        stats.setRecoveryMode(RecoveryMode.NONE);
        return stats;
    }

    public static OrbStats createRandomTiered(RandomSource random, int tier, RecoveryMode recoveryMode) {
        int t = Mth.clamp(tier, 1, 4);
        OrbStats stats = new OrbStats();
        applyNormalizedBaseline(stats);
        int gSize = Mth.clamp(2 + (t + 1) / 2, MIN_GRID_SIZE, 5);
        stats.setGridSize(gSize);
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

    public int getMaxDurability() { return maxDurability; }
    public void setMaxDurability(int maxDurability) {
        this.maxDurability = Math.max(0, maxDurability);
        this.durability = Mth.clamp(this.durability, 0, this.maxDurability);
    }

    public int getDurability() { return durability; }
    public void setDurability(int durability) {
        this.durability = Mth.clamp(durability, 0, maxDurability);
    }

    public List<String> getAlwaysCast() { return alwaysCast; }

    public float getSpread() { return spread; }
    public void setSpread(float spread) { this.spread = Mth.clamp(spread, -15.0f, 45.0f); }

    public float getElasticity() { return elasticity; }
    public void setElasticity(float elasticity) { this.elasticity = Mth.clamp(elasticity, 0.30f, 0.88f); }

    public int getMaxBounces() { return maxBounces; }
    public void setMaxBounces(int maxBounces) { this.maxBounces = Math.max(1, maxBounces); }

    public float getGravity() { return gravity; }
    public void setGravity(float gravity) { this.gravity = Mth.clamp(gravity, 0.005f, 0.12f); }

    public float getLaunchSpeed() { return launchSpeed; }
    public void setLaunchSpeed(float launchSpeed) { this.launchSpeed = Mth.clamp(launchSpeed, 0.4f, 2.0f); }

    public float getHitboxSize() { return hitboxSize; }
    public void setHitboxSize(float hitboxSize) { this.hitboxSize = Mth.clamp(hitboxSize, 0.08f, 1.5f); }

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

    public ItemStack getNestedOrbAt(int index) {
        ItemStack stack = nestedOrbs.get(index);
        return stack != null ? stack : ItemStack.EMPTY;
    }

    public void setNestedOrbAt(int index, ItemStack stack) {
        ensureCapacitySize();
        if (index < 0 || index >= getCapacity()) return;
        if (stack == null || stack.isEmpty()) {
            nestedOrbs.remove(index);
        } else {
            ItemStack copy = stack.copy();
            copy.setCount(1);
            nestedOrbs.put(index, copy);
        }
    }

    public Map<Integer, ItemStack> getNestedOrbs() {
        return Collections.unmodifiableMap(nestedOrbs);
    }

    public void clearNestedOrbAt(int index) {
        nestedOrbs.remove(index);
    }
}
