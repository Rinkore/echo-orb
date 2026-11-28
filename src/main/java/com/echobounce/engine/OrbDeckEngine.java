package com.echobounce.engine;

import com.echobounce.core.OrbStats;
import com.echobounce.rune.RuneCategory;
import com.echobounce.rune.RuneDefinition;
import com.echobounce.rune.RuneDefinition.StackRule;
import com.echobounce.rune.RuneRegistry;
import com.echobounce.rune.RuneStackGroup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * N x N Backpack-grid orb execution engine:
 * - MODIFIER runes anywhere in the N x N grid modify the orb's attributes.
 * - MAIN runes trigger in scanline order on each bounce.
 * - SUPPORT & ECHO runes in the 3x3 neighborhood of a MAIN rune assist/echo that MAIN rune!
 */
public class OrbDeckEngine {

    public static class PendingTimerCast {
        public int ticksRemaining;
        public final CastState state;

        public PendingTimerCast(int ticksRemaining, CastState state) {
            this.ticksRemaining = ticksRemaining;
            this.state = state;
        }
    }

    private record Trigger(String id, CastState payload) {}

    public static final class BounceResult {
        private final CastState immediateCast = new CastState();
        private final List<Trigger> triggers = new ArrayList<>();

        public CastState immediateCast() { return immediateCast; }
    }

    private record SupportRune(int slotIndex, RuneDefinition definition) {}

    private record MainNode(String id, int slotIndex, ItemStack nestedOrb,
                            List<SupportRune> adjacentSupports, List<String> adjacentEchoes) {}

    private final List<MainNode> mainNodes = new ArrayList<>();
    private final List<String> modifierRunes = new ArrayList<>();
    private int mainCursor = 0;

    private final List<PendingTimerCast> pendingTimers = new ArrayList<>();
    private final List<CastState> deathrattles = new ArrayList<>();
    private final List<CastState> onHitTriggers = new ArrayList<>();

    public void initFromStats(OrbStats stats, RandomSource random) {
        initFromStats(stats, random, true);
    }

    public void initFromStats(OrbStats stats, RandomSource random, boolean applyModifiers) {
        mainNodes.clear();
        modifierRunes.clear();
        pendingTimers.clear();
        deathrattles.clear();
        onHitTriggers.clear();
        mainCursor = 0;

        int n = stats.getGridSize();
        List<String> grid = stats.getRunes();

        // Collect all MODIFIER runes anywhere in the backpack
        for (String id : grid) {
            addModifierRune(modifierRunes, id);
        }

        var topology = GridTopologyAnalyzer.analyze(n, grid, idx -> !stats.getNestedOrbAt(idx).isEmpty());
        for (var node : topology.nodes()) {
            ItemStack nested = node.nested() ? stats.getNestedOrbAt(node.slotIndex()).copy() : ItemStack.EMPTY;
            List<SupportRune> supports = node.edges().stream()
                    .filter(edge -> edge.type() == GridTopologyAnalyzer.LinkType.SUPPORT
                            || edge.type() == GridTopologyAnalyzer.LinkType.DIRECTIONAL)
                    .map(edge -> new SupportRune(edge.fromSlot(), RuneRegistry.get(grid.get(edge.fromSlot()))))
                    .toList();
            mainNodes.add(new MainNode(node.id(), node.slotIndex(), nested, supports, node.echoes()));
        }

        if (applyModifiers) {
            applyModifiersList(stats, modifierRunes);
        }
    }

    public static OrbStats computeEffectiveStats(OrbStats base) {
        OrbStats eff = new OrbStats();
        eff.load(base.save());
        applyModifiersList(eff, base.getNonEmptyRunes());
        return eff;
    }

    private static void addModifierRune(List<String> modifiers, String id) {
        addWithStackRule(modifiers, id, RuneCategory.MODIFIER);
    }

    private static void addWithStackRule(List<String> target, String id, RuneCategory expectedCategory) {
        RuneDefinition def = RuneRegistry.get(id);
        if (!RuneRegistry.isEnabled(id) || def.category() != expectedCategory) {
            return;
        }
        if (def.stackRule() == StackRule.UNIQUE_BY_NAME && target.contains(id)) {
            return;
        }
        if (def.stackRule() == StackRule.UNIQUE_BY_TYPE) {
            // Last installed rune wins inside the exclusive group.
            target.removeIf(existing -> {
                RuneDefinition old = RuneRegistry.get(existing);
                return old != null
                        && old.stackRule() == StackRule.UNIQUE_BY_TYPE
                        && old.stackGroup() == def.stackGroup();
            });
        }
        target.add(id);
    }

