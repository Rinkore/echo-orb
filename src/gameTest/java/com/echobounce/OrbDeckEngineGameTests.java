package com.echobounce;

import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
import com.echobounce.engine.OrbDeckEngine;
import com.echobounce.engine.OrbRuntimeContext;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OrbDeckEngineGameTests {
    private static final String TEMPLATE = "acceptance_room";

    @GameTest(template = TEMPLATE)
    public static void bounceCounterStartsAtTwoAndStacks(GameTestHelper t) {
        int[] counterSlots = {0, 1, 2};
        for (int copies = 0; copies <= counterSlots.length; copies++) {
            OrbStats stats = board(3, 4, "shockwave");
            for (int i = 0; i < copies; i++) stats.setRuneAt(counterSlots[i], "echo_counter");
            var deck = engine(t, stats);
            int period = 1 + copies;
            for (int bounce = 1; bounce <= period * 2; bounce++) {
                boolean fires = mains(draw(deck, stats, bounce, 1)).equals(List.of("shockwave"));
                t.assertTrue(fires == (bounce % period == 0), "Wrong period for " + copies + " copies at bounce " + bounce);
            }
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void thresholdEchoesPartitionIncomingSpeed(GameTestHelper t) {
        OrbStats fast = board(3, 4, "shockwave", 1, "echo_threshold");
        OrbStats slow = board(3, 4, "shockwave", 1, "echo_low_speed");
        OrbStats both = board(3, 4, "shockwave", 0, "echo_threshold", 2, "echo_low_speed");
        var fastDeck = engine(t, fast);
        var slowDeck = engine(t, slow);
        var bothDeck = engine(t, both);
        for (double speed : new double[]{Math.nextDown(1.0), 1.0, Math.nextUp(1.0)}) {
            t.assertTrue(draw(fastDeck, fast, 1, speed).isEmpty() == (speed < 1), "High threshold excludes only sub-1 speeds");
            t.assertTrue(draw(slowDeck, slow, 1, speed).isEmpty() == (speed >= 1), "Low threshold is strict at speed 1");
            t.assertTrue(draw(bothDeck, both, 1, speed).isEmpty(), "Combining opposing gates must not allow any speed");
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void limitsStackIndependentlyAndCountOnlyPaidCasts(GameTestHelper t) {
        // The support in slot 1 serves both MAINs; the support in slot 3 serves just slot 0.
        OrbStats stats = board(3, 0, "shockwave", 1, "support_use_limit", 2, "glimmer_beacon", 3, "support_use_limit");
        var deck = engine(t, stats);
        stats.setDurability(0);
        CastState failed = draw(deck, stats, 1, 1).get(0);
        t.assertTrue(!stats.consumeDurability(failed.getEffectiveDurabilityCost()), "The first draw should be unable to pay");
        t.assertTrue(!deck.save().contains("MainUses"), "An unpaid draw must not save a debited use");
        stats.setDurability(stats.getMaxDurability());
        deck.setMainCursor(0);
        var casts = draw(deck, stats, 2, 1);
        t.assertTrue(mains(casts).equals(List.of("shockwave")), "Payment failure must leave both uses available");
        pay(t, stats, deck, casts);
        casts = draw(deck, stats, 3, 1);
        t.assertTrue(mains(casts).equals(List.of("glimmer_beacon")), "The shared support grants a separate use to the next MAIN");
        pay(t, stats, deck, casts);
        deck.setMainCursor(1);
        casts = draw(deck, stats, 4, 1);
        t.assertTrue(mains(casts).equals(List.of("shockwave")), "Exhaustion must wrap and draw the next eligible node on the same bounce");
        pay(t, stats, deck, casts);
        t.assertTrue(draw(deck, stats, 5, 1).isEmpty() && deck.getMainCursor() == 1,
                "An exhausted board must scan at most one lap and cast nothing");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void gatedNodesStillConsumeDrawsButNotUses(GameTestHelper t) {
        // Slot 0 starts the multicast. Slot 2 has a speed gate and one limited use.
        OrbStats stats = board(4, 0, "shockwave", 4, "double_cast", 2, "glimmer_beacon", 3, "support_use_limit",
                7, "echo_low_speed", 15, "mechanical_toggle");
        var deck = engine(t, stats);
        var casts = draw(deck, stats, 1, 1);
        t.assertTrue(mains(casts).equals(List.of("shockwave")) && deck.getMainCursor() == 2,
                "A speed gate must retain the old behavior of using one multicast draw");
        pay(t, stats, deck, casts);
        deck.setMainCursor(0);
        casts = draw(deck, stats, 2, 0.99);
        t.assertTrue(mains(casts).equals(List.of("shockwave", "glimmer_beacon")), "A gated attempt did not consume the use");
        pay(t, stats, deck, casts);
        deck.setMainCursor(0);
        casts = draw(deck, stats, 3, 0.99);
        t.assertTrue(mains(casts).equals(List.of("shockwave", "mechanical_toggle")) && deck.getMainCursor() == 0,
                "Exhaustion must continue the multicast chain without drawing any slot twice");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void usageAndPendingEchoPersistForSplitClones(GameTestHelper t) {
        OrbStats stats = board(3, 4, "shockwave", 1, "support_use_limit", 7, "trigger_timer");
        var mother = engine(t, stats);
        var clone = engine(t, stats);
        var context = new OrbRuntimeContext(1, 1, 64, false, 1, 0);
        t.assertTrue(clone.drawBounceBlock(stats, context, true, null).isEmpty(), "Missing mother cannot grant a fresh limited use");
        CastState cast = clone.drawBounceBlock(stats, context, true, mother).get(0);
        t.assertTrue(stats.consumeDurability(cast.getEffectiveDurabilityCost()), "Shared cast should pay");
        clone.commitTriggers(cast, mother);
        t.assertTrue(draw(mother, stats, 2, 1).isEmpty(), "Clone spent the mother's last use");
        t.assertTrue(mother.getPendingTimers().isEmpty() && clone.getPendingTimers().size() == 1,
                "Only use accounting is shared; the already paid timer belongs to the executing clone");

        var reloadedMother = engine(t, stats);
        var reloadedClone = engine(t, stats);
        reloadedMother.load(mother.save());
        reloadedClone.load(clone.save());
        t.assertTrue(reloadedClone.drawBounceBlock(stats, context, true, reloadedMother).isEmpty(), "Reload must preserve exhausted uses");
        t.assertTrue(reloadedClone.getPendingTimers().size() == 1
                        && reloadedClone.getPendingTimers().get(0).state.activeRunes.equals(List.of("shockwave")),
                "A previously paid delayed payload survives and needs no further use");
        var legacy = new CompoundTag();
        legacy.putInt("MainCursor", 0);
        reloadedMother.load(legacy);
        t.assertTrue(mains(draw(reloadedMother, stats, 1, 1)).equals(List.of("shockwave")), "Old saves default to no spent uses");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void crossSlotEchoUsesTargetLimitButSelfRepeatDoesNot(GameTestHelper t) {
        OrbStats stats = board(4, 0, "shockwave", 1, "support_use_limit", 4, "meta_echo_repeat", 14, "meta_alpha", 15, "glimmer_beacon");
        var deck = engine(t, stats);
        var first = draw(deck, stats, 1, 1);
        t.assertTrue(mains(first).equals(List.of("shockwave", "shockwave")), "Self-repeat is part of the one paid dispatch");
        pay(t, stats, deck, first);
        t.assertTrue(mains(draw(deck, stats, 2, 1)).equals(List.of("glimmer_beacon")), "Alpha cannot replay an exhausted other slot");

        deck = engine(t, stats);
        deck.setMainCursor(1);
        var crossSlot = draw(deck, stats, 1, 1);
        t.assertTrue(mains(crossSlot).equals(List.of("glimmer_beacon", "shockwave")), "Alpha still works when its target has a use left");
        pay(t, stats, deck, crossSlot);
        t.assertTrue(mains(draw(deck, stats, 2, 1)).equals(List.of("glimmer_beacon")), "A cross-slot dispatch must spend the target's use");
        t.succeed();
    }

    private static OrbStats board(int size, Object... tiles) {
        OrbStats stats = new OrbStats();
        stats.setGridSize(size);
        for (int i = 0; i < tiles.length; i += 2) stats.setRuneAt((int) tiles[i], (String) tiles[i + 1]);
        return stats;
    }

    private static OrbDeckEngine engine(GameTestHelper t, OrbStats stats) {
        var engine = new OrbDeckEngine();
        engine.initFromStats(stats, t.getLevel().random, false);
        return engine;
    }

    private static List<CastState> draw(OrbDeckEngine deck, OrbStats stats, int bounce, double incomingSpeed) {
        return deck.drawBounceBlock(stats, new OrbRuntimeContext(bounce, incomingSpeed, 64, false, 1, 0), false);
    }

    private static List<String> mains(List<CastState> states) {
        return states.stream().flatMap(state -> state.activeRunes.stream()).toList();
    }

    private static void pay(GameTestHelper t, OrbStats stats, OrbDeckEngine deck, List<CastState> states) {
        for (CastState cast : states) {
            t.assertTrue(stats.consumeDurability(cast.getEffectiveDurabilityCost()), "Test cast should have enough durability to pay");
            deck.commitTriggers(cast);
        }
    }
}
