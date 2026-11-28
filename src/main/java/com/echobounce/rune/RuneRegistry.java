package com.echobounce.rune;

import com.echobounce.rune.RuneDefinition.StackRule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Central registry of all runes.
 *
 * <p>Roles (MAIN, SUPPORT, MODIFIER, ECHO) describe where and how a rune
 * acts. Schools are the finer colored taxonomy. Neither roles nor schools restrict
 * stacking; only {@link RuneStackGroup} does.</p>
 */
public final class RuneRegistry {

    public static final String BACKPACK_STORAGE = "mod_backpack_storage";

    private static final Map<String, RuneDefinition> RUNES = new LinkedHashMap<>();
    // Deprecated save compatibility IDs only; remove their registrations in the next major release.
    private static final Set<String> DISABLED = Set.of("material_sensor", "mod_hitbox_up", "mod_hitbox_down",
            "support_dir_up", "support_dir_down", "support_dir_left", "support_dir_right", "support_overload_core",
            "time_slow", "excavate_3x3", "healing_wave", "echo_cond_skip");

    static {
        // 1. MAIN RUNES - Grouped by Subcategory: IMPACT -> MOTION -> TERRAIN -> DEVICE -> LIFE
        // IMPACT (力场)
        stackable("shockwave", RuneCategory.MAIN, RuneSubcategory.IMPACT, 2, 1, 0, true);
        stackable("singularity_pull", RuneCategory.MAIN, RuneSubcategory.IMPACT, 3, 2, 0, true);
        stackable("time_slow", RuneCategory.MAIN, RuneSubcategory.IMPACT, 3, 3, 0, true);

        // MOTION (位移)
        stackable("grapple_pull", RuneCategory.MAIN, RuneSubcategory.MOTION, 2, 2, 0, true);
        stackable("void_platform", RuneCategory.MAIN, RuneSubcategory.MOTION, 2, 2, 0, true);
        stackable("owner_homing", RuneCategory.MAIN, RuneSubcategory.MOTION, 1, 2, 0, true);
        stackable("blink_teleport", RuneCategory.MAIN, RuneSubcategory.MOTION, 4, 2, 0, true);
        stackable("swap_position", RuneCategory.MAIN, RuneSubcategory.MOTION, 4, 3, 0, true);
        stackable("speed_surge", RuneCategory.MAIN, RuneSubcategory.MOTION, 8, 2, 0, true);

        // TERRAIN (地形)
        stackable("precision_mine", RuneCategory.MAIN, RuneSubcategory.TERRAIN, 1, 1, 0, true);
        stackable("sponge_absorb", RuneCategory.MAIN, RuneSubcategory.TERRAIN, 2, 2, 0, true);
        stackable("obsidian_condense", RuneCategory.MAIN, RuneSubcategory.TERRAIN, 3, 2, 0, true);
        stackable("excavate_3x3", RuneCategory.MAIN, RuneSubcategory.TERRAIN, 5, 3, 0, true);

        // DEVICE (机关)
        stackable("glimmer_beacon", RuneCategory.MAIN, RuneSubcategory.DEVICE, 1, 1, 0, true);
        stackable("redstone_pulse", RuneCategory.MAIN, RuneSubcategory.DEVICE, 1, 1, 0, true);
        stackable("redstone_entity_counter", RuneCategory.MAIN, RuneSubcategory.DEVICE, 2, 2, 0, true);
        stackable("redstone_signal_sampler", RuneCategory.MAIN, RuneSubcategory.DEVICE, 1, 1, 0, true);
        stackable("mechanical_toggle", RuneCategory.MAIN, RuneSubcategory.DEVICE, 1, 1, 0, true);
        stackable("echo_radar", RuneCategory.MAIN, RuneSubcategory.DEVICE, 3, 2, 0, true);

        // LIFE (生命)
        stackable("vitality_pulse", RuneCategory.MAIN, RuneSubcategory.LIFE, 2, 1, 0, true);
        stackable("area_harvest", RuneCategory.MAIN, RuneSubcategory.LIFE, 2, 2, 0, true);
        stackable("healing_wave", RuneCategory.MAIN, RuneSubcategory.LIFE, 4, 2, 0, true);

        // 2. SUPPORT RUNES - Grouped by Subcategory: AMPLIFY -> MULTICAST -> SPLIT -> HARVEST -> WARD
        // AMPLIFY (增幅)
        stackable("power_amp", RuneCategory.SUPPORT, RuneSubcategory.AMPLIFY, 1, 2, 0, false);
        stackable("area_expand", RuneCategory.SUPPORT, RuneSubcategory.AMPLIFY, 1, 2, 0, false);
        stackable("duration_extend", RuneCategory.SUPPORT, RuneSubcategory.AMPLIFY, 1, 2, 0, false);
        stackable("support_relay", RuneCategory.SUPPORT, RuneSubcategory.AMPLIFY, 0, 2, 0, false);
        stackable("support_use_limit", RuneCategory.SUPPORT, RuneSubcategory.AMPLIFY, 0, 2, 0, false);
        stackable("support_insulator", RuneCategory.SUPPORT, RuneSubcategory.WARD, 0, 1, 0, false);
        for (String direction : List.of("up", "down", "left", "right")) {
            stackable("support_dir_" + direction, RuneCategory.SUPPORT, RuneSubcategory.AMPLIFY, 1, 2, 0, false);
        }
        unique("support_overload_core", RuneCategory.SUPPORT, RuneSubcategory.AMPLIFY, 0, 4, 0, false);

        // MULTICAST (连发)
        stackable("double_cast", RuneCategory.SUPPORT, RuneSubcategory.MULTICAST, 0, 2, 1, false);
        stackable("triple_cast", RuneCategory.SUPPORT, RuneSubcategory.MULTICAST, 0, 3, 2, false);
        stackable("quad_cast", RuneCategory.SUPPORT, RuneSubcategory.MULTICAST, 0, 4, 3, false);

        // SPLIT (分裂)
        exclusive("split_two", RuneCategory.SUPPORT, RuneSubcategory.SPLIT, 2, 2, 0, false, RuneStackGroup.SPLIT);
        exclusive("split_three", RuneCategory.SUPPORT, RuneSubcategory.SPLIT, 3, 3, 0, false, RuneStackGroup.SPLIT);
        exclusive("star_burst", RuneCategory.SUPPORT, RuneSubcategory.SPLIT, 3, 4, 0, false, RuneStackGroup.SPLIT);
        exclusive("cluster_bomb", RuneCategory.SUPPORT, RuneSubcategory.SPLIT, 3, 4, 0, false, RuneStackGroup.SPLIT);
        unique("child_track_mother", RuneCategory.SUPPORT, RuneSubcategory.SPLIT, 1, 2, 0, false);

        // HARVEST (采掘)
        unique("magnet_pickup", RuneCategory.SUPPORT, RuneSubcategory.HARVEST, 1, 1, 0, false);
        unique("silk_touch", RuneCategory.SUPPORT, RuneSubcategory.HARVEST, 2, 3, 0, false);
        unique("fortune_amp", RuneCategory.SUPPORT, RuneSubcategory.HARVEST, 2, 3, 0, false);

        // WARD (守护)
        unique("terrain_protect", RuneCategory.SUPPORT, RuneSubcategory.WARD, 0, 1, 0, false);
        unique("ally_exempt", RuneCategory.SUPPORT, RuneSubcategory.WARD, 0, 1, 0, false);

        // 3. MODIFIER RUNES - Grouped by Subcategory: KINETIC -> PHASE -> RECOVERY -> WARD
        // KINETIC (物理)
        stackable("speed_boost", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 1, 0, false);
        stackable("air_brake", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 1, 0, false);
        stackable("mod_elasticity_up", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 1, 0, false);
        stackable("mod_elasticity_down", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 1, 0, false);
        stackable("mod_gravity_up", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 1, 0, false);
        stackable("mod_gravity_down", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 2, 0, false);
        stackable("mod_bounces_up", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 1, 0, false);
        stackable("mod_bounces_down", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 1, 0, false);
        stackable("precision_focus", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 1, 0, false);
        stackable("mod_scatter", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 1, 0, false);
        stackable("mod_hitbox_up", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 2, 0, false);
        stackable("mod_hitbox_down", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 2, 0, false);
        unique("ground_hug", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 2, 0, false);
        stackable("brief_hover", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 2, 0, false);
        exclusive("homing", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 3, 0, false, RuneStackGroup.TRACKING);
        exclusive("mod_impact_lock", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 3, 0, false, RuneStackGroup.TRACKING);
        unique("mod_child_split", RuneCategory.MODIFIER, RuneSubcategory.KINETIC, 0, 3, 0, false);

        // PHASE (相位)
        exclusive("mod_fluid_bounce", RuneCategory.MODIFIER, RuneSubcategory.PHASE, 0, 2, 0, false, RuneStackGroup.FLUID);
        exclusive("mod_fluid_pass", RuneCategory.MODIFIER, RuneSubcategory.PHASE, 0, 2, 0, false, RuneStackGroup.FLUID);
        unique("mod_pierce", RuneCategory.MODIFIER, RuneSubcategory.PHASE, 0, 3, 0, false);
        unique("phase_through", RuneCategory.MODIFIER, RuneSubcategory.PHASE, 0, 4, 0, false);

        // RECOVERY (回收)
        exclusive("mod_recovery_drop", RuneCategory.MODIFIER, RuneSubcategory.RECOVERY, 0, 1, 0, false, RuneStackGroup.RECOVERY);
        exclusive("mod_recovery_destroy", RuneCategory.MODIFIER, RuneSubcategory.RECOVERY, 0, 2, 0, false, RuneStackGroup.RECOVERY);
        exclusive("mod_recovery_return", RuneCategory.MODIFIER, RuneSubcategory.RECOVERY, 0, 3, 0, false, RuneStackGroup.RECOVERY);
        exclusive("mod_recovery_teleport", RuneCategory.MODIFIER, RuneSubcategory.RECOVERY, 0, 4, 0, false, RuneStackGroup.RECOVERY);

        exclusive("mod_recovery_tether", RuneCategory.MODIFIER, RuneSubcategory.RECOVERY, 0, 3, 0, false, RuneStackGroup.RECOVERY);

        // WARD (守护)
        unique("mod_ore_filter", RuneCategory.MODIFIER, RuneSubcategory.WARD, 0, 2, 0, false);
        unique("mod_orb_immune", RuneCategory.MODIFIER, RuneSubcategory.WARD, 0, 2, 0, false);
        unique("mod_backpack_storage", RuneCategory.MODIFIER, RuneSubcategory.WARD, 0, 1, 0, false);

        // 4. ECHO RUNES - Grouped by Subcategory: TRIGGER -> META
        // TRIGGER (触发)
        stackable("trigger_on_hit", RuneCategory.ECHO, RuneSubcategory.TRIGGER, 1, 2, 0, false);
        stackable("trigger_timer", RuneCategory.ECHO, RuneSubcategory.TRIGGER, 1, 2, 0, false);
        stackable("material_sensor", RuneCategory.ECHO, RuneSubcategory.TRIGGER, 1, 2, 0, false);
        stackable("trigger_deathrattle", RuneCategory.ECHO, RuneSubcategory.TRIGGER, 2, 3, 0, false);

        stackable("echo_counter", RuneCategory.ECHO, RuneSubcategory.META, 0, 2, 0, false);
        unique("echo_threshold", RuneCategory.ECHO, RuneSubcategory.META, 0, 2, 0, false);
        unique("echo_low_speed", RuneCategory.ECHO, RuneSubcategory.META, 0, 2, 0, false);
        unique("echo_cond_skip", RuneCategory.ECHO, RuneSubcategory.META, 1, 3, 0, false);

        // META (元编程)
        stackable("meta_echo_repeat", RuneCategory.ECHO, RuneSubcategory.META, 2, 3, 0, false);
        stackable("meta_alpha", RuneCategory.ECHO, RuneSubcategory.META, 3, 4, 0, false);
        stackable("meta_omega", RuneCategory.ECHO, RuneSubcategory.META, 3, 4, 0, false);
    }

