package com.echobounce.safety;

import com.echobounce.core.OrbStats;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server-authoritative flight locks, keyed by projectile UUID rather than item type or inventory slot. */
public final class OrbTethers extends SavedData {
    private static final String STACK_KEY = "EchoTether";
    private final Map<UUID, Flight> flights = new HashMap<>();
    private record Flight(int remaining, long deadline, boolean finished, long pausedAt) {}

    public static OrbTethers get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                OrbTethers::load, OrbTethers::new, "echo_orb_tethers");
    }

    public static boolean isLocked(ItemStack stack) {
        return stack.hasTag() && stack.getTag().hasUUID(STACK_KEY);
    }

    public static void lockStack(ItemStack stack, UUID id) {
        stack.getOrCreateTag().putUUID(STACK_KEY, id);
    }

    public void launch(ServerLevel level, UUID id, OrbStats stats) {
        // Normal settlement has no timer. This deadline only rescues a reference to a missing entity.
        long deadline = clock(level) + Math.max(600L, stats.getMaxBounces() * 120L) + 100L;
        flights.put(id, new Flight(stats.getDurability(), deadline, false, -1));
        setDirty();
    }

    public boolean isFlying(ServerLevel level, UUID id) {
        Flight flight = flights.get(id);
        return flight != null && !flight.finished() && (flight.pausedAt() >= 0 || clock(level) < flight.deadline());
    }

    /** A normally unloaded chunk still owns its projectile; do not expire the lock while it is on disk. */
    public void pause(ServerLevel level, UUID id) {
        Flight flight = flights.get(id);
        if (flight == null || flight.finished() || flight.pausedAt() >= 0) return;
        flights.put(id, new Flight(flight.remaining(), flight.deadline(), false, clock(level)));
        setDirty();
    }

    public void resume(ServerLevel level, UUID id) {
        Flight flight = flights.get(id);
        if (flight == null || flight.finished() || flight.pausedAt() < 0) return;
        long pausedTicks = Math.max(0L, clock(level) - flight.pausedAt());
        flights.put(id, new Flight(flight.remaining(), flight.deadline() + pausedTicks, false, -1));
        setDirty();
    }

    public void update(UUID id, int remaining, boolean finished) {
        Flight old = flights.get(id);
        if (old == null || old.finished() || (!finished && old.remaining() == remaining)) return;
        flights.put(id, new Flight(remaining, old.deadline(), finished, old.pausedAt()));
        setDirty();
    }

    public void refresh(ServerLevel level, ItemStack stack) {
        if (!isLocked(stack)) return;
        CompoundTag root = stack.getTag();
        UUID id = root.getUUID(STACK_KEY);
        Flight flight = flights.get(id);
        if (flight != null) {
            OrbStats stats = OrbStats.fromItemStack(stack);
            if (stats.getDurability() != flight.remaining()) {
                stats.setDurability(flight.remaining());
                stats.saveToItemStack(stack);
            }
            if (isFlying(level, id)) return;
            flights.remove(id);
            setDirty();
        }
        root.remove(STACK_KEY);
    }

    private static long clock(ServerLevel level) {
        return level.getServer().overworld().getGameTime();
    }

    private static OrbTethers load(CompoundTag tag) {
        OrbTethers data = new OrbTethers();
        ListTag list = tag.getList("Flights", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.hasUUID("Orb")) data.flights.put(entry.getUUID("Orb"), new Flight(
                    entry.getInt("Remaining"), entry.getLong("Deadline"), entry.getBoolean("Finished"),
                    entry.contains("PausedAt", Tag.TAG_ANY_NUMERIC) ? entry.getLong("PausedAt") : -1L));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        flights.forEach((id, flight) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Orb", id);
            entry.putInt("Remaining", flight.remaining());
            entry.putLong("Deadline", flight.deadline());
            entry.putBoolean("Finished", flight.finished());
            if (flight.pausedAt() >= 0) entry.putLong("PausedAt", flight.pausedAt());
            list.add(entry);
        });
        tag.put("Flights", list);
        return tag;
    }
}
