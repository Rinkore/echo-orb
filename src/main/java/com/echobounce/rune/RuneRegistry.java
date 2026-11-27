package com.echobounce.rune;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Central registry of all runes across the 4 simplified categories:
 * MAIN (19), SUPPORT (16), MODIFIER (26 with opposite pairs), ECHO (8).
 */
public final class RuneRegistry {

    private static final Map<String, RuneDefinition> RUNES = new LinkedHashMap<>();

    static {
        // 1. MAIN RUNES (19) - Produce actual effects (all stackable in grid)
        register("shockwave", RuneCategory.MAIN, 14.0f, 1, 0, true, true);
        register("singularity_pull", RuneCategory.MAIN, 18.0f, 2, 0, true, true);
        register("excavate_3x3", RuneCategory.MAIN, 24.0f, 3, 0, true, true);
        register("precision_mine", RuneCategory.MAIN, 10.0f, 1, 0, true, true);
        register("blink_teleport", RuneCategory.MAIN, 22.0f, 2, 0, true, true);
        register("swap_position", RuneCategory.MAIN, 26.0f, 3, 0, true, true);
        register("grapple_pull", RuneCategory.MAIN, 16.0f, 2, 0, true, true);
        register("void_platform", RuneCategory.MAIN, 14.0f, 2, 0, true, true);
        register("time_slow", RuneCategory.MAIN, 20.0f, 3, 0, true, true);
        register("glimmer_beacon", RuneCategory.MAIN, 8.0f, 1, 0, true, true);
        register("echo_radar", RuneCategory.MAIN, 18.0f, 2, 0, true, true);
        register("redstone_pulse", RuneCategory.MAIN, 10.0f, 1, 0, true, true);
        register("mechanical_toggle", RuneCategory.MAIN, 8.0f, 1, 0, true, true);
        register("vitality_pulse", RuneCategory.MAIN, 14.0f, 1, 0, true, true);
        register("area_harvest", RuneCategory.MAIN, 16.0f, 2, 0, true, true);
        register("magnet_pickup", RuneCategory.MAIN, 10.0f, 1, 0, true, true);
        register("sponge_absorb", RuneCategory.MAIN, 15.0f, 2, 0, true, true);
        register("obsidian_condense", RuneCategory.MAIN, 18.0f, 2, 0, true, true);
        register("healing_wave", RuneCategory.MAIN, 22.0f, 2, 0, true, true);

        // 2. SUPPORT RUNES (16) - Assist MAIN runes
        register("power_amp", RuneCategory.SUPPORT, 10.0f, 2, 0, false, true);
        register("area_expand", RuneCategory.SUPPORT, 8.0f, 2, 0, false, true);
        register("duration_extend", RuneCategory.SUPPORT, 8.0f, 2, 0, false, true);
        register("resonance_throttle", RuneCategory.SUPPORT, 0.0f, 3, 0, false, true);
        register("terrain_protect", RuneCategory.SUPPORT, 3.0f, 1, 0, false, false);
        register("silk_touch", RuneCategory.SUPPORT, 12.0f, 3, 0, false, false);
        register("fortune_amp", RuneCategory.SUPPORT, 14.0f, 3, 0, false, true);
        register("ally_exempt", RuneCategory.SUPPORT, 3.0f, 1, 0, false, false);
        register("double_cast", RuneCategory.SUPPORT, 6.0f, 2, 1, false, true);
        register("triple_cast", RuneCategory.SUPPORT, 12.0f, 3, 2, false, true);
        register("quad_cast", RuneCategory.SUPPORT, 18.0f, 4, 3, false, true);
        register("split_two", RuneCategory.SUPPORT, 12.0f, 2, 0, false, false);
        register("split_three", RuneCategory.SUPPORT, 18.0f, 3, 0, false, false);
        register("star_burst", RuneCategory.SUPPORT, 26.0f, 4, 0, false, false);
        register("cluster_bomb", RuneCategory.SUPPORT, 22.0f, 4, 0, false, false);
        register("meta_blood_pact", RuneCategory.SUPPORT, 0.0f, 3, 0, false, false);

        // 3. MODIFIER RUNES (26) - Modify orb attributes (with opposite pairs)
        register("speed_boost", RuneCategory.MODIFIER, 2.0f, 1, 0, false, true);
        register("air_brake", RuneCategory.MODIFIER, 2.0f, 1, 0, false, true);
        register("mod_elasticity_up", RuneCategory.MODIFIER, 2.0f, 1, 0, false, true);
        register("mod_elasticity_down", RuneCategory.MODIFIER, 0.0f, 1, 0, false, true);
        register("mod_gravity_up", RuneCategory.MODIFIER, 0.0f, 1, 0, false, true);
        register("mod_gravity_down", RuneCategory.MODIFIER, 2.0f, 2, 0, false, true);
        register("mod_bounces_up", RuneCategory.MODIFIER, 2.0f, 2, 0, false, true);
        register("mod_bounces_down", RuneCategory.MODIFIER, 0.0f, 1, 0, false, true);
        register("precision_focus", RuneCategory.MODIFIER, 2.0f, 1, 0, false, true);
        register("mod_scatter", RuneCategory.MODIFIER, 0.0f, 1, 0, false, true);
        register("mod_hitbox_up", RuneCategory.MODIFIER, 2.0f, 2, 0, false, true);
        register("mod_hitbox_down", RuneCategory.MODIFIER, 2.0f, 2, 0, false, true);
        register("mod_resonance_up", RuneCategory.MODIFIER, 0.0f, 2, 0, false, true);
        register("mod_resonance_down", RuneCategory.MODIFIER, 0.0f, 2, 0, false, true);
        register("mod_regen_up", RuneCategory.MODIFIER, 0.0f, 2, 0, false, true);
        register("mod_regen_down", RuneCategory.MODIFIER, 0.0f, 2, 0, false, true);
        register("mod_fluid_bounce", RuneCategory.MODIFIER, 2.0f, 2, 0, false, false);
        register("mod_fluid_pass", RuneCategory.MODIFIER, 2.0f, 2, 0, false, false);
        register("mod_pierce", RuneCategory.MODIFIER, 4.0f, 3, 0, false, false);
        register("homing", RuneCategory.MODIFIER, 6.0f, 3, 0, false, false);
        register("ground_hug", RuneCategory.MODIFIER, 4.0f, 2, 0, false, false);
        register("phase_through", RuneCategory.MODIFIER, 10.0f, 4, 0, false, false);
        register("brief_hover", RuneCategory.MODIFIER, 4.0f, 2, 0, false, true);
        register("mod_recovery_return", RuneCategory.MODIFIER, 0.0f, 3, 0, false, false);
        register("mod_recovery_teleport", RuneCategory.MODIFIER, 0.0f, 4, 0, false, false);
        register("mod_recovery_drop", RuneCategory.MODIFIER, 0.0f, 1, 0, false, false);
        register("mod_orb_immune", RuneCategory.MODIFIER, 2.0f, 2, 0, false, false);

        // 4. ECHO RUNES (8) - Triggered when assisted MAIN runes fire
        register("trigger_on_hit", RuneCategory.ECHO, 4.0f, 2, 0, false, true);
        register("trigger_timer", RuneCategory.ECHO, 4.0f, 2, 0, false, true);
        register("trigger_deathrattle", RuneCategory.ECHO, 5.0f, 3, 0, false, true);
        register("material_sensor", RuneCategory.ECHO, 4.0f, 2, 0, false, true);
        register("meta_alpha", RuneCategory.ECHO, 10.0f, 4, 0, false, true);
        register("meta_omega", RuneCategory.ECHO, 10.0f, 4, 0, false, true);
        register("meta_echo_repeat", RuneCategory.ECHO, 10.0f, 3, 0, false, true);
        register("meta_branch_res", RuneCategory.ECHO, 2.0f, 3, 0, false, false);
    }

    private RuneRegistry() {}

    private static void register(String id, RuneCategory category, float cost, int tier, int extraDraws, boolean consumesSlot, boolean stackable) {
        RUNES.put(id, new RuneDefinition(id, category, cost, tier, extraDraws, consumesSlot, stackable));
    }

    public static RuneDefinition get(String id) {
        return RUNES.get(id);
    }

    public static boolean exists(String id) {
        return id != null && RUNES.containsKey(id);
    }

    public static Collection<RuneDefinition> getAll() {
        return Collections.unmodifiableCollection(RUNES.values());
    }

    public static List<String> getAllIds() {
        return new ArrayList<>(RUNES.keySet());
    }

    public static List<String> getRuneIdsByMaxTier(int maxTier) {
        List<String> result = new ArrayList<>();
        for (RuneDefinition def : RUNES.values()) {
            if (def.tier() <= maxTier) {
                result.add(def.id());
            }
        }
        return result;
    }

    public static List<String> getRuneIdsByTierRange(int minTier, int maxTier) {
        List<String> result = new ArrayList<>();
        for (RuneDefinition def : RUNES.values()) {
            if (def.tier() >= minTier && def.tier() <= maxTier) {
                result.add(def.id());
            }
        }
        return result;
    }
}