    private static void applyModifiersList(OrbStats stats, List<String> runes) {
        List<String> effective = new ArrayList<>();
        for (String id : runes) {
            addModifierRune(effective, id);
        }
        float hitboxAdd = 0.0f;
        float hitboxScale = 1.0f;
        for (String id : effective) {
            switch (id) {
                case "speed_boost" -> stats.setLaunchSpeed(Mth.clamp(stats.getLaunchSpeed() * 1.20f, 0.4f, 2.0f));
                case "air_brake" -> stats.setLaunchSpeed(Mth.clamp(stats.getLaunchSpeed() * 0.70f, 0.4f, 2.0f));
                case "mod_elasticity_up" -> stats.setElasticity(Mth.clamp(stats.getElasticity() + 0.06f, 0.30f, 0.88f));
                case "mod_elasticity_down" -> stats.setElasticity(Mth.clamp(stats.getElasticity() - 0.10f, 0.30f, 0.88f));
                case "mod_gravity_up" -> stats.setGravity(Mth.clamp(stats.getGravity() + 0.03f, 0.005f, 0.12f));
                case "mod_gravity_down" -> stats.setGravity(Mth.clamp(stats.getGravity() - 0.015f, 0.005f, 0.12f));
                case "mod_bounces_up" -> stats.setMaxBounces(Math.max(1, stats.getMaxBounces() + 1));
                case "mod_bounces_down" -> stats.setMaxBounces(Math.max(1, stats.getMaxBounces() - 1));
                case "precision_focus" -> stats.setSpread(Mth.clamp(stats.getSpread() - 5.0f, -15.0f, 45.0f));
                case "mod_scatter" -> stats.setSpread(Mth.clamp(stats.getSpread() + 10.0f, -15.0f, 45.0f));
                case "mod_hitbox_up" -> hitboxAdd += 0.25f;
                case "mod_hitbox_down" -> hitboxScale *= 0.75f;
                case "mod_fluid_bounce" -> stats.setFluidMode(OrbStats.FluidMode.BOUNCE);
                case "mod_fluid_pass" -> stats.setFluidMode(OrbStats.FluidMode.PASS);
                case "mod_pierce" -> stats.setPierceEntities(true);
                case "mod_recovery_return" -> stats.setRecoveryMode(OrbStats.RecoveryMode.RETURN);
                case "mod_recovery_teleport" -> stats.setRecoveryMode(OrbStats.RecoveryMode.TELEPORT);
                case "mod_recovery_drop" -> stats.setRecoveryMode(OrbStats.RecoveryMode.DROP);
                case "mod_recovery_destroy" -> stats.setRecoveryMode(OrbStats.RecoveryMode.DESTROY);
                case "mod_recovery_tether" -> stats.setRecoveryMode(OrbStats.RecoveryMode.TETHER);
            }
        }
        stats.setHitboxSize((stats.getHitboxSize() + hitboxAdd) * hitboxScale);
    }

