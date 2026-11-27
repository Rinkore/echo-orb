package com.echobounce.engine;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * Aggregated state for a single cast block (active runes + stacked modifiers).
 */
public class CastState {

    public float powerMultiplier = 1.0f;
    public float radiusMultiplier = 1.0f;
    public float durationMultiplier = 1.0f;
    public float costMultiplier = 1.0f;

    public float spreadOffset = 0.0f;
    public float speedMultiplier = 1.0f;
    public boolean airBrake = false;
    public int hoverTicks = 0;
    public boolean homing = false;
    public boolean groundHug = false;
    public boolean phaseThrough = false;

    public boolean terrainProtect = false;
    public boolean silkTouch = false;
    public int fortuneLevel = 0;
    public boolean allyExempt = false;

    public boolean bloodPact = false;
    public String splitPattern = "NONE"; // NONE, TWO, THREE, STAR, CLUSTER

    public float rawResonanceCost = 0.0f;
    public final List<String> activeRunes = new ArrayList<>();
    public final List<String> drawnRunes = new ArrayList<>();

    public float getEffectiveResonanceCost() {
        return Math.max(0.0f, rawResonanceCost * costMultiplier);
    }

    public boolean isEmpty() {
        return activeRunes.isEmpty() && "NONE".equals(splitPattern) && !airBrake && hoverTicks <= 0
                && !homing && !groundHug && !phaseThrough && speedMultiplier == 1.0f;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("Power", powerMultiplier);
        tag.putFloat("Radius", radiusMultiplier);
        tag.putFloat("Duration", durationMultiplier);
        tag.putFloat("CostMult", costMultiplier);
        tag.putFloat("Spread", spreadOffset);
        tag.putFloat("Speed", speedMultiplier);
        tag.putBoolean("AirBrake", airBrake);
        tag.putInt("HoverTicks", hoverTicks);
        tag.putBoolean("Homing", homing);
        tag.putBoolean("GroundHug", groundHug);
        tag.putBoolean("PhaseThrough", phaseThrough);
        tag.putBoolean("TerrainProtect", terrainProtect);
        tag.putBoolean("SilkTouch", silkTouch);
        tag.putInt("Fortune", fortuneLevel);
        tag.putBoolean("AllyExempt", allyExempt);
        tag.putBoolean("BloodPact", bloodPact);
        tag.putString("SplitPattern", splitPattern);
        tag.putFloat("RawCost", rawResonanceCost);

        ListTag actives = new ListTag();
        for (String r : activeRunes) actives.add(StringTag.valueOf(r));
        tag.put("ActiveRunes", actives);

        ListTag drawn = new ListTag();
        for (String r : drawnRunes) drawn.add(StringTag.valueOf(r));
        tag.put("DrawnRunes", drawn);
        return tag;
    }

    public static CastState load(CompoundTag tag) {
        CastState s = new CastState();
        s.powerMultiplier = tag.getFloat("Power");
        s.radiusMultiplier = tag.getFloat("Radius");
        s.durationMultiplier = tag.getFloat("Duration");
        s.costMultiplier = tag.getFloat("CostMult");
        s.spreadOffset = tag.getFloat("Spread");
        s.speedMultiplier = tag.getFloat("Speed");
        s.airBrake = tag.getBoolean("AirBrake");
        s.hoverTicks = tag.getInt("HoverTicks");
        s.homing = tag.getBoolean("Homing");
        s.groundHug = tag.getBoolean("GroundHug");
        s.phaseThrough = tag.getBoolean("PhaseThrough");
        s.terrainProtect = tag.getBoolean("TerrainProtect");
        s.silkTouch = tag.getBoolean("SilkTouch");
        s.fortuneLevel = tag.getInt("Fortune");
        s.allyExempt = tag.getBoolean("AllyExempt");
        s.bloodPact = tag.getBoolean("BloodPact");
        if (tag.contains("SplitPattern")) s.splitPattern = tag.getString("SplitPattern");
        s.rawResonanceCost = tag.getFloat("RawCost");

        ListTag actives = tag.getList("ActiveRunes", Tag.TAG_STRING);
        for (int i = 0; i < actives.size(); i++) s.activeRunes.add(actives.getString(i));

        ListTag drawn = tag.getList("DrawnRunes", Tag.TAG_STRING);
        for (int i = 0; i < drawn.size(); i++) s.drawnRunes.add(drawn.getString(i));
        return s;
    }
}