    private RuneRegistry() {}

    private static void stackable(String id, RuneCategory category, RuneSubcategory school,
                                  int cost, int tier, int extraDraws, boolean consumesSlot) {
        register(id, category, school, cost, tier, extraDraws, consumesSlot,
                StackRule.STACKABLE, RuneStackGroup.NONE);
    }

    private static void unique(String id, RuneCategory category, RuneSubcategory school,
                               int cost, int tier, int extraDraws, boolean consumesSlot) {
        register(id, category, school, cost, tier, extraDraws, consumesSlot,
                StackRule.UNIQUE_BY_NAME, RuneStackGroup.NONE);
    }

    private static void exclusive(String id, RuneCategory category, RuneSubcategory school,
                                  int cost, int tier, int extraDraws, boolean consumesSlot,
                                  RuneStackGroup stackGroup) {
        register(id, category, school, cost, tier, extraDraws, consumesSlot,
                StackRule.UNIQUE_BY_TYPE, stackGroup);
    }

    private static void register(String id, RuneCategory category, RuneSubcategory school,
                                 int cost, int tier, int extraDraws, boolean consumesSlot,
                                 StackRule stackRule, RuneStackGroup stackGroup) {
        RUNES.put(id, new RuneDefinition(id, category, school, cost, tier, extraDraws,
                consumesSlot, stackRule, stackGroup));
    }

    public static RuneDefinition get(String id) {
        return RUNES.get(id);
    }

    public static boolean exists(String id) {
        return id != null && RUNES.containsKey(id);
    }

    public static boolean isEnabled(String id) {
        return exists(id) && !DISABLED.contains(id);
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
            if (isEnabled(def.id()) && def.tier() <= maxTier) {
                result.add(def.id());
            }
        }
        return result;
    }

    public static List<String> getRuneIdsByTierRange(int minTier, int maxTier) {
        List<String> result = new ArrayList<>();
        for (RuneDefinition def : RUNES.values()) {
            if (isEnabled(def.id()) && def.tier() >= minTier && def.tier() <= maxTier) {
                result.add(def.id());
            }
        }
        return result;
    }
}