    public BounceResult drawBounceBlock(OrbStats stats, OrbRuntimeContext context, boolean isChildOrb) {
        BounceResult result = new BounceResult();
        CastState state = result.immediateCast();

        state.oreOnly = hasModifier("mod_ore_filter");
        boolean allowChildSplit = hasModifier("mod_child_split");
        // Ballistic MODIFIER flags active on bounce (no secondary speed_boost acceleration)
        for (String mod : modifierRunes) {
            RuneDefinition def = RuneRegistry.get(mod);
            if (def != null) state.rawDurabilityCost += def.durabilityCost();
            switch (mod) {
                case "air_brake" -> state.airBrake = true;
                case "brief_hover" -> state.hoverTicks += 16;
                case "homing" -> state.homing = true;
                case "ground_hug" -> state.groundHug = true;
                case "phase_through" -> state.phaseThrough = true;
                case "mod_child_split" -> state.durabilityMultiplier *= 1.5f;
            }
        }

        if (mainNodes.isEmpty()) return result;
        boolean allowSplit = !isChildOrb || allowChildSplit;
        int size = mainNodes.size();
        mainCursor %= size;
        int draws = 1;
        BitSet usedMulticastSlots = new BitSet();
        int conditionalSkips = 0;
        // Set caps once for the whole draw; ordinary amplifiers must never lower a raised cap.
        for (int draw = 0; draw < draws; draw++) {
            MainNode node = mainNodes.get(mainCursor);
            mainCursor = (mainCursor + 1) % size;
            int counters = (int) node.adjacentEchoes().stream().filter("echo_counter"::equals).count();
            if ((counters > 0 && context.bounceCount() % (2 + counters) != 0)
                    || (node.adjacentEchoes().contains("echo_threshold") && context.currentSpeed() < 1.0)) continue;

            if (!node.nestedOrb().isEmpty()) {
                state.nestedOrbs.add(new CastState.NestedOrbEntry(node.slotIndex(), node.nestedOrb().copy()));
            } else {
                addMain(state, node.id());
            }

            for (SupportRune support : node.adjacentSupports()) {
                RuneDefinition def = support.definition();
                if (def.extraDraws() > 0) {
                    // A drawn MAIN can extend the chain, but the same physical rune contributes
                    // only once per bounce, even when shared by several MAINs or relays.
                    if (draws >= size || usedMulticastSlots.get(support.slotIndex())) continue;
                    usedMulticastSlots.set(support.slotIndex());
                    draws = Math.min(size, draws + def.extraDraws());
                }
                if (def.stackGroup() == RuneStackGroup.SPLIT && !allowSplit) continue;
                countRune(state, def);
                switch (def.id()) {
                    case "power_amp" -> state.powerMultiplier += 0.35f;
                    case "support_dir_up", "support_dir_down", "support_dir_left", "support_dir_right" ->
                            state.powerMultiplier += 0.70f;
                    case "area_expand" -> state.radiusMultiplier += 0.25f;
                    case "duration_extend" -> state.durationMultiplier = Math.min(3.0f, state.durationMultiplier + 0.35f);
                    case "support_overload_core" -> {
                        state.overloadCore = true;
                        state.powerMultiplier += 1.0f;
                        state.radiusMultiplier += 0.8f;
                        state.flatExtraCost += Math.round(stats.getMaxDurability() / 10.0f);
                    }
                    case "terrain_protect" -> state.terrainProtect = true;
                    case "silk_touch" -> state.silkTouch = true;
                    case "fortune_amp" -> state.fortuneLevel = Math.min(3, state.fortuneLevel + 2);
                    case "magnet_pickup" -> state.magnetPickup = true;
                    case "ally_exempt" -> state.allyExempt = true;
                    case "child_track_mother" -> state.childTrackMother = true;
                    case "split_two" -> state.splitPattern = "TWO";
                    case "split_three" -> state.splitPattern = "THREE";
                    case "star_burst" -> state.splitPattern = "STAR";
                    case "cluster_bomb" -> state.splitPattern = "CLUSTER";
                }
            }

            for (String id : node.adjacentEchoes()) {
                if ("echo_cond_skip".equals(id) && !context.shouldSkipNext()) continue;
                MainNode echoed = switch (id) {
                    case "meta_echo_repeat", "trigger_timer", "trigger_on_hit", "trigger_deathrattle" -> node;
                    case "meta_alpha" -> mainNodes.get(0);
                    case "meta_omega" -> mainNodes.get(size - 1);
                    default -> null;
                };
                // Legacy echo payloads execute rune IDs, not additional nested orb launches.
                if (echoed != null && !echoed.nestedOrb().isEmpty()) continue;
                countRune(state, RuneRegistry.get(id));
                switch (id) {
                    case "echo_cond_skip" -> conditionalSkips++;
                    case "meta_echo_repeat", "meta_alpha", "meta_omega" -> {
                        // The echo pays its own base cost, but its extra execution contributes to overload.
                        state.activeRunes.add(echoed.id());
                        state.participatingRunes++;
                    }
                    case "trigger_on_hit", "trigger_timer", "trigger_deathrattle" ->
                            result.triggers.add(new Trigger(id, copyPayloadForMains(state, List.of(node.id()))));
                }
            }
        }
        mainCursor = (mainCursor + conditionalSkips) % size;
        state.powerMultiplier = Math.min(state.overloadCore ? 4.0f : 3.0f, state.powerMultiplier);
        state.radiusMultiplier = Math.min(state.overloadCore ? 3.3f : 2.5f, state.radiusMultiplier);
        return result;
    }

