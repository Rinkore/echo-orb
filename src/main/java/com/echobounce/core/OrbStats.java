package com.echobounce.core;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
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
    public static final float BASE_HITBOX_SIZE = 0.32f;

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
        DESTROY,
        TETHER;

        public static RecoveryMode fromName(String name) {
            for (RecoveryMode mode : values()) {
                if (mode.name().equalsIgnoreCase(name)) {
                    return mode;
                }
            }
            return NONE;
        }

        /**
         * Whether interrupted flight (dimension transfer, logout or the void) is insured.
         * Ordinary chunk unloads use entity persistence instead of insurance.
         */
        public boolean preservesOrbOnUnload() {
            return this == DROP || this == RETURN || this == TELEPORT;
        }
    }

    // Backpack grid & durability attributes
    private int gridSize = 3; // 3x3 = 9 slots
    private int maxDurability = 1000;
    private int durability = 1000;
    private float spread = 3.0f;

    // Physics & ballistics attributes; item baselines are applied separately from flight snapshots.
    private float elasticity = 0.65f;
    private int maxBounces = 1;
    private float gravity = 0.045f;
    private float launchSpeed = 1.25f;
    // Retained for legacy OrbStats NBT; normal flights use BASE_HITBOX_SIZE.
    private float hitboxSize = BASE_HITBOX_SIZE;
    private FluidMode fluidMode = FluidMode.NORMAL;
    private boolean pierceEntities = false;

    // Recovery mode (all orbs default to consumable NONE unless modified by a recovery rune)
    private RecoveryMode recoveryMode = RecoveryMode.NONE;

    // Socketed runes (fixed size == gridSize * gridSize, "" for empty)
    private final List<String> runes = new ArrayList<>();
    // Nested lower-tier Echo Orbs stored in backpack slots (slotIndex -> ItemStack)
    private final Map<Integer, ItemStack> nestedOrbs = new LinkedHashMap<>();
    // Cargo is stored separately so it never gets interpreted as part of the rune program.
    private final Map<Integer, ItemStack> storedItems = new LinkedHashMap<>();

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
        if (!storedItems.isEmpty()) {
            ListTag items = new ListTag();
            for (Map.Entry<Integer, ItemStack> entry : storedItems.entrySet()) {
                CompoundTag item = new CompoundTag();
                item.putInt("Slot", entry.getKey());
                item.put("Stack", entry.getValue().save(new CompoundTag()));
                items.add(item);
            }
            tag.put("StoredItems", items);
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        // The deprecated AlwaysCast NBT key is ignored and never written again;
        // remove this legacy key from the save format in the next major release.
        if (tag.contains("GridSize")) {
            setGridSize(tag.getInt("GridSize"));
        } else if (tag.contains("Capacity")) {
            setGridSize((int) Math.ceil(Math.sqrt(tag.getInt("Capacity"))));
        }
        if (tag.contains("MaxDurability")) setMaxDurability(tag.getInt("MaxDurability"));
        if (tag.contains("Durability")) setDurability(tag.getInt("Durability"));
        if (tag.contains("Spread")) setSpread(tag.getFloat("Spread"));

        if (tag.contains("Elasticity")) setElasticity(tag.getFloat("Elasticity"));
        if (tag.contains("MaxBounces")) setMaxBounces(tag.getInt("MaxBounces"));
        if (tag.contains("Gravity")) setGravity(tag.getFloat("Gravity"));
        if (tag.contains("LaunchSpeed")) setLaunchSpeed(tag.getFloat("LaunchSpeed"));
        if (tag.contains("HitboxSize")) setHitboxSize(tag.getFloat("HitboxSize"));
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

        storedItems.clear();
        ListTag items = tag.getList("StoredItems", Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            CompoundTag item = items.getCompound(i);
            int slot = item.getInt("Slot");
            if (slot >= 0 && slot < cap && getRuneAt(slot).isEmpty() && getNestedOrbAt(slot).isEmpty()) {
                ItemStack stack = ItemStack.of(item.getCompound("Stack"));
                if (!stack.isEmpty()) storedItems.put(slot, stack);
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

    public static OrbStats createForItem(int defaultGridSize, RecoveryMode defaultRecoveryMode) {
        OrbStats stats = new OrbStats();
        stats.setGridSize(defaultGridSize);
        stats.setRecoveryMode(defaultRecoveryMode);
        stats.applyItemBallisticBaseline(defaultGridSize);
        return stats;
    }

    // Use the item's registered tier, not the grid size stored in NBT.
    public void applyItemBallisticBaseline(int defaultGridSize) {
        setMaxBounces(defaultGridSize >= 4 ? 2 : 1);
        setSpread(defaultGridSize <= 2 ? 15.0f : defaultGridSize == 3 ? 10.0f : 5.0f);
        setLaunchSpeed(switch (defaultGridSize) {
            case 2 -> 0.9f;
            case 3 -> 1.0f;
            case 4 -> 1.1f;
            default -> 1.25f;
        });
    }

    public static OrbStats createConsumable() {
        return createForItem(2, RecoveryMode.NONE);
    }

    public static OrbStats createApprentice() {
        return createForItem(3, RecoveryMode.NONE);
    }

    public int getDestroyShardYield() {
        return Math.min(4, (int) Math.ceil(durability / 250.0));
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
    public void setHitboxSize(float hitboxSize) { this.hitboxSize = clampHitboxSize(hitboxSize); }
    public static float clampHitboxSize(float hitboxSize) {
        return Float.isFinite(hitboxSize) ? Mth.clamp(hitboxSize, 0.08f, 1.5f) : BASE_HITBOX_SIZE;
    }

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

    public ItemStack getStoredItemAt(int index) {
        return storedItems.getOrDefault(index, ItemStack.EMPTY);
    }

    public void setStoredItemAt(int index, ItemStack stack) {
        if (index < 0 || index >= getCapacity()) return;
        if (stack.isEmpty()) {
            storedItems.remove(index);
        } else {
            storedItems.put(index, stack.copy());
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

    /** Returns true if a non-recoverable host discarded its stored orbs. */
    public boolean settleNestedOrbs(RecoveryMode hostMode) {
        if (hostMode == RecoveryMode.TETHER || hostMode.preservesOrbOnUnload() || nestedOrbs.isEmpty()) return false;
        nestedOrbs.clear();
        return true;
    }

    public void clearNestedOrbAt(int index) {
        nestedOrbs.remove(index);
    }
}
