package com.echobounce.engine;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * State for one drawn MAIN (plus its linked runes), or a standalone ballistic bounce.
 */
public class CastState {

    public float powerMultiplier = 1.0f;
    public float radiusMultiplier = 1.0f;
    public float durationMultiplier = 1.0f;

    public float spreadOffset = 0.0f;
    public float speedMultiplier = 1.0f;
    public boolean airBrake = false;
    public int hoverTicks = 0;
    public boolean homing = false;
    public boolean groundHug = false;
    public boolean phaseThrough = false;

    public boolean terrainProtect = false;
    public boolean oreOnly = false;
    public boolean silkTouch = false;
    public int fortuneLevel = 0;
    public boolean magnetPickup = false;
    public boolean allyExempt = false;
    public boolean childTrackMother = false;

    public String splitPattern = "NONE"; // NONE, TWO, THREE, STAR, CLUSTER

    public record NestedOrbEntry(int slotIndex, ItemStack stack) {}

    record DelayedTrigger(String id, CastState payload) {}
    // Unpaid draw-time triggers are transient. Once paid, the engine persists their payloads.
    final List<DelayedTrigger> delayedTriggers = new ArrayList<>();

    public int rawDurabilityCost = 0;
    public int participatingRunes = 0;
    public float durabilityMultiplier = 1.0f;
    public final List<String> activeRunes = new ArrayList<>();
    public final List<String> drawnRunes = new ArrayList<>();
    public final List<NestedOrbEntry> nestedOrbs = new ArrayList<>();

    public int getEffectiveDurabilityCost() {
        double overload = participatingRunes <= 3 ? 1.0
                : 1.0 + 0.15 * Math.pow(participatingRunes - 3, 1.5);
        long base = rawDurabilityCost <= 0 ? 0
                : Math.max(1, Math.round(rawDurabilityCost * (double) durabilityMultiplier * overload));
        return (int) Math.min(Integer.MAX_VALUE, base);
    }

    public boolean isEmpty() {
        return activeRunes.isEmpty() && nestedOrbs.isEmpty() && "NONE".equals(splitPattern)
                && !airBrake && hoverTicks <= 0
                && !homing && !groundHug && !phaseThrough && speedMultiplier == 1.0f;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("Power", powerMultiplier);
        tag.putFloat("Radius", radiusMultiplier);
        tag.putFloat("Duration", durationMultiplier);
        tag.putFloat("Spread", spreadOffset);
        tag.putFloat("Speed", speedMultiplier);
        tag.putBoolean("AirBrake", airBrake);
        tag.putInt("HoverTicks", hoverTicks);
        tag.putBoolean("Homing", homing);
        tag.putBoolean("GroundHug", groundHug);
        tag.putBoolean("PhaseThrough", phaseThrough);
        tag.putBoolean("TerrainProtect", terrainProtect);
        tag.putBoolean("OreOnly", oreOnly);
        tag.putBoolean("SilkTouch", silkTouch);
        tag.putInt("Fortune", fortuneLevel);
        tag.putBoolean("MagnetPickup", magnetPickup);
        tag.putBoolean("AllyExempt", allyExempt);
        tag.putBoolean("ChildTrackMother", childTrackMother);
        tag.putString("SplitPattern", splitPattern);
        tag.putInt("RawCost", rawDurabilityCost);
        tag.putInt("ParticipatingRunes", participatingRunes);
        tag.putFloat("DurabilityMult", durabilityMultiplier);

        ListTag actives = new ListTag();
        for (String r : activeRunes) actives.add(StringTag.valueOf(r));
        tag.put("ActiveRunes", actives);

        ListTag drawn = new ListTag();
        for (String r : drawnRunes) drawn.add(StringTag.valueOf(r));
        tag.put("DrawnRunes", drawn);

        ListTag nestedTag = new ListTag();
        for (NestedOrbEntry entry : nestedOrbs) {
            if (!entry.stack().isEmpty()) {
                CompoundTag nt = new CompoundTag();
                nt.putInt("Slot", entry.slotIndex());
                nt.put("Stack", entry.stack().save(new CompoundTag()));
                nestedTag.add(nt);
            }
        }
        tag.put("NestedOrbs", nestedTag);
        return tag;
    }

    public static CastState load(CompoundTag tag) {
        CastState s = new CastState();
        s.powerMultiplier = tag.getFloat("Power");
        s.radiusMultiplier = tag.getFloat("Radius");
        s.durationMultiplier = tag.getFloat("Duration");
        s.spreadOffset = tag.getFloat("Spread");
        s.speedMultiplier = tag.getFloat("Speed");
        s.airBrake = tag.getBoolean("AirBrake");
        s.hoverTicks = tag.getInt("HoverTicks");
        s.homing = tag.getBoolean("Homing");
        s.groundHug = tag.getBoolean("GroundHug");
        s.phaseThrough = tag.getBoolean("PhaseThrough");
        s.terrainProtect = tag.getBoolean("TerrainProtect");
        s.oreOnly = tag.getBoolean("OreOnly");
        s.silkTouch = tag.getBoolean("SilkTouch");
        s.fortuneLevel = tag.getInt("Fortune");
        s.magnetPickup = tag.getBoolean("MagnetPickup");
        s.allyExempt = tag.getBoolean("AllyExempt");
        s.childTrackMother = tag.getBoolean("ChildTrackMother");
        if (tag.contains("SplitPattern")) s.splitPattern = tag.getString("SplitPattern");
        s.rawDurabilityCost = tag.getInt("RawCost");
        s.participatingRunes = tag.getInt("ParticipatingRunes");
        s.durabilityMultiplier = tag.contains("DurabilityMult") ? tag.getFloat("DurabilityMult") : 1.0f;

        ListTag actives = tag.getList("ActiveRunes", Tag.TAG_STRING);
        for (int i = 0; i < actives.size(); i++) s.activeRunes.add(actives.getString(i));

        ListTag drawn = tag.getList("DrawnRunes", Tag.TAG_STRING);
        for (int i = 0; i < drawn.size(); i++) s.drawnRunes.add(drawn.getString(i));

        if (tag.contains("NestedOrbs", Tag.TAG_LIST)) {
            ListTag nestedTag = tag.getList("NestedOrbs", Tag.TAG_COMPOUND);
            for (int i = 0; i < nestedTag.size(); i++) {
                CompoundTag nt = nestedTag.getCompound(i);
                ItemStack stack = ItemStack.of(nt.getCompound("Stack"));
                if (!stack.isEmpty()) {
                    s.nestedOrbs.add(new NestedOrbEntry(nt.getInt("Slot"), stack));
                }
            }
        }
        return s;
    }
}
