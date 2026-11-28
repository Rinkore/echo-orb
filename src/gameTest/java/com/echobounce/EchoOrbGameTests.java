package com.echobounce;

import com.echobounce.block.RedstonePulseBlock;
import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
import com.echobounce.engine.GridTopologyAnalyzer;
import com.echobounce.engine.OrbDeckEngine;
import com.echobounce.engine.OrbRuntimeContext;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.registry.ModBlocks;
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
        t.assertTrue(ownedTabs == 1 && com.echobounce.registry.ModCreativeTabs.MAIN_TAB.get().hasSearchBar(),
                "Echo Orb must register only one searchable creative tab");
        for (var rune : RuneRegistry.getAll()) {
            var stack = new ItemStack(ModItems.RUNE_ITEMS.get(rune.id()).get());
            var role = net.minecraft.tags.ItemTags.create(com.echobounce.registry.ModCreativeTabs.categoryTag(rune.category()));
            var school = net.minecraft.tags.ItemTags.create(com.echobounce.registry.ModCreativeTabs.schoolTag(null, rune.subcategory()));
            var scoped = net.minecraft.tags.ItemTags.create(com.echobounce.registry.ModCreativeTabs.schoolTag(rune.category(), rune.subcategory()));
            boolean visible = RuneRegistry.isEnabled(rune.id());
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
                1, "support_dir_left", 2, "support_insulator");
        var topology = GridTopologyAnalyzer.analyze(4, stats.getRunes(), i -> false);
        var main = topology.nodes().get(0);
        t.assertTrue(main.supports().equals(List.of("support_dir_left", "power_amp")), "Cycle must collect each support once");
        t.assertTrue(main.echoes().isEmpty() && main.edges().stream().filter(e -> e.type() == GridTopologyAnalyzer.LinkType.RELAY).count() == 4,
                "Relay tree must be cycle-free and disabled Echo must be absent");
        t.assertTrue(main.edges().stream().noneMatch(e -> e.fromSlot() == 2 || e.fromSlot() == 4), "Only valid cells may link");
        t.assertTrue(RuneRegistry.exists("material_sensor") && !RuneRegistry.getRuneIdsByTierRange(1,4).contains("material_sensor"), "Legacy ID must exist but stay out of loot");
        CompoundTag tag = stats.save();
        ListTag innate = new ListTag();
        innate.add(StringTag.valueOf("mechanical_toggle"));
        tag.put("AlwaysCast", innate);
        stats.load(tag);
        CastState cast = engine(t, stats).drawBounceBlock(stats, new OrbRuntimeContext(1, 1, 64, false, 1, 0), false).immediateCast();
        t.assertTrue(cast.activeRunes.equals(List.of("shockwave")) && cast.getEffectiveDurabilityCost() == 4, "Legacy innate rune must be ignored");
        t.assertTrue(!stats.save().contains("AlwaysCast"), "Resaving must omit the obsolete tag");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void gatesSkipAndOverload(GameTestHelper t) {
        OrbStats gated = board(3, 4, "shockwave", 0, "echo_counter", 2, "echo_counter", 6, "echo_threshold");
        OrbDeckEngine deck = engine(t, gated);
        for (int bounce = 1; bounce <= 8; bounce++) {
            var state = deck.drawBounceBlock(gated, new OrbRuntimeContext(bounce, bounce == 4 ? 0.99 : 1.0, 64, false, 1, 0), false).immediateCast();
            t.assertTrue(state.getEffectiveDurabilityCost() == (bounce == 8 ? 2 : 0), "Gates must not charge a skipped MAIN");
        }

        OrbStats stats = board(4, 0, "shockwave", 1, "double_cast", 4, "echo_cond_skip", 5, "support_overload_core",
                3, "redstone_signal_sampler", 6, "support_dir_up", 15, "glimmer_beacon", 8, "power_amp");
        // 4x4 row-major nodes 0, 3, and 15. Conditional skip applies after both draws.
        deck = engine(t, stats);
        var state = deck.drawBounceBlock(stats, new OrbRuntimeContext(1, 1, 64, false, 1, 12), false).immediateCast();
        t.assertTrue(state.activeRunes.equals(List.of("shockwave", "redstone_signal_sampler")) && deck.getMainCursor() == 0,
                "Conditional skip must advance after the multicast draw");
        t.assertTrue(state.participatingRunes == 5 && state.flatExtraCost == 100 && state.getEffectiveDurabilityCost() == 107,
                "Overload must scale the base cost before the fixed surcharge");
        t.assertTrue(state.powerMultiplier == 2.0f && state.radiusMultiplier == 1.8f, "Core bonuses must reach the cast");
        var flatOnly = new CastState();
        flatOnly.flatExtraCost = 100;
        t.assertTrue(flatOnly.getEffectiveDurabilityCost() == 100, "Flat costs must survive a zero base cost");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void multicastChainsWithoutReusingSlots(GameTestHelper t) {
        var context = new OrbRuntimeContext(1, 1, 64, false, 1, 0);
        // Slot 2 is shared by the first two MAINs. Slot 9 is linked only to the second.
        OrbStats stats = board(5, 1, "shockwave", 2, "double_cast", 3, "glimmer_beacon",
                9, "double_cast", 20, "redstone_signal_sampler", 24, "mechanical_toggle");
        var deck = engine(t, stats);
        var cast = deck.drawBounceBlock(stats, context, false).immediateCast();
        t.assertTrue(cast.activeRunes.equals(List.of("shockwave", "glimmer_beacon", "redstone_signal_sampler")),
                "A distinct multicast rune on an extra MAIN must extend the chain, without reusing the shared rune");
        t.assertTrue(cast.participatingRunes == 5 && cast.rawDurabilityCost == 6 && deck.getMainCursor() == 3,
                "Only the three executed MAINs and two distinct multicast slots should be charged");
        var next = deck.drawBounceBlock(stats, context, false).immediateCast();
        t.assertTrue(next.activeRunes.equals(List.of("mechanical_toggle")) && deck.getMainCursor() == 0,
                "The next bounce must resume at the first MAIN not drawn");

        for (String id : List.of("double_cast", "triple_cast", "quad_cast")) {
            OrbStats single = board(4, 0, "shockwave", 1, id, 2, "glimmer_beacon",
                    12, "redstone_signal_sampler", 15, "mechanical_toggle");
            var singleCast = engine(t, single).drawBounceBlock(single, context, false).immediateCast();
            int wanted = 1 + RuneRegistry.get(id).extraDraws();
            t.assertTrue(singleCast.activeRunes.size() == wanted && singleCast.participatingRunes == wanted + 1,
                    "Each multicast tier should open its advertised draws exactly once per slot: " + id);
        }

        OrbStats wrap = board(4, 0, "shockwave", 1, "double_cast", 4, "double_cast",
                8, "glimmer_beacon", 12, "redstone_signal_sampler");
        deck = engine(t, wrap);
        deck.setMainCursor(2);
        var wrapped = deck.drawBounceBlock(wrap, context, false).immediateCast();
        t.assertTrue(wrapped.activeRunes.equals(List.of("redstone_signal_sampler")), "Unlinked multicast must not affect the current MAIN");
        wrapped = deck.drawBounceBlock(wrap, context, false).immediateCast();
        t.assertTrue(wrapped.activeRunes.equals(List.of("shockwave", "glimmer_beacon", "redstone_signal_sampler"))
                        && wrapped.participatingRunes == 5 && deck.getMainCursor() == 0,
                "Separate copies can stack, but a bounce may visit each MAIN only once");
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
                } else {
                    t.assertTrue(items.stream().noneMatch(item -> item.getItem().getItem() instanceof EchoBounceOrbItem),
                            "Non-recoverable modes must not drop nested orbs");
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
        var stats = board(3, 0, "excavate_3x3", 1, "trigger_timer", 8, "mod_ore_filter");
        var deck = engine(t, stats);
        var draw = deck.drawBounceBlock(stats, new OrbRuntimeContext(1, 1, 64, false, 1, 0), false);
        deck.commitTriggers(draw);
        var payload = CastState.load(deck.getPendingTimers().get(0).state.save());
        BlockPos hit = t.absolutePos(pos);
        var orb = new EchoBounceOrbEntity(t.getLevel(), hit.getX(), hit.getY(), hit.getZ(), hit, ItemStack.EMPTY, stats);
        RuneExecutor.execute(orb, payload, Vec3.atCenterOf(hit), hit, Direction.UP);
        t.assertBlockPresent(Blocks.STONE, pos);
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
