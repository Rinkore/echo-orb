package com.echobounce;

import com.echobounce.core.OrbStats;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.registry.ModEntities;
import com.echobounce.registry.ModItems;
import com.echobounce.safety.OrbRecoverySavedData;
import com.echobounce.safety.OrbTethers;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OrbRecoveryAuditGameTests {
    private static final String TEMPLATE = "acceptance_room";
    private static final BlockPos START = new BlockPos(3, 2, 3);

    @GameTest(template = TEMPLATE)
    public static void fullCreativeDirectRecoveryConservesOrbAndCargo(GameTestHelper t) {
        var player = new ServerPlayer(t.getLevel().getServer(), t.getLevel(), new GameProfile(UUID.randomUUID(), "recovery-audit"));
        player.setPos(Vec3.atBottomCenterOf(t.absolutePos(START)));
        player.getAbilities().instabuild = true;
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.items.size(); slot++) inventory.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        inventory.setItem(1, new ItemStack(Items.DIAMOND, 62));
        var data = insurance(t);
        for (var mode : List.of(OrbStats.RecoveryMode.TELEPORT, OrbStats.RecoveryMode.RETURN, OrbStats.RecoveryMode.TETHER)) {
            var stats = stats(mode);
            var original = orb(t, player, stats, 5);
            if (mode == OrbStats.RecoveryMode.TETHER) OrbTethers.get(t.getLevel()).launch(t.getLevel(), original.getUUID(), stats);
            var orb = replay(t, agedSnapshot(original));
            // Use a live local ServerPlayer as the flight's owner; no network connection is needed.
            orb.setOwner(player);
            int diamonds = mode == OrbStats.RecoveryMode.TELEPORT ? 3 : 5;
            var drops = new int[2];
            Consumer<EntityJoinLevelEvent> countDrops = event -> {
                if (event.getLevel() != t.getLevel() || !(event.getEntity() instanceof ItemEntity item)
                        || item.distanceToSqr(player) > 4.0) return;
                if (item.getItem().is(Items.DIAMOND)) drops[0] += item.getItem().getCount();
                if (item.getItem().is(ModItems.APPRENTICE_ORB.get())) drops[1] += item.getItem().getCount();
            };
            MinecraftForge.EVENT_BUS.addListener(countDrops);
            try {
                orb.tick();
                if (mode == OrbStats.RecoveryMode.RETURN) orb.tick();
            } finally {
                MinecraftForge.EVENT_BUS.unregister(countDrops);
            }
            t.assertTrue(orb.isRemoved() && data.isFlightSettled(original.getUUID()), mode + " must commit after settlement");
            t.assertTrue(inventory.getItem(1).getCount() == 64 && drops[0] == diamonds
                            && drops[1] == (mode == OrbStats.RecoveryMode.TETHER ? 0 : 1),
                    mode + " must preserve exact cargo and only recover a real orb");
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void rejectedDropInsuresOnlyRejectedStacks(GameTestHelper t) {
        var player = new ServerPlayer(t.getLevel().getServer(), t.getLevel(), new GameProfile(UUID.randomUUID(), "drop-audit"));
        player.setPos(Vec3.atBottomCenterOf(t.absolutePos(START)));
        var snapshot = agedSnapshot(orb(t, player, stats(OrbStats.RecoveryMode.DROP), 5));
        var orb = replay(t, snapshot);
        var acceptedOrbs = new int[1];
        Consumer<EntityJoinLevelEvent> reject = event -> {
            if (event.getLevel() != t.getLevel() || !(event.getEntity() instanceof ItemEntity item)
                    || item.distanceToSqr(orb) > 1e-6) return;
            if (item.getItem().is(Items.DIAMOND)) event.setCanceled(true);
            else if (item.getItem().is(ModItems.APPRENTICE_ORB.get())) acceptedOrbs[0] += item.getItem().getCount();
        };
        MinecraftForge.EVENT_BUS.addListener(reject);
        try {
            orb.tick();
            replay(t, snapshot).tick();
        } finally {
            MinecraftForge.EVENT_BUS.unregister(reject);
        }
        var data = OrbRecoverySavedData.load(insurance(t).save(new CompoundTag()));
        t.assertTrue(orb.isRemoved() && data.isFlightSettled(orb.getUUID()) && acceptedOrbs[0] == 1,
                "The world-delivered orb must not enter the mailbox or replay from an old snapshot");
        data.restoreToPlayer(player);
        t.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 5
                        && player.getInventory().countItem(ModItems.APPRENTICE_ORB.get()) == 0,
                "Only the rejected cargo must survive a mailbox round trip");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void ownerlessSourceRetainsPartialRemainderAcrossReload(GameTestHelper t) {
        t.setBlock(START, Blocks.DISPENSER);
        var pos = t.absolutePos(START);
        var source = (DispenserBlockEntity) t.getLevel().getBlockEntity(pos);
        for (int slot = 0; slot < source.getContainerSize(); slot++) source.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        source.setItem(0, new ItemStack(Items.DIAMOND, 62));
        var stats = stats(OrbStats.RecoveryMode.TELEPORT);
        var p = Vec3.atCenterOf(pos).add(0, 1, 0);
        var original = new EchoBounceOrbEntity(t.getLevel(), p.x, p.y, p.z, pos, item(stats), stats);
        original.addCarriedItem(new ItemStack(Items.DIAMOND, 5));
        var snapshot = agedSnapshot(original);
        var orb = replay(t, snapshot);
        Consumer<EntityJoinLevelEvent> reject = event -> {
            if (event.getLevel() == t.getLevel() && event.getEntity() instanceof ItemEntity item
                    && item.position().distanceToSqr(Vec3.atCenterOf(pos)) < 1e-6) event.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(reject);
        try {
            t.assertTrue(t.getLevel().addFreshEntity(orb), "Ownerless projectile must be tracked in the level");
            orb.tick();
            var pending = orb.saveWithoutId(new CompoundTag()).getList("PendingRecoveryItems", Tag.TAG_COMPOUND);
            t.assertTrue(!orb.isRemoved() && !insurance(t).isFlightSettled(orb.getUUID()) && source.getItem(0).getCount() == 64
                            && count(pending, Items.DIAMOND) == 3 && count(pending, ModItems.APPRENTICE_ORB.get()) == 1,
                    "Keep the ownerless entity and only the remainder after a partial container insertion");
            orb.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(reject);
        }
        source.setItem(1, ItemStack.EMPTY);
        source.setItem(2, ItemStack.EMPTY);
        // Simulate an older chunk snapshot, before the earlier successful partial insertion.
        var reloaded = replay(t, snapshot);
        t.assertTrue(t.getLevel().addFreshEntity(reloaded), "Ownerless projectile must be reloadable");
        reloaded.tick();
        t.assertTrue(reloaded.isRemoved() && insurance(t).isFlightSettled(reloaded.getUUID())
                        && source.countItem(Items.DIAMOND) == 67 && source.countItem(ModItems.APPRENTICE_ORB.get()) == 1,
                "Retry must insert only the journaled remainder, without duplicating the two delivered diamonds");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void selfDestructEjectsNonRuneCargoAwayFromLava(GameTestHelper t) {
        var player = new ServerPlayer(t.getLevel().getServer(), t.getLevel(), new GameProfile(UUID.randomUUID(), "destroy-audit"));
        var stats = stats(OrbStats.RecoveryMode.DESTROY);
        stats.setDurability(251);
        stats.setRuneAt(0, "mod_recovery_destroy");
        stats.setRuneAt(1, "mod_backpack_storage");
        ItemStack child = new ItemStack(ModItems.CONSUMABLE_ORB.get());
        var childStats = new OrbStats();
        childStats.setGridSize(2);
        childStats.setDurability(92);
        childStats.setRuneAt(0, "shockwave");
        childStats.saveToItemStack(child);
        stats.setNestedOrbAt(2, child);
        stats.setStoredItemAt(3, new ItemStack(Items.GOLD_INGOT, 7));

        t.setBlock(START.below(), Blocks.STONE);
        for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            t.setBlock(START.relative(direction), Blocks.STONE);
        }
        t.setBlock(START.above(), Blocks.AIR);
        t.setBlock(START, Blocks.LAVA);
        var center = Vec3.atCenterOf(t.absolutePos(START));
        var original = orb(t, player, stats, 5);
        original.setPos(center);
        original.addCarriedItem(new ItemStack(ModItems.RUNE_ITEMS.get("shockwave").get()));
        original.addCarriedItem(new ItemStack(ModItems.BLANK_RUNE.get()));
        var snapshot = agedSnapshot(original);
        var drops = new ListTag();
        Consumer<EntityJoinLevelEvent> record = event -> {
            if (event.getLevel() != t.getLevel() || !(event.getEntity() instanceof ItemEntity item)
                    || item.position().distanceToSqr(center) > 9) return;
            t.assertTrue(t.getLevel().getBlockState(item.blockPosition()).isAir(), "Drops must not appear inside lava or a block");
            drops.add(item.getItem().save(new CompoundTag()));
        };
        MinecraftForge.EVENT_BUS.addListener(record);
        try {
            var orb = replay(t, snapshot);
            orb.tick();
            t.assertTrue(orb.isRemoved() && insurance(t).isFlightSettled(orb.getUUID()), "Self-destruct must settle the flight");
            replay(t, snapshot).tick();
        } finally {
            MinecraftForge.EVENT_BUS.unregister(record);
        }
        t.assertTrue(drops.size() == 4 && count(drops, Items.GOLD_INGOT) == 7 && count(drops, Items.DIAMOND) == 5
                        && count(drops, Items.AMETHYST_SHARD) == 2 && count(drops, child.getItem()) == 1,
                "Eject backpack items, carried loot, nested orb and shards exactly once; do not drop the host or loose runes");
        t.assertTrue(drops.stream().map(tag -> ItemStack.of((CompoundTag) tag))
                        .anyMatch(stack -> ItemStack.isSameItemSameTags(stack, child)), "Nested orb must keep its program and durability");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void selfDestructInterruptedFlightInsuresBackpackCargo(GameTestHelper t) {
        var player = new ServerPlayer(t.getLevel().getServer(), t.getLevel(), new GameProfile(UUID.randomUUID(), "destroy-insurance"));
        var stats = stats(OrbStats.RecoveryMode.DESTROY);
        stats.setRuneAt(0, "mod_recovery_destroy");
        stats.setNestedOrbAt(1, new ItemStack(ModItems.CONSUMABLE_ORB.get()));
        stats.setStoredItemAt(2, new ItemStack(Items.IRON_INGOT, 3));
        var orb = orb(t, player, stats, 0);
        orb.setRemoved(Entity.RemovalReason.CHANGED_DIMENSION);
        var data = OrbRecoverySavedData.load(insurance(t).save(new CompoundTag()));
        data.restoreToPlayer(player);
        var inv = player.getInventory();
        t.assertTrue(data.isFlightSettled(orb.getUUID()) && inv.countItem(ModItems.CONSUMABLE_ORB.get()) == 1
                        && inv.countItem(Items.IRON_INGOT) == 3 && inv.countItem(ModItems.APPRENTICE_ORB.get()) == 0
                        && inv.countItem(Items.AMETHYST_SHARD) == 0,
                "Interrupted self-destruct must insure non-rune cargo without restoring the host or granting shards");
        t.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 60, batch = "self_destruct")
    public static void selfDestructSourceInsuranceFindsSafeDrop(GameTestHelper t) {
        // Simulate a missing dispenser whose former location is now lava.
        t.setBlock(START.below(), Blocks.STONE);
        for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            t.setBlock(START.relative(direction), Blocks.STONE);
        }
        t.setBlock(START.above(), Blocks.AIR);
        t.setBlock(START, Blocks.LAVA);
        var pos = t.absolutePos(START);
        var stats = stats(OrbStats.RecoveryMode.DESTROY);
        var cargo = new ItemStack(Items.EMERALD, 6);
        cargo.getOrCreateTag().putUUID("RecoveryTestId", UUID.randomUUID());
        stats.setStoredItemAt(0, cargo);
        var p = Vec3.atCenterOf(pos);
        var orb = new EchoBounceOrbEntity(t.getLevel(), p.x, p.y, p.z, pos, item(stats), stats);
        orb.setRemoved(Entity.RemovalReason.CHANGED_DIMENSION);
        var saved = insurance(t).save(new CompoundTag());
        t.assertTrue(saved.getList("Sources", Tag.TAG_COMPOUND).stream().map(tag -> (CompoundTag) tag)
                        .anyMatch(entry -> entry.getBoolean("SafeDrop") && NbtUtils.readBlockPos(entry.getCompound("Position")).equals(pos)),
                "Persist the safe drop policy with the stored dispenser cargo");
        t.succeedWhen(() -> {
            var drops = t.getLevel().getEntitiesOfClass(ItemEntity.class,
                    new net.minecraft.world.phys.AABB(pos).inflate(3),
                    entity -> ItemStack.isSameItemSameTags(entity.getItem(), cargo));
            t.assertTrue(drops.size() == 1 && drops.get(0).getItem().getCount() == 6
                            && t.getLevel().isEmptyBlock(drops.get(0).blockPosition()),
                    "Insured dispenser cargo must drop away from the lava, without duplication");
        });
    }

    @GameTest(template = TEMPLATE)
    public static void assetlessConsumptionCreatesNoReceipt(GameTestHelper t) {
        var player = new ServerPlayer(t.getLevel().getServer(), t.getLevel(), new GameProfile(UUID.randomUUID(), "receipt-audit"));
        for (int generation = 0; generation <= 1; generation++) {
            var snapshot = agedSnapshot(orb(t, player, stats(OrbStats.RecoveryMode.NONE), 0));
            if (generation > 0) snapshot.remove("SourceStack");
            snapshot.putInt("SplitGeneration", generation);
            var orb = replay(t, snapshot);
            orb.tick();
            t.assertTrue(orb.isRemoved() && !insurance(t).isFlightSettled(orb.getUUID()),
                    "An empty NONE or split flight must not retain a receipt");
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void receiptExpiryDoesNotErasePendingAssets(GameTestHelper t) {
        UUID legacy = UUID.randomUUID(), expired = UUID.randomUUID(), active = UUID.randomUUID(), partial = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        var oldTag = new CompoundTag();
        var oldList = new ListTag();
        oldList.add(NbtUtils.createUUID(legacy));
        oldTag.put("SettledFlights", oldList);
        AtomicLong time = new AtomicLong(42);
        var data = OrbRecoverySavedData.load(oldTag, time::get);
        data.storeForPlayer(playerId, expired, List.of(new ItemStack(Items.DIAMOND, 5)));
        data.recordPartialDelivery(partial, List.of(new ItemStack(Items.GOLD_INGOT, 3)));
        t.assertTrue(data.isFlightSettled(legacy) && !data.claimFlight(expired), "Legacy receipt and new receipt must prevent replay");
        time.addAndGet(OrbRecoverySavedData.RECEIPT_RETENTION_TICKS - 1);
        data.claimFlight(active);
        t.assertTrue(OrbRecoverySavedData.load(data.save(new CompoundTag()), time::get).isFlightSettled(expired),
                "A recent timestamped receipt must survive serialization");
        time.incrementAndGet();
        var reloaded = OrbRecoverySavedData.load(data.save(new CompoundTag()), time::get);
        t.assertTrue(!reloaded.isFlightSettled(legacy) && !reloaded.isFlightSettled(expired) && reloaded.isFlightSettled(active)
                        && reloaded.hasPartialDelivery(partial) && reloaded.latestRecoveryBatch(partial, List.of()).get(0).getCount() == 3,
                "Prune completed receipts only, never an in-progress transaction");
        var player = new ServerPlayer(t.getLevel().getServer(), t.getLevel(), new GameProfile(playerId, "expiry-audit"));
        reloaded.restoreToPlayer(player);
        t.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 5, "The pending mailbox survives receipt expiry");
        t.succeed();
    }

    private static OrbRecoverySavedData insurance(GameTestHelper t) {
        return OrbRecoverySavedData.get(t.getLevel().getServer());
    }

    private static OrbStats stats(OrbStats.RecoveryMode mode) {
        var stats = new OrbStats();
        stats.setRecoveryMode(mode);
        return stats;
    }

    private static ItemStack item(OrbStats stats) {
        var stack = new ItemStack(ModItems.APPRENTICE_ORB.get());
        stats.saveToItemStack(stack);
        return stack;
    }

    private static EchoBounceOrbEntity orb(GameTestHelper t, ServerPlayer owner, OrbStats stats, int cargo) {
        var orb = new EchoBounceOrbEntity(t.getLevel(), owner, item(stats), stats);
        orb.addCarriedItem(new ItemStack(Items.DIAMOND, cargo));
        return orb;
    }

    private static CompoundTag agedSnapshot(EchoBounceOrbEntity orb) {
        CompoundTag nbt = orb.saveWithoutId(new CompoundTag());
        nbt.putInt("FlightAge", 1000);
        return nbt;
    }

    private static EchoBounceOrbEntity replay(GameTestHelper t, CompoundTag snapshot) {
        var orb = new EchoBounceOrbEntity(ModEntities.ECHO_BOUNCE_ORB.get(), t.getLevel());
        orb.load(snapshot.copy());
        return orb;
    }

    private static int count(ListTag list, Item item) {
        int count = 0;
        for (Tag tag : list) {
            ItemStack stack = ItemStack.of((CompoundTag) tag);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }
}
