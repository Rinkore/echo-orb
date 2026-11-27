package com.echobounce.engine;

import com.echobounce.core.OrbStats;
import com.echobounce.rune.RuneCategory;
import com.echobounce.rune.RuneDefinition;
import com.echobounce.rune.RuneDefinition.StackRule;
import com.echobounce.rune.RuneRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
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

    public static class BounceResult {
        public CastState immediateCast;
        public boolean wrapped;
        public boolean skippedWrapDelay;
        public int wrapDelayRemaining;
        public boolean forceReshuffle;
    }

    private record MainNode(String id, int row, int col, int slotIndex, ItemStack nestedOrb,
                            List<String> adjacentSupports, List<String> adjacentEchoes) {}

    private final List<MainNode> mainNodes = new ArrayList<>();
    private final List<String> modifierRunes = new ArrayList<>();
    private int mainCursor = 0;

    private final List<PendingTimerCast> pendingTimers = new ArrayList<>();
    private final List<CastState> deathrattles = new ArrayList<>();
    private final List<CastState> onHitTriggers = new ArrayList<>();
    private final List<CastState> materialTriggers = new ArrayList<>();

    public void initFromStats(OrbStats stats, RandomSource random) {
        initFromStats(stats, random, true);
    }

    public void initFromStats(OrbStats stats, RandomSource random, boolean applyModifiers) {
        mainNodes.clear();
        modifierRunes.clear();
        pendingTimers.clear();
        deathrattles.clear();
        onHitTriggers.clear();
        materialTriggers.clear();
        mainCursor = 0;

        int n = stats.getGridSize();
        List<String> grid = stats.getRunes();

        // Collect all MODIFIER runes anywhere in the backpack
        for (String id : grid) {
            addModifierRune(modifierRunes, id);
        }

        // Collect AlwaysCast MAIN / MODIFIER runes
        for (String ac : stats.getAlwaysCast()) {
            RuneDefinition def = RuneRegistry.get(ac);
            if (def != null && def.category() == RuneCategory.MAIN) {
                mainNodes.add(new MainNode(ac, -1, -1, -1, ItemStack.EMPTY, List.of(), List.of()));
            } else {
                addModifierRune(modifierRunes, ac);
            }
        }

        // Collect MAIN runes (and nested lower-tier Echo Orbs) in N x N grid along with 3x3 adjacent SUPPORT and ECHO runes
        for (int idx = 0; idx < n * n; idx++) {
            ItemStack nested = stats.getNestedOrbAt(idx);
            boolean isNestedOrb = !nested.isEmpty();
            String id = idx < grid.size() ? grid.get(idx) : "";
            if (!isNestedOrb) {
                RuneDefinition def = RuneRegistry.get(id);
                if (def == null || def.category() != RuneCategory.MAIN) continue;
            }

            int r = idx / n;
            int c = idx % n;
            List<String> adjSup = new ArrayList<>();
            List<String> adjEcho = new ArrayList<>();

            for (int dr = -1; dr <= 1; dr++) {
                for (int dc = -1; dc <= 1; dc++) {
                    if (dr == 0 && dc == 0) continue;
                    int nr = r + dr;
                    int nc = c + dc;
                    if (nr < 0 || nr >= n || nc < 0 || nc >= n) continue;
                    int nIdx = nr * n + nc;
                    if (nIdx >= grid.size()) continue;
                    String nId = grid.get(nIdx);
                    RuneDefinition nDef = RuneRegistry.get(nId);
                    if (nDef == null) continue;
                    if (nDef.category() == RuneCategory.SUPPORT) {
                        addWithStackRule(adjSup, nId, RuneCategory.SUPPORT);
                    } else if (nDef.category() == RuneCategory.ECHO) {
                        adjEcho.add(nId);
                    }
                }
            }
            mainNodes.add(new MainNode(isNestedOrb ? "__nested_orb__" : id, r, c, idx,
                    isNestedOrb ? nested.copy() : ItemStack.EMPTY, adjSup, adjEcho));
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
        if (def == null || def.category() != expectedCategory) {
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
            }
        }
        stats.setHitboxSize((stats.getHitboxSize() + hitboxAdd) * hitboxScale);
    }

    public BounceResult drawBounceBlock(OrbStats stats, RandomSource random) {
        return drawBounceBlock(stats, random, false);
    }

    public BounceResult drawBounceBlock(OrbStats stats, RandomSource random, boolean isChildOrb) {
        BounceResult result = new BounceResult();
        CastState state = new CastState();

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

        boolean allowSplit = !isChildOrb || allowChildSplit;
        if (!mainNodes.isEmpty()) {
            if (mainCursor >= mainNodes.size()) {
                mainCursor = 0;
                result.wrapped = true;
            }
            MainNode node = mainNodes.get(mainCursor++);
            applyMainNode(node, state, allowSplit);

            // Adjacent double/triple/quad cast triggers extra MAIN nodes
            int extraCasts = 0;
            for (String sup : node.adjacentSupports()) {
                if ("double_cast".equals(sup)) extraCasts += 1;
                else if ("triple_cast".equals(sup)) extraCasts += 2;
                else if ("quad_cast".equals(sup)) extraCasts += 3;
            }
            int maxExtra = Math.min(extraCasts, Math.max(0, mainNodes.size() - 1));
            for (int i = 0; i < maxExtra; i++) {
                if (mainCursor >= mainNodes.size()) mainCursor = 0;
                applyMainNode(mainNodes.get(mainCursor++), state, allowSplit);
            }
        }

        result.immediateCast = state;
        return result;
    }

    private void applyMainNode(MainNode node, CastState state, boolean allowSplit) {
        if (!node.nestedOrb().isEmpty()) {
            state.nestedOrbs.add(new CastState.NestedOrbEntry(node.slotIndex(), node.nestedOrb().copy()));
        } else {
            RuneDefinition mainDef = RuneRegistry.get(node.id());
            if (mainDef != null) state.rawDurabilityCost += mainDef.durabilityCost();
            state.activeRunes.add(node.id());
        }

        for (String sup : node.adjacentSupports()) {
            boolean isSplitSupport = "split_two".equals(sup) || "split_three".equals(sup)
                    || "star_burst".equals(sup) || "cluster_bomb".equals(sup);
            if (isSplitSupport && !allowSplit) {
                continue;
            }
            RuneDefinition def = RuneRegistry.get(sup);
            if (def != null) state.rawDurabilityCost += def.durabilityCost();
            switch (sup) {
                case "power_amp" -> state.powerMultiplier = Math.min(3.0f, state.powerMultiplier + 0.35f);
                case "area_expand" -> state.radiusMultiplier = Math.min(2.5f, state.radiusMultiplier + 0.25f);
                case "duration_extend" -> state.durationMultiplier = Math.min(3.0f, state.durationMultiplier + 0.35f);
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

        List<String> singleMain = List.of(node.id());
        for (String echo : node.adjacentEchoes()) {
            RuneDefinition def = RuneRegistry.get(echo);
            if (def != null) state.rawDurabilityCost += def.durabilityCost();
            switch (echo) {
                case "meta_echo_repeat" -> state.activeRunes.add(node.id());
                case "meta_alpha" -> state.activeRunes.add(mainNodes.get(0).id());
                case "meta_omega" -> state.activeRunes.add(mainNodes.get(mainNodes.size() - 1).id());
                case "trigger_on_hit" -> onHitTriggers.add(copyPayloadForMains(state, singleMain));
                case "trigger_timer" -> pendingTimers.add(new PendingTimerCast(
                        Math.max(10, Math.round(20 * state.durationMultiplier)),
                        copyPayloadForMains(state, singleMain)));
                case "trigger_deathrattle" -> deathrattles.add(copyPayloadForMains(state, singleMain));
                case "material_sensor" -> materialTriggers.add(copyPayloadForMains(state, singleMain));
            }
        }
    }

    private static CastState copyPayloadForMains(CastState parent, List<String> mains) {
        CastState payload = new CastState();
        payload.powerMultiplier = parent.powerMultiplier;
        payload.radiusMultiplier = parent.radiusMultiplier;
        payload.durationMultiplier = parent.durationMultiplier;
        payload.terrainProtect = parent.terrainProtect;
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
    public List<CastState> getMaterialTriggers() { return materialTriggers; }

    public boolean hasModifier(String id) {
        return modifierRunes.contains(id);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("MainCursor", mainCursor);
        tag.put("PendingTimers", writeTimers());
        tag.put("Deathrattles", writeCastList(deathrattles));
        tag.put("OnHitTriggers", writeCastList(onHitTriggers));
        tag.put("MaterialTriggers", writeCastList(materialTriggers));
        return tag;
    }

    public void load(CompoundTag tag) {
        mainCursor = tag.getInt("MainCursor");
        pendingTimers.clear();
        ListTag timers = tag.getList("PendingTimers", Tag.TAG_COMPOUND);
        for (int i = 0; i < timers.size(); i++) {
            CompoundTag ct = timers.getCompound(i);
            pendingTimers.add(new PendingTimerCast(ct.getInt("Ticks"), CastState.load(ct.getCompound("State"))));
        }
        readCastList(tag.getList("Deathrattles", Tag.TAG_COMPOUND), deathrattles);
        readCastList(tag.getList("OnHitTriggers", Tag.TAG_COMPOUND), onHitTriggers);
        readCastList(tag.getList("MaterialTriggers", Tag.TAG_COMPOUND), materialTriggers);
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
