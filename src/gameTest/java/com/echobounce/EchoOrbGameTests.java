package com.echobounce;

import com.echobounce.block.RedstonePulseBlock;
import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
import com.echobounce.engine.GridTopologyAnalyzer;
import com.echobounce.engine.OrbDeckEngine;
import com.echobounce.engine.OrbRuntimeContext;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.menu.OrbBenchMenu;
import com.echobounce.registry.ModBlocks;
import com.echobounce.registry.ModCreativeTabs;
import com.echobounce.registry.ModItems;
import com.echobounce.rune.RuneExecutor;
import com.echobounce.rune.RuneRegistry;
import com.echobounce.safety.OrbTethers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EchoOrbGameTests {
    private static final String TEMPLATE = "acceptance_room";

    @GameTest(template = TEMPLATE)
    public static void waterSkipDependsOnSpeedAndAngle(GameTestHelper t) {
        BlockPos pool = new BlockPos(4, 2, 3);
        t.setBlock(pool, Blocks.WATER);
        var surface = t.getLevel().getFluidState(t.absolutePos(pool));
        var center = Vec3.atBottomCenterOf(t.absolutePos(pool));
        double surfaceY = center.y + surface.getHeight(t.getLevel(), t.absolutePos(pool));
        var stats = board(3, 0, "mod_fluid_bounce");
        stats.setFluidMode(OrbStats.FluidMode.BOUNCE);
        stats.setMaxBounces(4);
        stats.setSpread(0);
        var level = t.getLevel();
        var shallow = new EchoBounceOrbEntity(level, center.x - 0.35, surfaceY + 0.1, center.z,
                t.absolutePos(pool), ItemStack.EMPTY, stats);
        shallow.setDeltaMovement(0.65, -0.085, 0);
        shallow.tick();
        t.assertTrue(shallow.getY() > surfaceY && shallow.getDeltaMovement().x > 0.49
                        && shallow.getDeltaMovement().y > 0 && shallow.getDeltaMovement().y < 0.20,
                "Fast glancing impact must preserve forward motion and leave the water in a low hop");
        shallow.discard();
        var steep = new EchoBounceOrbEntity(level, center.x, surfaceY + 0.1, center.z,
                t.absolutePos(pool), ItemStack.EMPTY, stats);
        steep.setDeltaMovement(0, -0.45, 0);
        steep.tick();
        t.assertTrue(steep.getY() < surfaceY && steep.getDeltaMovement().y < 0,
                "A near-vertical drop must enter the water without rebounding");
        steep.discard();
        var slow = new EchoBounceOrbEntity(level, center.x, surfaceY + 0.015, center.z,
                t.absolutePos(pool), ItemStack.EMPTY, stats);
        slow.setDeltaMovement(0.16, 0, 0);
        slow.tick();
        t.assertTrue(slow.getY() < surfaceY && slow.getDeltaMovement().y < 0,
                "A slow glancing contact must sink instead of skimming forever");
        slow.discard();
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void creativeFiltersUseOneTabAndCorrectTags(GameTestHelper t) {
        var tabs = net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB;
        long ownedTabs = tabs.keySet().stream().filter(id -> id.getNamespace().equals(EchoBounceOrbMod.MOD_ID)).count();
        var mainTab = ModCreativeTabs.MAIN_TAB.get();
        t.assertTrue(ownedTabs == 1 && mainTab.hasSearchBar(), "Echo Orb must register only one searchable creative tab");
        var level = t.getLevel();
        mainTab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), false, level.registryAccess()));
        for (var rune : RuneRegistry.getAll()) {
            var stack = new ItemStack(ModItems.RUNE_ITEMS.get(rune.id()).get());
            var role = net.minecraft.tags.ItemTags.create(ModCreativeTabs.categoryTag(rune.category()));
            var school = net.minecraft.tags.ItemTags.create(ModCreativeTabs.schoolTag(null, rune.subcategory()));
            var scoped = net.minecraft.tags.ItemTags.create(ModCreativeTabs.schoolTag(rune.category(), rune.subcategory()));
            boolean visible = RuneRegistry.isEnabled(rune.id());
            boolean displayed = mainTab.getDisplayItems().stream().anyMatch(entry -> entry.is(stack.getItem()));
            boolean searchable = mainTab.getSearchTabDisplayItems().stream().anyMatch(entry -> entry.is(stack.getItem()));
            t.assertTrue(displayed == visible && searchable == visible, "Unexpected creative tab visibility for " + rune.id());
            t.assertTrue(stack.is(role) == visible && stack.is(school) == visible && stack.is(scoped) == visible,
                    "Unexpected creative tag membership for " + rune.id());
        }
        t.succeed();
    }

    private static OrbStats board(int size, Object... tiles) {
        OrbStats stats = new OrbStats();
        stats.setGridSize(size);
        for (int i = 0; i < tiles.length; i += 2) stats.setRuneAt((int) tiles[i], (String) tiles[i + 1]);
        return stats;
    }

    private static OrbDeckEngine engine(GameTestHelper helper, OrbStats stats) {
        OrbDeckEngine engine = new OrbDeckEngine();
        engine.initFromStats(stats, helper.getLevel().random, false);
        return engine;
    }

    @GameTest(template = TEMPLATE)
    public static void relayTopologyAndLegacyData(GameTestHelper t) {
        OrbStats stats = board(4, 0, "shockwave", 5, "support_relay", 6, "support_relay",
                9, "support_relay", 10, "support_relay", 15, "power_amp", 4, "material_sensor",
                1, "duration_extend", 2, "support_insulator");
        var topology = GridTopologyAnalyzer.analyze(4, stats.getRunes(), i -> false);
        var main = topology.nodes().get(0);
        t.assertTrue(main.supports().equals(List.of("duration_extend", "power_amp")), "Direct and relayed supports must both contribute");
        t.assertTrue(main.echoes().isEmpty() && main.edges().stream().filter(e -> e.type() == GridTopologyAnalyzer.LinkType.RELAY).count() == 4,
                "Only reachable relay links are shown, and disabled Echo must be absent");
        t.assertTrue(main.edges().stream().noneMatch(e -> e.fromSlot() == 2 || e.fromSlot() == 4), "Only valid cells may link");
        t.assertTrue(RuneRegistry.exists("material_sensor") && !RuneRegistry.getRuneIdsByTierRange(1,4).contains("material_sensor"), "Legacy ID must exist but stay out of loot");
        CompoundTag tag = stats.save();
        ListTag innate = new ListTag();
        innate.add(StringTag.valueOf("mechanical_toggle"));
        tag.put("AlwaysCast", innate);
        stats.load(tag);
        CastState cast = engine(t, stats).drawBounceBlock(stats, new OrbRuntimeContext(1, 1, 64, false, 1, 0), false).get(0);
        t.assertTrue(cast.activeRunes.equals(List.of("shockwave")) && cast.getEffectiveDurabilityCost() == 4, "Legacy innate rune must be ignored");
        t.assertTrue(!stats.save().contains("AlwaysCast"), "Resaving must omit the obsolete tag");
        t.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "legacy_amplifiers")
    public static void legacyAmplifiersLoadButDoNotLinkOrAffectCasts(GameTestHelper t) {
        // Every directional support points at the central MAIN; the core is diagonally adjacent.
        List<String> oldGrid = List.of("support_overload_core", "support_dir_down", "",
                "support_dir_right", "shockwave", "support_dir_left", "", "support_dir_up", "");
        CompoundTag oldSave = new CompoundTag();
        oldSave.putInt("GridSize", 3);
        ListTag oldRunes = new ListTag();
        oldGrid.forEach(id -> oldRunes.add(StringTag.valueOf(id)));
        oldSave.put("Runes", oldRunes);
        var restored = new OrbStats();
        restored.load(oldSave);
        t.assertTrue(restored.getRunes().equals(oldGrid) && oldRunes.equals(restored.save().get("Runes")),
                "Disabled amplifier IDs must survive loading and resaving in their original slots");

        var topology = GridTopologyAnalyzer.analyze(3, restored.getRunes(), i -> false);
        t.assertTrue(topology.nodes().size() == 1 && topology.nodes().get(0).slotIndex() == 4
                        && topology.nodes().get(0).supports().isEmpty() && topology.edges().isEmpty(),
                "Legacy amplifier slots must not contribute any links to the MAIN");
        var casts = engine(t, restored).drawBounceBlock(restored, new OrbRuntimeContext(1, 1, 64, false, 1, 0), false);
        t.assertTrue(casts.size() == 1 && casts.get(0).activeRunes.equals(List.of("shockwave")),
                "The original MAIN must still cast");
        var cast = casts.get(0);
        t.assertTrue(cast.powerMultiplier == 1.0f && cast.radiusMultiplier == 1.0f && cast.durationMultiplier == 1.0f
                        && cast.participatingRunes == 1 && cast.rawDurabilityCost == 2 && cast.getEffectiveDurabilityCost() == 2,
                "Disabled amplifiers must not grant bonuses, participate, or add a durability surcharge");

        var player = t.makeMockSurvivalPlayer();
        var inventory = player.getInventory();
        var host = new ItemStack(ModItems.APPRENTICE_ORB.get());
        restored.saveToItemStack(host);
        inventory.setItem(0, host);
        var menu = new OrbBenchMenu(1, inventory, 0, 3);
        var legacyCore = ModItems.RUNE_ITEMS.get("support_overload_core").get();
        t.assertTrue(menu.getSlot(0).getItem().is(legacyCore), "Legacy runes must still appear in their old slots");
        menu.clicked(0, 0, ClickType.PICKUP, player);
        t.assertTrue(menu.getCarried().is(legacyCore) && OrbStats.fromItemStack(host).getRuneAt(0).isEmpty(),
                "A legacy rune must be removable and the removal must persist");
        menu.clicked(0, 0, ClickType.PICKUP, player);
        t.assertTrue(menu.getCarried().is(legacyCore) && menu.getSlot(0).getItem().isEmpty(),
                "The removed rune must not be reinsertable into the backpack");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void relayOppositeSectorRotatesInAllEightDirections(GameTestHelper t) {
        // Clockwise around the central relay, starting directly above it.
        int[] neighbors = {1, 2, 5, 8, 7, 6, 3, 0};
        for (int direction = 0; direction < neighbors.length; direction++) {
            OrbStats stats = board(3, 4, "support_relay", neighbors[direction], "shockwave");
            for (int slot : neighbors) {
                if (slot != neighbors[direction]) stats.setRuneAt(slot, "power_amp");
            }
            var node = GridTopologyAnalyzer.analyze(3, stats.getRunes(), i -> false).nodes().get(0);
            var shownSources = node.linksFrom(node.slotIndex()).stream()
                    .filter(edge -> edge.type() == GridTopologyAnalyzer.LinkType.SUPPORT && edge.toSlot() == 4)
                    .map(GridTopologyAnalyzer.LinkEdge::fromSlot).sorted().toList();
            var expectedSources = List.of(neighbors[(direction + 3) % 8], neighbors[(direction + 4) % 8],
                    neighbors[(direction + 5) % 8]).stream().sorted().toList();
            t.assertTrue(shownSources.equals(expectedSources), "Relay should conduct only through its opposite sector: " + direction);
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void relayAlternateArrivalCollectsSupportOnceAndDoesNotCarryEcho(GameTestHelper t) {
        OrbStats stats = board(6, 8, "shockwave", 14, "support_relay", 15, "support_relay", 21, "support_relay",
                26, "power_amp", 27, "duration_extend", 28, "echo_counter");
        var node = GridTopologyAnalyzer.analyze(6, stats.getRunes(), i -> false).nodes().get(0);
        t.assertTrue(node.supports().equals(List.of("duration_extend", "power_amp")) && node.echoes().isEmpty(),
                "An alternate arrival must unlock the southwest support, but relay no Echo and no duplicate support");
        t.assertTrue(node.linksFrom(26).equals(List.of(
                        new GridTopologyAnalyzer.LinkEdge(26, 21, GridTopologyAnalyzer.LinkType.SUPPORT),
                        new GridTopologyAnalyzer.LinkEdge(21, 15, GridTopologyAnalyzer.LinkType.RELAY),
                        new GridTopologyAnalyzer.LinkEdge(15, 8, GridTopologyAnalyzer.LinkType.RELAY))),
                "Hovering the southwest support must not splice in the incompatible route through slot 14");
        t.assertTrue(node.linksFrom(27).size() == 3 && node.linksFrom(28).isEmpty(),
                "The common support gets a single route; the relayed Echo has none");
        var cast = engine(t, stats).drawBounceBlock(stats, new OrbRuntimeContext(1, 1, 64, false, 1, 0), false).get(0);
        t.assertTrue(cast.participatingRunes == 3 && Math.abs(cast.powerMultiplier - 1.15f) < 0.0001f
                        && Math.abs(cast.durationMultiplier - 1.15f) < 0.0001f,
                "Flight must use exactly the same two supports once each");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void relayRingDoesNotRepeatSlotsInAPath(GameTestHelper t) {
        OrbStats stats = board(6, 7, "shockwave", 8, "support_relay", 9, "support_relay", 16, "support_relay",
                22, "support_relay", 27, "support_relay", 26, "support_relay", 19, "support_relay",
                13, "support_relay", 23, "power_amp");
        var node = GridTopologyAnalyzer.analyze(6, stats.getRunes(), i -> false).nodes().get(0);
        for (int slot : new int[]{8, 9, 16, 22, 27, 26, 19, 13, 23}) {
            var route = node.linksFrom(slot);
            t.assertTrue(!route.isEmpty() && route.get(0).fromSlot() == slot
                            && route.get(route.size() - 1).toSlot() == 7
                            && route.stream().map(GridTopologyAnalyzer.LinkEdge::fromSlot).distinct().count() == route.size(),
                    "Every hover route around the relay ring must reach the main without repeating a slot: " + slot);
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void relayStopsAfterEightHops(GameTestHelper t) {
        OrbStats stats = board(6, 0, "shockwave", 1, "support_relay", 2, "support_relay", 3, "support_relay",
                4, "support_relay", 11, "support_relay", 17, "support_relay", 23, "support_relay",
                29, "support_relay", 34, "power_amp");
        var eighth = GridTopologyAnalyzer.analyze(6, stats.getRunes(), i -> false).nodes().get(0);
        t.assertTrue(eighth.supports().equals(List.of("power_amp")) && eighth.linksFrom(34).size() == 9,
                "A support may connect through eight relays");
        stats.setRuneAt(34, "support_relay");
        stats.setRuneAt(33, "power_amp");
        var ninth = GridTopologyAnalyzer.analyze(6, stats.getRunes(), i -> false).nodes().get(0);
        t.assertTrue(ninth.supports().isEmpty() && ninth.linksFrom(34).isEmpty() && ninth.linksFrom(33).isEmpty(),
                "A ninth relay and its support must both be unreachable");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void relaySplitUsesHighestReachableSlot(GameTestHelper t) {
        OrbStats stats = board(3, 0, "split_two", 1, "shockwave", 4, "support_relay", 8, "split_three");
        var node = GridTopologyAnalyzer.analyze(3, stats.getRunes(), i -> false).nodes().get(0);
        t.assertTrue(node.supports().equals(List.of("split_three"))
                        && node.edges().stream().anyMatch(e -> e.fromSlot() == 8 && e.toSlot() == 4)
                        && node.edges().stream().noneMatch(e -> e.fromSlot() == 0),
                "Highest reachable split slot must win and be the only split link shown");
        var cast = engine(t, stats).drawBounceBlock(stats, new OrbRuntimeContext(1, 1, 64, false, 1, 0), false).get(0);
        t.assertTrue("THREE".equals(cast.splitPattern), "Flight must use the same split winner as the editor");
        t.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "support_scaling")
    public static void supportsStackWithoutOldCapsAndFortuneUsesPowerThresholds(GameTestHelper t) {
        var context = new OrbRuntimeContext(1, 1, 64, false, 1, 0);
        var small = board(3, 4, "precision_mine", 0, "fortune_amp", 1, "fortune_amp");
        for (int slot : new int[]{2, 3, 5, 6, 7, 8}) small.setRuneAt(slot, "power_amp");
        var low = engine(t, small).drawBounceBlock(small, context, false).get(0);
        t.assertTrue(low.powerMultiplier == 1.90f && low.fortuneLevel == 1,
                "Less than +100% power and duplicate Fortune supports must still give Fortune I");
        small.setRuneAt(1, "power_amp");
        var mid = engine(t, small).drawBounceBlock(small, context, false).get(0);
        t.assertTrue(mid.powerMultiplier == 2.05f && mid.fortuneLevel == 2,
                "Crossing +100% power must give Fortune II");

        for (String support : List.of("power_amp", "area_expand", "duration_extend")) {
            var large = board(6, 14, "precision_mine", 7, "fortune_amp");
            for (int slot : new int[]{8, 13, 15, 16, 20, 26}) large.setRuneAt(slot, "support_relay");
            for (int slot = 0; slot < large.getCapacity(); slot++) {
                if (large.getRuneAt(slot).isEmpty()) large.setRuneAt(slot, support);
            }
            var cast = engine(t, large).drawBounceBlock(large, context, false).get(0);
            int copies = cast.participatingRunes - 2;
            t.assertTrue(copies >= 16, "Fixture must link enough supports to exceed the old caps");
            switch (support) {
                case "power_amp" -> t.assertTrue(cast.powerMultiplier == (100 + 15 * copies) / 100.0f
                        && cast.fortuneLevel == 3, "Power must pass the old cap and Fortune must cap at III");
                case "area_expand" -> t.assertTrue(cast.radiusMultiplier == (100 + 10 * copies) / 100.0f,
                        "Radius must pass the old cap without losing stacks");
                case "duration_extend" -> t.assertTrue(cast.durationMultiplier == (100 + 15 * copies) / 100.0f,
                        "Duration must pass the old cap without losing stacks");
            }
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void gatesAndRetiredConditionalSkipDuringMulticast(GameTestHelper t) {
        OrbStats gated = board(3, 4, "shockwave", 0, "echo_counter", 2, "echo_counter", 6, "echo_threshold");
        OrbDeckEngine deck = engine(t, gated);
        for (int bounce = 1; bounce <= 8; bounce++) {
            var states = deck.drawBounceBlock(gated, new OrbRuntimeContext(bounce, bounce == 3 ? 0.99 : 1.0, 64, false, 1, 0), false);
            int cost = states.stream().mapToInt(CastState::getEffectiveDurabilityCost).sum();
            t.assertTrue(cost == (bounce == 6 ? 2 : 0), "Gates must not charge a skipped MAIN");
        }

        OrbStats stats = board(4, 0, "shockwave", 1, "double_cast", 4, "echo_cond_skip", 5, "power_amp",
                3, "redstone_signal_sampler", 15, "glimmer_beacon");
        // 4x4 row-major nodes 0, 3, and 15; the retired echo no longer advances the cursor.
        deck = engine(t, stats);
        var states = deck.drawBounceBlock(stats, new OrbRuntimeContext(1, 1, 64, false, 1, 12), false);
        t.assertTrue(states.size() == 2 && states.get(0).activeRunes.equals(List.of("shockwave"))
                        && states.get(1).activeRunes.equals(List.of("redstone_signal_sampler")) && deck.getMainCursor() == 2,
                "The retired echo must not advance the cursor after multicast");
        var state = states.get(0);
        t.assertTrue(state.participatingRunes == 2 && state.getEffectiveDurabilityCost() == 3
                        && states.get(1).participatingRunes == 1 && states.get(1).getEffectiveDurabilityCost() == 1,
                "Only the initiating MAIN must pay for its amplifier; the retired echo costs nothing");
        t.assertTrue(state.powerMultiplier == 1.15f && states.get(1).powerMultiplier == 1.0f,
                "The ordinary power bonus must not leak across MAINs");
        t.succeed();
    }

    private static List<String> drawnMains(List<CastState> states) {
        return states.stream().flatMap(state -> state.activeRunes.stream()).toList();
    }

    @GameTest(template = TEMPLATE)
    public static void multicastChainsWithoutReusingSlots(GameTestHelper t) {
        var context = new OrbRuntimeContext(1, 1, 64, false, 1, 0);
        // Slot 2 is shared by the first two MAINs. Slot 9 is linked only to the second.
        OrbStats stats = board(5, 1, "shockwave", 2, "double_cast", 3, "glimmer_beacon",
                9, "double_cast", 20, "redstone_signal_sampler", 24, "mechanical_toggle");
        var deck = engine(t, stats);
        var cast = deck.drawBounceBlock(stats, context, false);
        t.assertTrue(drawnMains(cast).equals(List.of("shockwave", "glimmer_beacon", "redstone_signal_sampler")),
                "A distinct multicast rune on an extra MAIN must extend the chain, without reusing the shared rune");
        t.assertTrue(cast.stream().allMatch(state -> state.participatingRunes == 1)
                        && cast.stream().mapToInt(state -> state.rawDurabilityCost).sum() == 4 && deck.getMainCursor() == 3,
                "Only the three executed MAINs are charged; multicast slots only control draws");
        var next = deck.drawBounceBlock(stats, context, false);
        t.assertTrue(drawnMains(next).equals(List.of("mechanical_toggle")) && deck.getMainCursor() == 0,
                "The next bounce must resume at the first MAIN not drawn");

        for (String id : List.of("double_cast", "triple_cast", "quad_cast")) {
            OrbStats single = board(4, 0, "shockwave", 1, id, 2, "glimmer_beacon",
                    12, "redstone_signal_sampler", 15, "mechanical_toggle");
            var singleCast = engine(t, single).drawBounceBlock(single, context, false);
            int wanted = 1 + RuneRegistry.get(id).extraDraws();
            t.assertTrue(singleCast.size() == wanted && singleCast.stream().allMatch(state -> state.participatingRunes == 1),
                    "Each multicast tier should open its advertised draws exactly once per slot: " + id);
        }

        OrbStats wrap = board(4, 0, "shockwave", 1, "double_cast", 4, "double_cast",
                8, "glimmer_beacon", 12, "redstone_signal_sampler");
        deck = engine(t, wrap);
        deck.setMainCursor(2);
        var wrapped = deck.drawBounceBlock(wrap, context, false);
        t.assertTrue(drawnMains(wrapped).equals(List.of("redstone_signal_sampler")), "Unlinked multicast must not affect the current MAIN");
        wrapped = deck.drawBounceBlock(wrap, context, false);
        t.assertTrue(drawnMains(wrapped).equals(List.of("shockwave", "glimmer_beacon", "redstone_signal_sampler"))
                        && deck.getMainCursor() == 0,
                "Separate copies can stack, but a bounce may visit each MAIN only once");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void multicastPaysAndSplitsEachMainSeparately(GameTestHelper t) {
        OrbStats stats = board(4, 5, "shockwave", 6, "glimmer_beacon", 0, "power_amp", 9, "area_expand",
                10, "double_cast", 4, "split_two", 7, "split_three");
        stats.setMaxDurability(1000);
        stats.setMaxBounces(5);
        stats.setSpread(0);
        stats.setRecoveryMode(OrbStats.RecoveryMode.NONE);
        var casts = engine(t, stats).drawBounceBlock(stats, new OrbRuntimeContext(1, 1, 64, false, 1, 0), false);
        t.assertTrue(casts.size() == 2, "Double cast must draw exactly two MAINs");
        var first = casts.get(0);
        var second = casts.get(1);
        t.assertTrue(first.powerMultiplier == 1.15f && second.powerMultiplier == 1.0f
                        && first.radiusMultiplier == 1.10f && second.radiusMultiplier == 1.10f,
                "Power must stay local, but a shared area support must benefit both MAINs");
        t.assertTrue(first.participatingRunes == 4 && first.rawDurabilityCost == 6 && first.getEffectiveDurabilityCost() == 7
                        && second.participatingRunes == 3 && second.rawDurabilityCost == 5 && second.getEffectiveDurabilityCost() == 5,
                "Each MAIN must pay for its linked supports and apply the participation surcharge separately");
        t.assertTrue(first.splitPattern.equals("TWO") && second.splitPattern.equals("THREE"),
                "One MAIN's split pattern must not overwrite the other");

        BlockPos floor = new BlockPos(6, 2, 3);
        t.setBlock(floor, Blocks.STONE);
        Vec3 impact = Vec3.atCenterOf(t.absolutePos(floor)).add(0, 0.75, 0);
        var area = new AABB(t.absolutePos(floor)).inflate(2);
        class Probe extends EchoBounceOrbEntity {
            final java.util.ArrayList<String> executed = new java.util.ArrayList<>();
            Probe(OrbStats setup) {
                super(t.getLevel(), impact.x, impact.y, impact.z, t.absolutePos(floor), ItemStack.EMPTY, setup);
            }
            @Override
            protected void executeCastState(CastState cast, Vec3 pos, BlockPos block, Direction face) {
                executed.addAll(cast.activeRunes);
            }
            void bounce() {
                setDeltaMovement(0, -0.9, 0);
                tick();
            }
        }
        stats.setDurability(1000);
        var full = new Probe(stats);
        full.bounce();
        t.assertTrue(full.executed.equals(List.of("shockwave", "glimmer_beacon"))
                        && full.getStats().getDurability() == 1000 - first.getEffectiveDurabilityCost() - second.getEffectiveDurabilityCost(),
                "The bounce must execute and pay each MAIN in draw order");
        var children = t.getLevel().getEntitiesOfClass(EchoBounceOrbEntity.class, area);
        t.assertTrue(children.size() == 5, "Both split patterns must spawn children (2 + 3)");
        children.forEach(EchoBounceOrbEntity::discard);
        full.discard();

        stats.setDurability(first.getEffectiveDurabilityCost() + 1);
        var partial = new Probe(stats);
        partial.bounce();
        t.assertTrue(partial.executed.equals(List.of("shockwave")) && partial.getStats().getDurability() == 1 && partial.isRemoved(),
                "An unaffordable second MAIN must recover the orb without undoing the first MAIN");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void nestedSettlementAndSalvage(GameTestHelper t) {
        for (var mode : OrbStats.RecoveryMode.values()) {
            ItemStack host = new ItemStack(ModItems.RESONANT_ORB.get());
            OrbStats stats = ((EchoBounceOrbItem) host.getItem()).getOrCreateStats(host);
            stats.setNestedOrbAt(0, new ItemStack(ModItems.CONSUMABLE_ORB.get()));
            stats.setRecoveryMode(mode);
            stats.saveToItemStack(host);
            OrbStats restored = OrbStats.fromItemStack(host);
            boolean preserves = mode.preservesOrbOnUnload() || mode == OrbStats.RecoveryMode.TETHER;
            t.assertTrue(restored.settleNestedOrbs(mode) != preserves, "Wrong settlement for " + mode);
            restored.saveToItemStack(host);
            t.assertTrue(OrbStats.fromItemStack(host).getNestedOrbAt(0).isEmpty() != preserves, "Wrong NBT for " + mode);
        }
        OrbStats stats = new OrbStats();
        stats.setMaxDurability(2000);
        int[] durability = {0, 1, 250, 251, 750, 751, 1000, 2000};
        int[] yield = {0, 1, 1, 2, 3, 4, 4, 4};
        for (int i = 0; i < durability.length; i++) {
            stats.setDurability(durability[i]);
            t.assertTrue(stats.getDestroyShardYield() == yield[i], "Unexpected salvage yield at " + durability[i]);
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 160)
    public static void poweredPedestalAndHoppers(GameTestHelper t) {
        BlockPos pedestal = new BlockPos(3, 2, 3);
        BlockPos top = pedestal.above();
        BlockPos bottom = pedestal.below();
        BlockPos power = pedestal.east();
        t.setBlock(bottom, Blocks.HOPPER);
        t.setBlock(pedestal, ModBlocks.REPAIR_PEDESTAL.get());
        t.setBlock(top, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        var input = (HopperBlockEntity) t.getBlockEntity(top);
        ItemStack orb = new ItemStack(ModItems.APPRENTICE_ORB.get());
        OrbStats stats = ((EchoBounceOrbItem) orb.getItem()).getOrCreateStats(orb);
        stats.setDurability(10);
        stats.saveToItemStack(orb);
        input.setItem(0, orb);
        input.setItem(1, new ItemStack(Items.AMETHYST_SHARD, 4));
        var be = t.getBlockEntity(pedestal);
        var access = be.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.NORTH).orElseThrow(IllegalStateException::new);
        var output = be.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.DOWN).orElseThrow(IllegalStateException::new);
        t.runAtTickTime(65, () -> {
            t.assertTrue(input.isEmpty() && access.getStackInSlot(1).getCount() == 4, "Hopper must route both item types");
            t.assertTrue(output.extractItem(0, 1, true).isEmpty(), "Damaged orb must not be extracted");
            t.assertTrue(((HopperBlockEntity) t.getBlockEntity(bottom)).isEmpty(), "Bottom hopper took a damaged orb");
            t.assertTrue(t.getBlockState(pedestal).getAnalogOutputSignal(t.getLevel(), t.absolutePos(pedestal)) == 0, "Initial comparator signal should be zero");
            // Temporarily lock the output to observe the full comparator value before extraction.
            t.setBlock(bottom.east(), Blocks.REDSTONE_BLOCK);
            t.setBlock(power, Blocks.REDSTONE_BLOCK);
        });
        t.runAtTickTime(90, () -> {
            int signal = t.getBlockState(pedestal).getAnalogOutputSignal(t.getLevel(), t.absolutePos(pedestal));
            t.assertTrue(signal > 0 && signal < 15, "Comparator must track partial progress");
        });
        t.runAtTickTime(115, () -> {
            t.assertTrue(t.getBlockState(pedestal).getAnalogOutputSignal(t.getLevel(), t.absolutePos(pedestal)) == 15, "Full orb must output 15");
            t.assertTrue(access.getStackInSlot(1).isEmpty(), "Must spend exactly four shards");
            t.setBlock(bottom.east(), Blocks.AIR);
            t.setBlock(power, Blocks.AIR);
            t.succeedWhen(() -> {
                var hopper = (HopperBlockEntity) t.getBlockEntity(bottom);
                t.assertTrue(!hopper.isEmpty(), "Bottom hopper must take a charged orb");
                t.assertTrue(OrbStats.fromItemStack(hopper.getItem(0)).getDurability() == 1000, "Output must be fully repaired");
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 80)
    public static void nestedOrbsRecoverInFlight(GameTestHelper t) {
        var modes = java.util.Arrays.stream(OrbStats.RecoveryMode.values())
                .filter(mode -> mode != OrbStats.RecoveryMode.TETHER).toArray(OrbStats.RecoveryMode[]::new);
        var projectiles = new EchoBounceOrbEntity[modes.length];
        String runId = java.util.UUID.randomUUID().toString();
        for (int i = 0; i < modes.length; i++) {
            BlockPos impact = new BlockPos(3 * i + 1, 2, 3);
            BlockPos source = impact.above(2);
            t.setBlock(impact.below(), Blocks.STONE);
            t.setBlock(impact, Blocks.STONE);
            t.setBlock(source, Blocks.DISPENSER);
            ItemStack host = new ItemStack(ModItems.RESONANT_ORB.get());
            OrbStats stats = ((EchoBounceOrbItem) host.getItem()).getOrCreateStats(host);
            stats.setRuneAt(0, "glimmer_beacon");
            // This recovery fixture must end before drawing the nested MAIN in slot 15.
            stats.setMaxBounces(1);
            ItemStack child = new ItemStack(ModItems.CONSUMABLE_ORB.get());
            OrbStats childStats = ((EchoBounceOrbItem) child.getItem()).getOrCreateStats(child);
            childStats.setRuneAt(0, "mod_recovery_drop");
            childStats.saveToItemStack(child);
            String testId = runId + modes[i].name();
            child.getOrCreateTag().putString("RecoveryTestId", testId);
            stats.setNestedOrbAt(15, child);
            stats.setRecoveryMode(modes[i]);
            stats.saveToItemStack(host);
            host.getOrCreateTag().putString("RecoveryTestId", testId);
            BlockPos hit = t.absolutePos(impact);
            var orb = new EchoBounceOrbEntity(t.getLevel(), hit.getX() + 0.5, hit.getY() + 1.2,
                    hit.getZ() + 0.5, t.absolutePos(source), host, stats);
            orb.setDeltaMovement(0, -1, 0);
            t.assertTrue(t.getLevel().addFreshEntity(orb), "Projectile must spawn");
            projectiles[i] = orb;
        }
        t.runAtTickTime(30, () -> {
            for (int i = 0; i < modes.length; i++) {
                t.assertTrue(projectiles[i].isRemoved(), "Expected the projectile to finish recovery for " + modes[i]);
                BlockPos impact = new BlockPos(3 * i + 1, 2, 3);
                var region = new AABB(t.absolutePos(impact)).inflate(3, 4, 3);
                String testId = runId + modes[i].name();
                var items = t.getLevel().getEntitiesOfClass(ItemEntity.class, region,
                        item -> item.getItem().hasTag() && testId.equals(item.getItem().getTag().getString("RecoveryTestId")));
                ItemStack result = ItemStack.EMPTY;
                if (modes[i] == OrbStats.RecoveryMode.DROP) {
                    result = items.stream().map(ItemEntity::getItem).filter(item -> item.is(ModItems.RESONANT_ORB.get()))
                            .findFirst().orElse(ItemStack.EMPTY);
                } else if (modes[i].preservesOrbOnUnload()) {
                    var dispenser = (net.minecraft.world.level.block.entity.DispenserBlockEntity)
                            t.getBlockEntity(impact.above(2));
                    result = dispenser.getItem(0);
                } else if (modes[i] == OrbStats.RecoveryMode.DESTROY) {
                    t.assertTrue(items.size() == 1 && items.get(0).getItem().is(ModItems.CONSUMABLE_ORB.get()),
                            "Self-destruct must eject the unlaunched nested orb, but not the host");
                } else {
                    t.assertTrue(items.stream().noneMatch(item -> item.getItem().getItem() instanceof EchoBounceOrbItem),
                            "NONE must not drop the host or nested orbs");
                }
                if (modes[i].preservesOrbOnUnload()) {
                    t.assertTrue(result.is(ModItems.RESONANT_ORB.get())
                                    && OrbStats.fromItemStack(result).getNestedOrbAt(15).is(ModItems.CONSUMABLE_ORB.get()),
                            "Unlaunched child must be returned in the host's NBT for " + modes[i]);
                }
            }
            t.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 70)
    public static void tetherKeepsDispenserOrbLockedUntilRecovery(GameTestHelper t) {
        BlockPos source = new BlockPos(3, 4, 3);
        BlockPos impact = source.below(3);
        t.setBlock(source, Blocks.DISPENSER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DispenserBlock.FACING, Direction.DOWN));
        t.setBlock(impact, Blocks.STONE);
        var dispenser = (net.minecraft.world.level.block.entity.DispenserBlockEntity) t.getBlockEntity(source);
        var orb = new ItemStack(ModItems.APPRENTICE_ORB.get());
        var stats = board(3, 0, "redstone_pulse", 7, "mod_recovery_tether");
        stats.setSpread(0);
        stats.saveToItemStack(orb);
        dispenser.setItem(0, orb);
        t.getLevel().scheduleTick(t.absolutePos(source), Blocks.DISPENSER, 1);
        t.runAtTickTime(1, () -> {
            t.assertTrue(dispenser.getItem(0).is(ModItems.APPRENTICE_ORB.get()) && OrbTethers.isLocked(dispenser.getItem(0)),
                    "Tethered launch must keep the same orb in the source slot and set its lock");
        });
        t.runAtTickTime(12, () -> {
            var stored = dispenser.getItem(0);
            t.assertTrue(!OrbTethers.isLocked(stored) && OrbStats.fromItemStack(stored).getDurability() == 999,
                    "Recovery must spend durability and unlock the original orb without removing it");
            t.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void oreFilterPersistsInEchoPayload(GameTestHelper t) {
        BlockPos pos = new BlockPos(3, 2, 3);
        t.setBlock(pos, Blocks.STONE);
        t.setBlock(pos.east(), Blocks.DEEPSLATE_IRON_ORE);
        var stats = board(3, 0, "precision_mine", 1, "trigger_timer", 8, "mod_ore_filter");
        var deck = engine(t, stats);
        var draw = deck.drawBounceBlock(stats, new OrbRuntimeContext(1, 1, 64, false, 1, 0), false);
        draw.forEach(deck::commitTriggers);
        var payload = CastState.load(deck.getPendingTimers().get(0).state.save());
        BlockPos hit = t.absolutePos(pos);
        var orb = new EchoBounceOrbEntity(t.getLevel(), hit.getX(), hit.getY(), hit.getZ(), hit, ItemStack.EMPTY, stats);
        RuneExecutor.execute(orb, payload, Vec3.atCenterOf(hit), hit, Direction.UP);
        t.assertBlockPresent(Blocks.STONE, pos);
        BlockPos ore = t.absolutePos(pos.east());
        RuneExecutor.execute(orb, payload, Vec3.atCenterOf(ore), ore, Direction.UP);
        t.assertBlockNotPresent(Blocks.DEEPSLATE_IRON_ORE, pos.east());
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void impactLockKeepsTheFirstEntity(GameTestHelper t) {
        BlockPos start = new BlockPos(2, 2, 2);
        var first = t.spawnWithNoFreeWill(EntityType.PIG, start.east());
        var second = t.spawnWithNoFreeWill(EntityType.PIG, start.east(2));
        var stats = board(3, 0, "homing", 1, "mod_impact_lock");
        var deck = engine(t, stats);
        t.assertTrue(deck.hasModifier("mod_impact_lock") && !deck.hasModifier("homing"), "Only one tracking mode may compile");
        Vec3 pos = Vec3.atBottomCenterOf(t.absolutePos(start));
        // Drive the normal collision callback directly to isolate target retention from entity motion.
        class ProbeOrb extends EchoBounceOrbEntity {
            ProbeOrb() { super(t.getLevel(), pos.x, pos.y, pos.z, t.absolutePos(start), ItemStack.EMPTY, stats); }
            void hit(net.minecraft.world.entity.Entity entity) { onHitEntity(new net.minecraft.world.phys.EntityHitResult(entity)); }
        }
        var orb = new ProbeOrb();
        orb.hit(first);
        orb.hit(second);
        t.assertTrue(first.getUUID().equals(orb.getImpactTargetUuid()), "Later hits must not replace the first target");
        var reloaded = new ProbeOrb();
        reloaded.load(orb.saveWithoutId(new CompoundTag()));
        t.assertTrue(first.getUUID().equals(reloaded.getImpactTargetUuid()), "The lock must survive an entity save/load");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void redstoneRunesUseWorldState(GameTestHelper t) {
        BlockPos hit = new BlockPos(3, 2, 3);
        BlockPos center = t.absolutePos(hit);
        Vec3 impact = Vec3.atCenterOf(center).add(0, 0.5, 0);
        t.setBlock(hit, Blocks.STONE);
        t.setBlock(hit.east(), Blocks.REDSTONE_BLOCK);
        t.spawnWithNoFreeWill(EntityType.PIG, hit.north().above());
        t.spawnWithNoFreeWill(EntityType.PIG, hit.south().above());
        t.spawnWithNoFreeWill(EntityType.PIG, hit.west().above());
        OrbStats stats = board(3, 0, "redstone_signal_sampler", 4, "redstone_entity_counter", 7, "echo_cond_skip", 8, "glimmer_beacon");
        ItemStack orb = new ItemStack(ModItems.APPRENTICE_ORB.get());
        stats.saveToItemStack(orb);
        var projectile = new EchoBounceOrbEntity(t.getLevel(), impact.x, impact.y, impact.z, center, orb, stats);
        var cast = new CastState();
        cast.activeRunes.addAll(List.of("redstone_signal_sampler", "redstone_entity_counter"));
        RuneExecutor.execute(projectile, cast, impact, center, Direction.UP);
        BlockPos counter = hit.above();
        t.assertBlockProperty(counter, RedstonePulseBlock.POWER, 3);
        t.assertTrue(projectile.getLastSampledSignal() == 15, "Sampler must read the impacted block's strongest neighbor signal");

        BlockPos shortPulse = hit.offset(3, 1, 0);
        cast.activeRunes.clear();
        cast.activeRunes.add("redstone_pulse");
        RuneExecutor.execute(projectile, cast, Vec3.atCenterOf(t.absolutePos(shortPulse)),
                t.absolutePos(shortPulse.below()), Direction.UP);
        t.assertBlockProperty(shortPulse, RedstonePulseBlock.POWER, 15);
        t.runAtTickTime(3, () -> t.assertRedstoneSignal(shortPulse, Direction.EAST, value -> value == 15,
                () -> "Short pulse must still power neighbors before 4 ticks"));
        t.runAtTickTime(5, () -> {
            t.assertBlockNotPresent(ModBlocks.REDSTONE_PULSE_NODE.get(), shortPulse);
            t.assertRedstoneSignal(shortPulse, Direction.EAST, value -> value == 0,
                    () -> "Short pulse must stop powering neighbors");
            t.assertBlockProperty(counter, RedstonePulseBlock.POWER, 3);
        });
        t.runAtTickTime(19, () -> t.assertBlockPresent(ModBlocks.REDSTONE_PULSE_NODE.get(), counter));
        t.runAtTickTime(21, () -> {
            t.assertBlockNotPresent(ModBlocks.REDSTONE_PULSE_NODE.get(), counter);
            t.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 60)
    public static void variablePulseExpires(GameTestHelper t) {
        BlockPos node = new BlockPos(2, 2, 2);
        var block = ModBlocks.REDSTONE_PULSE_NODE.get();
        t.assertTrue(block.defaultBlockState().getValue(RedstonePulseBlock.POWER) == 15, "Legacy pulse defaults to full power");
        t.setBlock(node, block.defaultBlockState().setValue(RedstonePulseBlock.POWER, 6));
        var state = t.getBlockState(node);
        t.assertTrue(state.getSignal(t.getLevel(), t.absolutePos(node), Direction.EAST) == 6
                && state.getDirectSignal(t.getLevel(), t.absolutePos(node), Direction.EAST) == 6, "Pulse must honor POWER");
        t.runAtTickTime(19, () -> t.assertBlockPresent(block, node));
        t.runAtTickTime(21, () -> {
            t.assertBlockNotPresent(block, node);
            t.succeed();
        });
    }
}
