package com.echobounce.safety;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.config.EchoOrbConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.wrapper.PlayerMainInvWrapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Persistent insurance batches and the transient per-player active projectile counts. */
@Mod.EventBusSubscriber(modid = EchoBounceOrbMod.MOD_ID)
public class OrbRecoverySavedData extends SavedData {
    private static final String DATA_NAME = "echo_orb_recovery";
    private static final Map<UUID, Integer> ACTIVE_ORB_COUNTS = new ConcurrentHashMap<>();

    // Thirty days of world time, well beyond the normal flight/return tick budget. Only completed
    // receipts expire; unloaded live flights and in-progress deliveries are not age-gated.
    public static final long RECEIPT_RETENTION_TICKS = 30L * 24_000L;
    private static final long LEGACY_RECEIPT = -1L;
    private final Map<UUID, List<ItemStack>> pendingStacks = new HashMap<>();
    private final Map<Source, List<ItemStack>> pendingSources = new HashMap<>();
    private final Map<UUID, Long> settledFlights = new HashMap<>();
    // If a snapshot predates a partial delivery, this exact remainder supersedes its old batch.
    private final Map<UUID, List<ItemStack>> partialFlights = new HashMap<>();
    private LongSupplier gameTime = () -> 0L;
    private record Source(ResourceKey<Level> dimension, BlockPos position, boolean safeDrop) {}

