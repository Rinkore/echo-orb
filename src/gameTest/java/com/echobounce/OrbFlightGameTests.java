package com.echobounce;

import com.echobounce.config.EchoOrbConfig;
import com.echobounce.core.OrbStats;
import com.echobounce.engine.CastState;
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
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OrbFlightGameTests {
    private static final String TEMPLATE = "acceptance_room";
    private static final BlockPos START = new BlockPos(3, 2, 3);

    private static class TestPlayer extends ServerPlayer {
        int notices;

        TestPlayer(GameTestHelper t) {
            super(t.getLevel().getServer(), t.getLevel(), new GameProfile(UUID.randomUUID(), "orb-test"));
            setPos(Vec3.atBottomCenterOf(t.absolutePos(START)));
        }

        @Override
        public void sendSystemMessage(Component message) {
            notices++;
        }
    }

    private static class ProbeOrb extends EchoBounceOrbEntity {
        int casts;

        ProbeOrb(GameTestHelper t) {
            super(ModEntities.ECHO_BOUNCE_ORB.get(), t.getLevel());
        }

        ProbeOrb(GameTestHelper t, TestPlayer owner, OrbStats stats) {
            super(t.getLevel(), owner, item(stats), stats);
        }

        @Override
        protected void executeCastState(CastState cast, Vec3 pos, BlockPos block, net.minecraft.core.Direction face) {
            casts++;
            super.executeCastState(cast, pos, block, face);
        }

        void fallIntoVoid() { onBelowWorld(); }

        void tryNested(ItemStack stack) {
            CastState cast = new CastState();
            cast.nestedOrbs.add(new CastState.NestedOrbEntry(0, stack));
            executeCastState(cast, position(), blockPosition(), net.minecraft.core.Direction.UP);
        }
    }

    private static ItemStack item(OrbStats stats) {
        ItemStack stack = new ItemStack(ModItems.APPRENTICE_ORB.get());
        stats.saveToItemStack(stack);
        return stack;
    }

    private static CompoundTag snapshot(EchoBounceOrbEntity orb) {
        return orb.saveWithoutId(new CompoundTag());
    }

    private static OrbRecoverySavedData insurance(GameTestHelper t) {
        return OrbRecoverySavedData.get(t.getLevel().getServer());
    }

    private static ListTag mailbox(GameTestHelper t, UUID player) {
        for (Tag value : insurance(t).save(new CompoundTag()).getList("Players", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            if (player.equals(entry.getUUID("Player"))) return entry.getList("Items", Tag.TAG_COMPOUND);
        }
        return new ListTag();
    }

    @GameTest(template = TEMPLATE)
    public static void rawChunkUnloadCountsAndDoesNotInsure(GameTestHelper t) {
        TestPlayer owner = new TestPlayer(t);
        OrbStats stats = new OrbStats();
        stats.setRecoveryMode(OrbStats.RecoveryMode.TETHER);
        ProbeOrb orb = new ProbeOrb(t, owner, stats);
        var tethers = OrbTethers.get(t.getLevel());
        tethers.launch(t.getLevel(), orb.getUUID(), stats);
        t.assertTrue(t.getLevel().addFreshEntity(orb), "Tether projectile must spawn");
        t.assertTrue(OrbRecoverySavedData.getActiveOrbCount(owner.getUUID()) == 1, "Launch must increment owner count");
        CompoundTag saved = snapshot(orb);
        orb.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        t.assertTrue(OrbRecoverySavedData.getActiveOrbCount(owner.getUUID()) == 0, "Direct chunk unload must decrement count");
        t.assertTrue(mailbox(t, owner.getUUID()).isEmpty() && !insurance(t).isFlightSettled(saved.getUUID("FlightUuid"))
                        && tethers.isFlying(t.getLevel(), orb.getUUID()), "Chunk unload must not settle or unlock the tether");
        ProbeOrb reloaded = new ProbeOrb(t);
        reloaded.load(saved);
        t.assertTrue(t.getLevel().addFreshEntity(reloaded), "The saved flight must be re-addable");
        t.assertTrue(OrbRecoverySavedData.getActiveOrbCount(owner.getUUID()) == 1, "An offline owner still counts on chunk reload");
        reloaded.addCarriedItem(new ItemStack(Items.DIAMOND));
        reloaded.setRemoved(Entity.RemovalReason.CHANGED_DIMENSION);
        t.assertTrue(!tethers.isFlying(t.getLevel(), orb.getUUID()) && mailbox(t, owner.getUUID()).size() == 1,
                "Cross-dimension TETHER must unlock the original and insure only its cargo");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void voidInsuranceDoesNotReplayDeathrattleOrDuplicate(GameTestHelper t) {
        TestPlayer owner = new TestPlayer(t);
        OrbStats stats = new OrbStats();
        stats.setRecoveryMode(OrbStats.RecoveryMode.DROP);
        ProbeOrb initial = new ProbeOrb(t, owner, stats);
        initial.addCarriedItem(new ItemStack(Items.DIAMOND, 3));
        CompoundTag saved = snapshot(initial);
        ListTag deathrattles = new ListTag();
        CastState payload = new CastState();
        payload.activeRunes.add("glimmer_beacon");
        deathrattles.add(payload.save());
        saved.getCompound("DeckEngine").put("Deathrattles", deathrattles);
        for (int i = 0; i < 2; i++) {
            ProbeOrb orb = new ProbeOrb(t);
            orb.load(saved);
            orb.fallIntoVoid();
            t.assertTrue(orb.isRemoved() && orb.casts == 0, "Void insurance must bypass deathrattles");
        }
        ListTag mail = mailbox(t, owner.getUUID());
        t.assertTrue(mail.size() == 2 && ItemStack.of(mail.getCompound(0)).is(ModItems.APPRENTICE_ORB.get())
                        && ItemStack.of(mail.getCompound(1)).getCount() == 3, "One orb and all cargo must be insured exactly once");
        t.assertTrue(OrbRecoverySavedData.load(insurance(t).save(new CompoundTag())).isFlightSettled(saved.getUUID("FlightUuid")),
                "Insurance receipt must survive SavedData restart");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void offlineTeleportAndFullMailboxLogin(GameTestHelper t) {
        TestPlayer owner = new TestPlayer(t);
        OrbStats stats = new OrbStats();
        stats.setRecoveryMode(OrbStats.RecoveryMode.TELEPORT);
        ProbeOrb initial = new ProbeOrb(t, owner, stats);
        initial.addCarriedItem(new ItemStack(Items.DIAMOND, 5));
        CompoundTag saved = snapshot(initial);
        saved.remove("Owner"); // Force recovery to use the mod's persisted UUID, not Projectile's owner NBT.
        saved.putInt("FlightAge", 1000);
        ProbeOrb reloaded = new ProbeOrb(t);
        reloaded.load(saved);
        t.assertTrue(reloaded.getOwner() == null && owner.getUUID().equals(reloaded.getOwnerUuid()), "Owner is offline but UUID is known");
        reloaded.tick();
        t.assertTrue(reloaded.isRemoved() && mailbox(t, owner.getUUID()).size() == 2, "TELEPORT must store before discarding");

        var inventory = owner.getInventory();
        for (int i = 0; i < inventory.items.size(); i++) inventory.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        owner.getAbilities().instabuild = true;
        OrbRecoverySavedData.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(owner));
        t.assertTrue(mailbox(t, owner.getUUID()).size() == 2 && owner.notices == 1, "Full login must keep both stacks and notify once, even in creative");
        inventory.setItem(0, ItemStack.EMPTY);
        inventory.setItem(1, new ItemStack(Items.DIAMOND, 62));
        OrbRecoverySavedData.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(owner));
        t.assertTrue(inventory.getItem(0).is(ModItems.APPRENTICE_ORB.get()) && inventory.getItem(1).getCount() == 64
                        && ItemStack.of(mailbox(t, owner.getUUID()).getCompound(0)).getCount() == 3,
                "Login must keep the exact undelivered remainder");
        inventory.setItem(2, ItemStack.EMPTY);
        OrbRecoverySavedData.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(owner));
        t.assertTrue(inventory.getItem(2).getCount() == 3 && mailbox(t, owner.getUUID()).isEmpty(), "Remaining cargo must arrive when space opens");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void passIgnoresFlowingWaterAndLava(GameTestHelper t) {
        for (var block : new LiquidBlock[]{(LiquidBlock) Blocks.WATER, (LiquidBlock) Blocks.LAVA}) {
            t.setBlock(START.east(), Blocks.AIR);
            t.setBlock(START, block.defaultBlockState().setValue(LiquidBlock.LEVEL, 1));
            t.setBlock(START.east(), block.defaultBlockState().setValue(LiquidBlock.LEVEL, 6));
            Vec3 start = Vec3.atBottomCenterOf(t.absolutePos(START)).add(0, 0.05, 0);
            OrbStats stats = new OrbStats();
            stats.setRuneAt(0, "mod_fluid_pass");
            stats = com.echobounce.engine.OrbDeckEngine.computeEffectiveStats(stats);
            var orb = new EchoBounceOrbEntity(t.getLevel(), start.x, start.y, start.z, t.absolutePos(START), ItemStack.EMPTY, stats);
            Vec3 motion = new Vec3(0, 0, 0.2);
            orb.setDeltaMovement(motion);
            orb.tick();
            Vec3 expected = motion.add(0, -stats.getGravity(), 0);
            t.assertTrue(orb.isInWater() || orb.isInLava(), "Orb must actually be submerged in " + block
                    + ": " + t.getLevel().getFluidState(t.absolutePos(START)));
            t.assertTrue(orb.getDeltaMovement().distanceTo(expected) < 1e-6,
                    "PASS must ignore current and extra liquid drag for " + block + ": " + orb.getDeltaMovement());
            orb.discard();
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void flightRuntimePersistsAndBaseSizeIsFixed(GameTestHelper t) {
        OrbStats stats = new OrbStats();
        stats.setHitboxSize(1.4f);
        var reloadedStats = new OrbStats();
        reloadedStats.load(stats.save());
        t.assertTrue(reloadedStats.getHitboxSize() == 1.4f, "Setter and NBT must share hitbox limits");
        ProbeOrb orb = new ProbeOrb(t, new TestPlayer(t), stats);
        t.assertTrue(orb.getHitboxSize() == OrbStats.BASE_HITBOX_SIZE, "Legacy item size cannot change normal flight size");
        CompoundTag saved = snapshot(orb);
        saved.putInt("SplitGeneration", 1);
        saved.putFloat("HitboxSize", OrbStats.BASE_HITBOX_SIZE * 0.8f);
        saved.putInt("HoverTicksRemaining", 14);
        CompoundTag velocity = new CompoundTag();
        velocity.putDouble("X", 0.42);
        velocity.putDouble("Y", -0.05);
        velocity.putDouble("Z", 0.6);
        saved.put("SavedHoverVelocity", velocity);
        saved.putInt("PhaseThroughTicks", 7);
        saved.putBoolean("HomingActive", true);
        saved.putBoolean("OwnerHomingActive", true);
        saved.putBoolean("TrackMotherActive", true);
        saved.putLong("LastBounceTick", 12345678L);
        saved.putInt("LastSampledSignal", 13);
        saved.putIntArray("LaunchedNestedSlots", new int[]{1, 2});
        ListTag children = new ListTag();
        children.add(NbtUtils.createUUID(UUID.randomUUID()));
        children.add(NbtUtils.createUUID(UUID.randomUUID()));
        saved.put("ChildOrbUuids", children);
        ProbeOrb reloaded = new ProbeOrb(t);
        reloaded.load(saved);
        CompoundTag roundTrip = snapshot(reloaded);
        for (String key : new String[]{"OwnerUuid", "FlightUuid", "HitboxSize", "HoverTicksRemaining", "SavedHoverVelocity",
                "PhaseThroughTicks", "HomingActive", "OwnerHomingActive", "TrackMotherActive", "LastBounceTick",
                "LastSampledSignal", "LaunchedNestedSlots", "ChildOrbUuids"}) {
            t.assertTrue(saved.get(key).equals(roundTrip.get(key)), "Runtime NBT must preserve " + key);
        }
        t.assertTrue(reloaded.isVisualHovering() && reloaded.getHitboxSize() == OrbStats.BASE_HITBOX_SIZE * 0.8f,
                "Restored hover and split size must immediately apply");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void entityReboundStopsBeforeWall(GameTestHelper t) {
        t.setBlock(START.east(2), Blocks.STONE);
        var pig = t.spawnWithNoFreeWill(EntityType.PIG, START.east());
        Vec3 start = Vec3.atBottomCenterOf(t.absolutePos(START)).add(0, 0.4, 0);
        pig.setPos(start.x + 1, start.y - 0.4, start.z);
        OrbStats stats = new OrbStats();
        stats.setRuneAt(0, "glimmer_beacon");
        stats.setMaxBounces(4);
        var orb = new EchoBounceOrbEntity(t.getLevel(), start.x, start.y, start.z, t.absolutePos(START), item(stats), stats);
        orb.setDeltaMovement(2.4, 0, 0);
        orb.tick();
        t.assertTrue(orb.getDeltaMovement().x < 0 && orb.getX() > start.x && orb.getX() < pig.getX()
                        && snapshot(orb).getInt("BounceCount") == 0 && stats.getDurability() == stats.getMaxDurability(),
                "Entity rebound must truncate motion without touching the wall or casting a block payload");
        pig.discard();
        orb.discard();
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void nestedQuotaAndFailedSpawnKeepBudgetAndTemplate(GameTestHelper t) {
        TestPlayer owner = new TestPlayer(t);
        OrbStats stats = new OrbStats();
        stats.setMaxBounces(4);
        var child = new ItemStack(ModItems.CONSUMABLE_ORB.get());
        stats.setNestedOrbAt(0, child);
        ProbeOrb mother = new ProbeOrb(t, owner, stats);
        t.assertTrue(t.getLevel().addFreshEntity(mother), "Mother must spawn");
        int oldLimit = EchoOrbConfig.MAX_ACTIVE_ORBS_PER_PLAYER.get();
        java.util.function.Consumer<EntityJoinLevelEvent> reject = event -> {
            if (event.getLevel() == t.getLevel() && event.getEntity() instanceof EchoBounceOrbEntity orb
                    && orb != mother && owner.getUUID().equals(orb.getOwnerUuid())) event.setCanceled(true);
        };
        try {
            EchoOrbConfig.MAX_ACTIVE_ORBS_PER_PLAYER.set(1);
            mother.tryNested(child);
            assertNestedBudget(t, mother, 0);
            EchoOrbConfig.MAX_ACTIVE_ORBS_PER_PLAYER.set(2);
            MinecraftForge.EVENT_BUS.addListener(reject);
            try {
                mother.tryNested(child);
                assertNestedBudget(t, mother, 0);
            } finally {
                MinecraftForge.EVENT_BUS.unregister(reject);
            }
            mother.tryNested(child);
            assertNestedBudget(t, mother, 1);
            t.assertTrue(OrbRecoverySavedData.getActiveOrbCount(owner.getUUID()) == 2, "Successful spawn must consume one quota");
        } finally {
            EchoOrbConfig.MAX_ACTIVE_ORBS_PER_PLAYER.set(oldLimit);
            t.getLevel().getEntitiesOfClass(EchoBounceOrbEntity.class, new AABB(mother.blockPosition()).inflate(4),
                    orb -> owner.getUUID().equals(orb.getOwnerUuid())).forEach(Entity::discard);
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void selfDestructDoesNotDuplicateLaunchedNestedOrb(GameTestHelper t) {
        TestPlayer owner = new TestPlayer(t);
        OrbStats stats = new OrbStats();
        stats.setRecoveryMode(OrbStats.RecoveryMode.DESTROY);
        stats.setMaxBounces(4);
        var child = new ItemStack(ModItems.CONSUMABLE_ORB.get());
        stats.setNestedOrbAt(0, child);
        stats.setNestedOrbAt(1, child);
        t.setBlock(START.below(), Blocks.STONE);
        ProbeOrb mother = new ProbeOrb(t, owner, stats);
        mother.setPos(Vec3.atCenterOf(t.absolutePos(START)));
        t.assertTrue(t.getLevel().addFreshEntity(mother), "Mother must spawn");
        mother.tryNested(child);
        assertNestedBudget(t, mother, 1);
        mother.tickCount = 1000;
        mother.tick();
        t.assertTrue(mother.isRemoved(), "Mother must self-destruct");
        var nearby = new AABB(t.absolutePos(START)).inflate(3);
        var droppedChildren = t.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                nearby, item -> item.getItem().is(child.getItem()));
        t.assertTrue(droppedChildren.size() == 1 && droppedChildren.get(0).getItem().getCount() == 1,
                "Only the unlaunched nested orb may be ejected");
        t.succeed();
    }

    private static void assertNestedBudget(GameTestHelper t, ProbeOrb mother, int expected) {
        CompoundTag saved = snapshot(mother);
        ItemStack template = OrbStats.fromItemStack(ItemStack.of(saved.getCompound("SourceStack"))).getNestedOrbAt(0);
        t.assertTrue(saved.getInt("SpentNestedBounces") == expected && saved.getIntArray("LaunchedNestedSlots").length == expected
                        && template.isEmpty() == (expected != 0), "Only a successful nested spawn may commit budget and template");
    }
}
