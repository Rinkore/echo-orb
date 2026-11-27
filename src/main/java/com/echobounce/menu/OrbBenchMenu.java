package com.echobounce.menu;

import com.echobounce.core.OrbStats;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.item.RuneItem;
import com.echobounce.registry.ModItems;
import com.echobounce.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * N x N Backpack-style rune programming menu (up to 6x6 = 36 slots).
 */
public class OrbBenchMenu extends AbstractContainerMenu {

    public static final int MAX_GRID_SIZE = OrbStats.MAX_GRID_SIZE;
    public static final int MAX_RUNE_SLOTS = MAX_GRID_SIZE * MAX_GRID_SIZE; // 36

    private final InteractionHand portableHand;
    private final Player player;
    private final SimpleContainer internal = new SimpleContainer(MAX_RUNE_SLOTS);
    private final int gridSize;
    private ItemStack orbStack;
    private boolean syncing = false;

    public OrbBenchMenu(int id, Inventory playerInv, FriendlyByteBuf buf) {
        this(id, playerInv,
                buf.readBoolean() && false,
                buf.readBoolean() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND,
                buf.readBlockPos());
    }

    public OrbBenchMenu(int id, Inventory playerInv, boolean unused, InteractionHand portableHand, BlockPos unusedPos) {
        super(ModMenus.ORB_BENCH_MENU.get(), id);
        this.portableHand = portableHand;
        this.player = playerInv.player;

        ItemStack held = player.getItemInHand(portableHand);
        this.orbStack = held.getItem() instanceof EchoBounceOrbItem ? held.copy() : ItemStack.EMPTY;
        OrbStats stats = getCurrentOrbStats();
        this.gridSize = stats != null ? stats.getGridSize() : 3;

        if (!this.orbStack.isEmpty()) {
            loadRunesFromOrb(this.orbStack);
        }

        int panelWidth = Math.max(184, gridSize * 18 + 24);
        int gridStartX = (panelWidth - gridSize * 18) / 2 + 1;
        int gridStartY = 20;

        // Slots 0..(N*N - 1): N x N Backpack Grid
        for (int i = 0; i < MAX_RUNE_SLOTS; i++) {
            final int runeIdx = i;
            int col = i % gridSize;
            int row = i / gridSize;
            int x = gridStartX + col * 18;
            int y = gridStartY + row * 18;
            this.addSlot(new Slot(internal, i, x, y) {
                @Override
                public boolean isActive() {
                    return runeIdx < gridSize * gridSize;
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    return isActive() && isValidSocketItem(stack);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }

                @Override
                public void setChanged() {
                    super.setChanged();
                    if (!syncing) {
                        saveRunesToOrb();
                    }
                }
            });
        }

        // Player Inventory centered below the N x N grid
        int invX = (panelWidth - 162) / 2 + 1;
        int invY = gridStartY + gridSize * 18 + 18;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, invX + col * 18, invY + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, invX + col * 18, invY + 58));
        }
    }

    public int getGridSize() {
        return gridSize;
    }

    public ItemStack getOrbStack() {
        return orbStack;
    }

    public OrbStats getCurrentOrbStats() {
        if (orbStack.getItem() instanceof EchoBounceOrbItem orbItem) {
            return orbItem.getOrCreateStats(orbStack);
        }
        return null;
    }

    private boolean isValidSocketItem(ItemStack stack) {
        if (stack.getItem() instanceof RuneItem) {
            return true;
        }
        if (stack.getItem() instanceof EchoBounceOrbItem childOrb) {
            OrbStats childStats = childOrb.getOrCreateStats(stack);
            return childStats.getGridSize() < this.gridSize;
        }
        return false;
    }

    private void loadRunesFromOrb(ItemStack stack) {
        syncing = true;
        try {
            for (int i = 0; i < MAX_RUNE_SLOTS; i++) {
                internal.setItem(i, ItemStack.EMPTY);
            }
            if (stack.getItem() instanceof EchoBounceOrbItem orbItem) {
                OrbStats stats = orbItem.getOrCreateStats(stack);
                int cap = stats.getCapacity();
                for (int i = 0; i < cap && i < MAX_RUNE_SLOTS; i++) {
                    ItemStack nested = stats.getNestedOrbAt(i);
                    if (!nested.isEmpty()) {
                        internal.setItem(i, nested.copy());
                        continue;
                    }
                    String runeId = stats.getRuneAt(i);
                    if (runeId != null && !runeId.isEmpty() && ModItems.RUNE_ITEMS.containsKey(runeId)) {
                        internal.setItem(i, new ItemStack(ModItems.RUNE_ITEMS.get(runeId).get()));
                    }
                }
            }
        } finally {
            syncing = false;
        }
    }

    private void saveRunesToOrb() {
        if (!(orbStack.getItem() instanceof EchoBounceOrbItem orbItem)) return;
        syncing = true;
        try {
            OrbStats stats = orbItem.getOrCreateStats(orbStack);
            int cap = stats.getCapacity();
            for (int i = 0; i < cap && i < MAX_RUNE_SLOTS; i++) {
                ItemStack s = internal.getItem(i);
                if (s.getItem() instanceof RuneItem runeItem) {
                    stats.setRuneAt(i, runeItem.getDefinition().id());
                    stats.clearNestedOrbAt(i);
                } else if (s.getItem() instanceof EchoBounceOrbItem) {
                    stats.setRuneAt(i, "");
                    stats.setNestedOrbAt(i, s);
                } else {
                    stats.setRuneAt(i, "");
                    stats.clearNestedOrbAt(i);
                }
            }
            stats.saveToItemStack(orbStack);
            player.setItemInHand(portableHand, orbStack.copy());
        } finally {
            syncing = false;
        }
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        saveRunesToOrb();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot != null && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            result = stack.copy();
            if (index < MAX_RUNE_SLOTS) {
                if (!this.moveItemStackTo(stack, MAX_RUNE_SLOTS, this.slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (isValidSocketItem(stack)) {
                if (!this.moveItemStackTo(stack, 0, gridSize * gridSize, false)) {
                    return ItemStack.EMPTY;
                }
            } else {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.getItemInHand(portableHand).getItem() instanceof EchoBounceOrbItem;
    }
}