    public static OrbRecoverySavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(tag -> load(tag, overworld::getGameTime),
                () -> new OrbRecoverySavedData(overworld::getGameTime), DATA_NAME);
    }

    public OrbRecoverySavedData() {}

    private OrbRecoverySavedData(LongSupplier gameTime) {
        this.gameTime = gameTime;
    }

    public static int getMaxActiveOrbsPerPlayer() {
        return EchoOrbConfig.getMaxActiveOrbsPerPlayer();
    }

    public static int getActiveOrbCount(UUID playerUuid) {
        return ACTIVE_ORB_COUNTS.getOrDefault(playerUuid, 0);
    }

    public static void incrementActiveOrbCount(UUID playerUuid) {
        if (playerUuid != null) ACTIVE_ORB_COUNTS.merge(playerUuid, 1, Integer::sum);
    }

    public static void decrementActiveOrbCount(UUID playerUuid) {
        if (playerUuid != null) ACTIVE_ORB_COUNTS.computeIfPresent(playerUuid, (k, v) -> v <= 1 ? null : v - 1);
    }

    public boolean isFlightSettled(UUID flightUuid) {
        return settledFlights.containsKey(flightUuid);
    }

    public boolean hasPartialDelivery(UUID flightUuid) {
        return partialFlights.containsKey(flightUuid);
    }

    public List<ItemStack> latestRecoveryBatch(UUID flightUuid, List<ItemStack> proposed) {
        return partialFlights.getOrDefault(flightUuid, proposed);
    }

    public void recordPartialDelivery(UUID flightUuid, List<ItemStack> remainder) {
        partialFlights.put(flightUuid, remainder.stream().map(ItemStack::copy).toList());
        setDirty();
    }

    /** Records a completed delivery or a synchronized TETHER, never an empty ordinary consumption. */
    public boolean claimFlight(UUID flightUuid) {
        if (settledFlights.putIfAbsent(flightUuid, gameTime.getAsLong()) != null) return false;
        partialFlights.remove(flightUuid);
        setDirty();
        return true;
    }

    private void pruneReceipts() {
        long now = gameTime.getAsLong();
        // Old saves did not timestamp receipts. Give them a full window starting at migration.
        if (settledFlights.values().removeIf(time -> time >= 0 && now >= time
                && now - time >= RECEIPT_RETENTION_TICKS)) setDirty();
    }

    /** A duplicate is already accounted for and may be safely discarded by the caller. */
    public boolean storeForPlayer(UUID playerUuid, UUID flightUuid, List<ItemStack> items) {
        if (playerUuid == null) return false;
        if (claimFlight(flightUuid)) append(pendingStacks, playerUuid, items);
        return true;
    }

    /** The dispenser's chunk need not be loaded to commit a safe recovery. */
    public boolean storeForSource(ResourceKey<Level> dimension, BlockPos pos, UUID flightUuid, List<ItemStack> items,
                                  boolean safeDrop) {
        if (dimension == null || pos == null) return false;
        if (claimFlight(flightUuid)) append(pendingSources, new Source(dimension, pos.immutable(), safeDrop), items);
        return true;
    }

    private static <K> void append(Map<K, List<ItemStack>> pending, K key, List<ItemStack> items) {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) pending.computeIfAbsent(key, k -> new ArrayList<>()).add(stack.copy());
        }
    }

    public void restoreToPlayer(ServerPlayer player) {
        restoreToPlayer(player, true);
    }

    private void restoreToPlayer(ServerPlayer player, boolean notifyIfPending) {
        List<ItemStack> stacks = pendingStacks.get(player.getUUID());
        if (stacks == null) return;
        var iter = stacks.listIterator();
        while (iter.hasNext()) {
            ItemStack stack = iter.next();
            ItemStack remainder = insertIntoPlayer(player, stack);
            if (remainder.getCount() != stack.getCount()) setDirty();
            if (remainder.isEmpty()) iter.remove();
            else iter.set(remainder);
        }
        if (stacks.isEmpty()) {
            pendingStacks.remove(player.getUUID());
        } else if (notifyIfPending) {
            player.sendSystemMessage(Component.literal("Echo Orb recovery: Items are waiting in your mailbox until you have room."));
        }
    }

    public static ItemStack insertIntoPlayer(ServerPlayer player, ItemStack stack) {
        // Unlike Inventory.add, this does not erase unaccepted stacks in creative mode.
        return ItemHandlerHelper.insertItemStacked(new PlayerMainInvWrapper(player.getInventory()), stack.copy(), false);
    }

    public static ItemStack insertIntoSource(ServerLevel level, BlockPos pos, ItemStack stack) {
        var be = level.getBlockEntity(pos);
        var handler = be == null ? null : be.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        return handler == null ? stack : ItemHandlerHelper.insertItemStacked(handler, stack.copy(), false);
    }

    public static boolean tryDrop(ServerLevel level, Vec3 pos, ItemStack stack, boolean immediatePickup) {
        return tryDrop(level, pos, stack, immediatePickup, false);
    }

    public static boolean tryDrop(ServerLevel level, Vec3 pos, ItemStack stack, boolean immediatePickup, boolean stationary) {
        if (stack.isEmpty()) return true;
        ItemEntity drop = new ItemEntity(level, pos.x, pos.y, pos.z, stack.copy());
        if (stationary) drop.setDeltaMovement(Vec3.ZERO);
        if (immediatePickup) drop.setNoPickUpDelay();
        else drop.setDefaultPickUpDelay();
        return level.addFreshEntity(drop);
    }

    @Nullable
    public static Vec3 findSafeDropPos(ServerLevel level, BlockPos origin) {
        // Use a dry, supported space instead of spawning cargo inside a solid block,
        // in lava, or over the void. Never force-load chunks to find a spot.
        for (BlockPos pos : BlockPos.withinManhattan(origin, 4, 12, 4)) {
            BlockPos ground = pos.below();
            if (level.isOutsideBuildHeight(pos) || level.isOutsideBuildHeight(ground)
                    || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.isEmptyBlock(pos)) continue;
            var floor = level.getBlockState(ground);
            if (floor.isFaceSturdy(level, ground, Direction.UP) && !floor.is(Blocks.MAGMA_BLOCK)) {
                return Vec3.atBottomCenterOf(pos).add(0, 0.15, 0);
            }
        }
        return null;
    }

    private void restoreToSources(MinecraftServer server) {
        var sources = pendingSources.entrySet().iterator();
        while (sources.hasNext()) {
            var entry = sources.next();
            Source source = entry.getKey();
            ServerLevel level = server.getLevel(source.dimension());
            if (level == null || !level.hasChunkAt(source.position())) continue;
            var stacks = entry.getValue().listIterator();
            Vec3 dropPos = source.safeDrop() ? findSafeDropPos(level, source.position()) : Vec3.atCenterOf(source.position());
            while (stacks.hasNext()) {
                ItemStack stack = stacks.next();
                ItemStack remainder = insertIntoSource(level, source.position(), stack);
                if (dropPos != null && tryDrop(level, dropPos, remainder, false, source.safeDrop())) remainder = ItemStack.EMPTY;
                if (remainder.isEmpty()) stacks.remove();
                else stacks.set(remainder);
                if (remainder.getCount() != stack.getCount()) setDirty();
            }
            if (entry.getValue().isEmpty()) sources.remove();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag players = new ListTag();
        pendingStacks.forEach((player, items) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Player", player);
            entry.put("Items", saveItems(items));
            players.add(entry);
        });
        tag.put("Players", players);
        ListTag sources = new ListTag();
        pendingSources.forEach((source, items) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("Dimension", source.dimension().location().toString());
            entry.put("Position", NbtUtils.writeBlockPos(source.position()));
            if (source.safeDrop()) entry.putBoolean("SafeDrop", true);
            entry.put("Items", saveItems(items));
            sources.add(entry);
        });
        tag.put("Sources", sources);
        pruneReceipts();
        ListTag flights = new ListTag();
        settledFlights.forEach((id, time) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Flight", id);
            if (time != LEGACY_RECEIPT) entry.putLong("SettledAt", time);
            flights.add(entry);
        });
        tag.put("SettledFlights", flights);
        ListTag partial = new ListTag();
        partialFlights.forEach((id, items) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Flight", id);
            entry.put("Items", saveItems(items));
            partial.add(entry);
        });
        tag.put("PartialFlights", partial);
        return tag;
    }

    private static ListTag saveItems(List<ItemStack> items) {
        ListTag list = new ListTag();
        for (ItemStack stack : items) if (!stack.isEmpty()) list.add(stack.save(new CompoundTag()));
        return list;
    }

    private static List<ItemStack> loadItems(CompoundTag entry) {
        List<ItemStack> items = new ArrayList<>();
        for (Tag tag : entry.getList("Items", Tag.TAG_COMPOUND)) {
            ItemStack stack = ItemStack.of((CompoundTag) tag);
            if (!stack.isEmpty()) items.add(stack);
        }
        return items;
    }

    public static OrbRecoverySavedData load(CompoundTag tag) {
        return load(tag, null);
    }

    public static OrbRecoverySavedData load(CompoundTag tag, LongSupplier gameTime) {
        OrbRecoverySavedData data = new OrbRecoverySavedData(Objects.requireNonNullElse(gameTime, () -> 0L));
        for (Tag value : tag.getList("Players", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            if (entry.hasUUID("Player")) append(data.pendingStacks, entry.getUUID("Player"), loadItems(entry));
        }
        for (Tag value : tag.getList("Sources", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            ResourceLocation dimension = ResourceLocation.tryParse(entry.getString("Dimension"));
            if (dimension != null && entry.contains("Position", Tag.TAG_COMPOUND)) {
                var source = new Source(ResourceKey.create(Registries.DIMENSION, dimension),
                        NbtUtils.readBlockPos(entry.getCompound("Position")), entry.getBoolean("SafeDrop"));
                append(data.pendingSources, source, loadItems(entry));
            }
        }
        long legacyTime = gameTime == null ? LEGACY_RECEIPT : gameTime.getAsLong();
        for (Tag value : tag.getList("SettledFlights", Tag.TAG_INT_ARRAY)) {
            if (((net.minecraft.nbt.IntArrayTag) value).size() != 4) continue;
            data.settledFlights.put(NbtUtils.loadUUID(value), legacyTime);
            if (gameTime != null) data.setDirty();
        }
        for (Tag value : tag.getList("SettledFlights", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            if (!entry.hasUUID("Flight")) continue;
            boolean timestamped = entry.contains("SettledAt", Tag.TAG_LONG);
            data.settledFlights.put(entry.getUUID("Flight"), timestamped ? entry.getLong("SettledAt") : legacyTime);
            if (!timestamped && gameTime != null) data.setDirty();
        }
        for (Tag value : tag.getList("PartialFlights", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            if (entry.hasUUID("Flight") && !data.isFlightSettled(entry.getUUID("Flight"))) {
                append(data.partialFlights, entry.getUUID("Flight"), loadItems(entry));
            }
        }
        data.pruneReceipts();
        return data;
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && sp.getServer() != null) get(sp.getServer()).restoreToPlayer(sp);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && sp.getServer() != null) get(sp.getServer()).restoreToPlayer(sp);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && sp.getServer() != null) get(sp.getServer()).restoreToPlayer(sp);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        var server = event.getServer();
        if (event.phase != TickEvent.Phase.END || server.getTickCount() % 20 != 0) return;
        var data = get(server);
        if (server.getTickCount() % 1200 == 0) data.pruneReceipts();
        data.restoreToSources(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isAlive()) data.restoreToPlayer(player, false);
        }
    }
}
