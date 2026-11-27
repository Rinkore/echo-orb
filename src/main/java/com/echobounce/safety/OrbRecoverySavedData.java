package com.echobounce.safety;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.config.EchoOrbConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Anti-loss insurance for recoverable orbs across chunk unloads, dimension changes, and disconnects.
 * Also enforces the per-player active orb limit (max 16).
 */
@Mod.EventBusSubscriber(modid = EchoBounceOrbMod.MOD_ID)
public class OrbRecoverySavedData extends SavedData {

    private static final String DATA_NAME = "echo_orb_recovery";

    public static int getMaxActiveOrbsPerPlayer() {
        return EchoOrbConfig.getMaxActiveOrbsPerPlayer();
    }

    private static final Map<UUID, Integer> ACTIVE_ORB_COUNTS = new ConcurrentHashMap<>();

    private final Map<UUID, List<ItemStack>> pendingStacks = new HashMap<>();

    public static OrbRecoverySavedData get(MinecraftServer server) {
        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (overworld == null) {
            return new OrbRecoverySavedData();
        }
        return overworld.getDataStorage().computeIfAbsent(
                OrbRecoverySavedData::load,
                OrbRecoverySavedData::new,
                DATA_NAME
        );
    }

    public static int getActiveOrbCount(UUID playerUuid) {
        return ACTIVE_ORB_COUNTS.getOrDefault(playerUuid, 0);
    }

    public static void incrementActiveOrbCount(UUID playerUuid) {
        if (playerUuid != null) {
            ACTIVE_ORB_COUNTS.merge(playerUuid, 1, Integer::sum);
        }
    }

    public static void decrementActiveOrbCount(UUID playerUuid) {
        if (playerUuid != null) {
            ACTIVE_ORB_COUNTS.computeIfPresent(playerUuid, (k, v) -> v <= 1 ? null : v - 1);
        }
    }

    public void storeForPlayer(UUID playerUuid, ItemStack stack) {
        if (playerUuid == null || stack == null || stack.isEmpty()) return;
        pendingStacks.computeIfAbsent(playerUuid, k -> new ArrayList<>()).add(stack.copy());
        setDirty();
    }

    public void restoreToPlayer(ServerPlayer player) {
        List<ItemStack> stacks = pendingStacks.remove(player.getUUID());
        if (stacks == null || stacks.isEmpty()) return;
        setDirty();
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                giveOrDrop(player, stack);
            }
        }
    }

    public static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!player.getInventory().add(stack)) {
            ItemEntity drop = player.drop(stack, false);
            if (drop != null) {
                drop.setNoPickUpDelay();
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag playersTag = new ListTag();
        for (Map.Entry<UUID, List<ItemStack>> entry : pendingStacks.entrySet()) {
            CompoundTag pTag = new CompoundTag();
            pTag.putUUID("Player", entry.getKey());
            ListTag itemsTag = new ListTag();
            for (ItemStack s : entry.getValue()) {
                if (!s.isEmpty()) {
                    itemsTag.add(s.save(new CompoundTag()));
                }
            }
            pTag.put("Items", itemsTag);
            playersTag.add(pTag);
        }
        tag.put("Players", playersTag);
        return tag;
    }

    public static OrbRecoverySavedData load(CompoundTag tag) {
        OrbRecoverySavedData data = new OrbRecoverySavedData();
        ListTag playersTag = tag.getList("Players", Tag.TAG_COMPOUND);
        for (int i = 0; i < playersTag.size(); i++) {
            CompoundTag pTag = playersTag.getCompound(i);
            UUID uuid = pTag.getUUID("Player");
            ListTag itemsTag = pTag.getList("Items", Tag.TAG_COMPOUND);
            List<ItemStack> list = new ArrayList<>();
            for (int j = 0; j < itemsTag.size(); j++) {
                ItemStack s = ItemStack.of(itemsTag.getCompound(j));
                if (!s.isEmpty()) {
                    list.add(s);
                }
            }
            if (!list.isEmpty()) {
                data.pendingStacks.put(uuid, list);
            }
        }
        return data;
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && sp.getServer() != null) {
            get(sp.getServer()).restoreToPlayer(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && sp.getServer() != null) {
            get(sp.getServer()).restoreToPlayer(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && sp.getServer() != null) {
            get(sp.getServer()).restoreToPlayer(sp);
        }
    }
}