    private static void addMain(CastState state, String id) {
        countRune(state, RuneRegistry.get(id));
        state.activeRunes.add(id);
    }

    private static void countRune(CastState state, RuneDefinition definition) {
        state.rawDurabilityCost += definition.durabilityCost();
        state.participatingRunes++;
    }

    /** Do not arm delayed effects until the cast has paid its durability. */
    public void commitTriggers(BounceResult result) {
        for (Trigger trigger : result.triggers) {
            CastState payload = trigger.payload();
            switch (trigger.id()) {
                case "trigger_on_hit" -> onHitTriggers.add(payload);
                case "trigger_timer" -> pendingTimers.add(new PendingTimerCast(
                        Math.max(10, Math.round(20 * payload.durationMultiplier)), payload));
                case "trigger_deathrattle" -> deathrattles.add(payload);
            }
        }
    }

    private static CastState copyPayloadForMains(CastState parent, List<String> mains) {
        CastState payload = new CastState();
        payload.powerMultiplier = Math.min(parent.overloadCore ? 4.0f : 3.0f, parent.powerMultiplier);
        payload.radiusMultiplier = Math.min(parent.overloadCore ? 3.3f : 2.5f, parent.radiusMultiplier);
        payload.durationMultiplier = parent.durationMultiplier;
        payload.terrainProtect = parent.terrainProtect;
        payload.oreOnly = parent.oreOnly;
        payload.silkTouch = parent.silkTouch;
        payload.fortuneLevel = parent.fortuneLevel;
        payload.magnetPickup = parent.magnetPickup;
        payload.allyExempt = parent.allyExempt;
        payload.childTrackMother = parent.childTrackMother;
        payload.durabilityMultiplier = parent.durabilityMultiplier;
        payload.activeRunes.addAll(mains);
        return payload;
    }

    public int peekNextRuneColor(OrbStats stats) {
        if (!mainNodes.isEmpty()) {
            int idx = mainCursor % mainNodes.size();
            MainNode next = mainNodes.get(idx);
            if (!next.nestedOrb().isEmpty()) {
                return RuneCategory.MAIN.getArgbColor();
            }
            RuneDefinition def = RuneRegistry.get(next.id());
            if (def != null) return def.subcategory().getArgbColor();
        }
        return RuneCategory.MAIN.getArgbColor();
    }

    public int getMainCursor() {
        return mainCursor;
    }

    public void setMainCursor(int mainCursor) {
        this.mainCursor = Math.max(0, mainCursor);
    }

    public List<PendingTimerCast> getPendingTimers() { return pendingTimers; }
    public List<CastState> getDeathrattles() { return deathrattles; }
    public List<CastState> getOnHitTriggers() { return onHitTriggers; }

    public boolean hasModifier(String id) {
        return modifierRunes.contains(id);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("MainCursor", mainCursor);
        tag.put("PendingTimers", writeTimers());
        tag.put("Deathrattles", writeCastList(deathrattles));
        tag.put("OnHitTriggers", writeCastList(onHitTriggers));
        return tag;
    }

    public void load(CompoundTag tag) {
        setMainCursor(tag.getInt("MainCursor"));
        pendingTimers.clear();
        ListTag timers = tag.getList("PendingTimers", Tag.TAG_COMPOUND);
        for (int i = 0; i < timers.size(); i++) {
            CompoundTag ct = timers.getCompound(i);
            pendingTimers.add(new PendingTimerCast(ct.getInt("Ticks"), CastState.load(ct.getCompound("State"))));
        }
        readCastList(tag.getList("Deathrattles", Tag.TAG_COMPOUND), deathrattles);
        readCastList(tag.getList("OnHitTriggers", Tag.TAG_COMPOUND), onHitTriggers);
    }

    private ListTag writeTimers() {
        ListTag timers = new ListTag();
        for (PendingTimerCast t : pendingTimers) {
            CompoundTag ct = new CompoundTag();
            ct.putInt("Ticks", t.ticksRemaining);
            ct.put("State", t.state.save());
            timers.add(ct);
        }
        return timers;
    }

    private static ListTag writeCastList(List<CastState> list) {
        ListTag tag = new ListTag();
        for (CastState s : list) tag.add(s.save());
        return tag;
    }

    private static void readCastList(ListTag tag, List<CastState> dest) {
        dest.clear();
        for (int i = 0; i < tag.size(); i++) dest.add(CastState.load(tag.getCompound(i)));
    }
}
