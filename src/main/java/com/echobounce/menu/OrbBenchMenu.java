package com.echobounce.menu;

import com.echobounce.core.OrbStats;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.item.RuneItem;
import com.echobounce.registry.ModItems;
import com.echobounce.registry.ModMenus;
import com.echobounce.rune.RuneRegistry;
import com.echobounce.safety.OrbTethers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * N x N Backpack-style rune programming menu (up to 6x6 = 36 slots).
 */
public class OrbBenchMenu extends AbstractContainerMenu {

    public static final int MAX_GRID_SIZE = OrbStats.MAX_GRID_SIZE;
    public static final int MAX_RUNE_SLOTS = MAX_GRID_SIZE * MAX_GRID_SIZE; // 36

    private static final int HOTBAR_START = MAX_RUNE_SLOTS + 27;

    private final Inventory playerInv;
    private final int hostInventorySlot;
    private final ItemStack orbStack;
    private final SimpleContainer internal = new SimpleContainer(MAX_RUNE_SLOTS);
    private final int gridSize;
    private boolean dirty;
    private boolean removed;

    public OrbBenchMenu(int id, Inventory playerInv, FriendlyByteBuf buf) {
        this(id, playerInv, buf.readVarInt(), buf.readVarInt());
    }

    public OrbBenchMenu(int id, Inventory playerInv, int hostInventorySlot, int initialGridSize) {
        super(ModMenus.ORB_BENCH_MENU.get(), id);
        this.playerInv = playerInv;
        this.hostInventorySlot = hostInventorySlot;
        ItemStack held = playerInv.getItem(hostInventorySlot);
        this.orbStack = held.getItem() instanceof EchoBounceOrbItem ? held : ItemStack.EMPTY;
        this.gridSize = Mth.clamp(initialGridSize, OrbStats.MIN_GRID_SIZE, MAX_GRID_SIZE);

        if (!this.orbStack.isEmpty()) {
            loadBackpack(this.orbStack);
        }
        internal.addListener(container -> dirty = true);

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
                public int getMaxStackSize(ItemStack stack) {
                    return isProgramItem(stack) ? 1 : super.getMaxStackSize(stack);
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
            int x = invX + col * 18;
            int y = invY + 58;
            if (col == hostInventorySlot) {
                this.addSlot(new Slot(playerInv, col, x, y) {
                    @Override
                    public boolean mayPickup(Player player) {
                        return false;
                    }

                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return false;
                    }
                });
            } else {
                this.addSlot(new Slot(playerInv, col, x, y));
            }
        }
    }

    public static int hostSlotFor(Inventory inventory, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? inventory.selected : Inventory.SLOT_OFFHAND;
    }

    public boolean isBoundHost(ItemStack stack) {
        return !removed && stack == orbStack && hasBoundHost();
    }

    /** The separate, non-container hand-swap packet bypasses clicked(). */
    public boolean blocksHandSwap() {
        return hostInventorySlot == Inventory.SLOT_OFFHAND || hostInventorySlot == playerInv.selected;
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

    private static boolean isProgramItem(ItemStack stack) {
        return stack.getItem() instanceof RuneItem || stack.getItem() instanceof EchoBounceOrbItem;
    }

    private boolean moveIntoBackpack(ItemStack stack) {
        int initialCount = stack.getCount();
        int capacity = gridSize * gridSize;
        // Vanilla's shift-move uses the slot-wide cap, not getMaxStackSize(ItemStack).
        // safeInsert enforces each destination's admission rule and per-item cap.
        for (int i = 0; i < capacity && !stack.isEmpty(); i++) {
            Slot slot = slots.get(i);
            if (slot.hasItem()) slot.safeInsert(stack);
        }
        for (int i = 0; i < capacity && !stack.isEmpty(); i++) {
            Slot slot = slots.get(i);
            if (!slot.hasItem()) slot.safeInsert(stack);
        }
        return stack.getCount() != initialCount;
    }

    private boolean hasStorageRune() {
        // The live menu slots are authoritative even before the next NBT write or client sync.
        for (int i = 0; i < gridSize * gridSize; i++) {
            if (internal.getItem(i).getItem() instanceof RuneItem rune
                    && RuneRegistry.BACKPACK_STORAGE.equals(rune.getDefinition().id())) {
                return true;
            }
        }
        return false;
    }

    private boolean isValidSocketItem(ItemStack stack) {
        if (stack.getItem() instanceof RuneItem rune) {
            return RuneRegistry.isEnabled(rune.getDefinition().id());
        }
        if (OrbTethers.isLocked(stack)) return false;
        if (stack.getItem() instanceof EchoBounceOrbItem childOrb) {
            OrbStats childStats = childOrb.getOrCreateStats(stack);
            return childStats.getGridSize() < this.gridSize;
        }
        return !stack.isEmpty() && stack.getItem().canFitInsideContainerItems() && hasStorageRune();
    }

    private void loadBackpack(ItemStack stack) {
        OrbStats stats = ((EchoBounceOrbItem) stack.getItem()).getOrCreateStats(stack);
        int cap = Math.min(stats.getCapacity(), gridSize * gridSize);
        for (int i = 0; i < cap; i++) {
            ItemStack nested = stats.getNestedOrbAt(i);
            if (!nested.isEmpty()) {
                internal.setItem(i, nested.copy());
                continue;
            }
            String runeId = stats.getRuneAt(i);
            if (runeId != null && ModItems.RUNE_ITEMS.containsKey(runeId)) {
                internal.setItem(i, new ItemStack(ModItems.RUNE_ITEMS.get(runeId).get()));
            } else {
                ItemStack stored = stats.getStoredItemAt(i);
                if (!stored.isEmpty() && !isProgramItem(stored)) internal.setItem(i, stored.copy());
            }
        }
    }

    private boolean hasBoundHost() {
        return !orbStack.isEmpty() && orbStack.getCount() == 1
                && playerInv.getItem(hostInventorySlot) == orbStack;
    }

    private boolean validateForAction(Player player) {
        if (removed) return false;
        if (player.level().isClientSide || hasBoundHost()) return true;
        if (player.containerMenu == this) player.closeContainer();
        return false;
    }

    private void saveRunesToOrb() {
        // Never write through a stale snapshot or replace whatever the player now holds.
        if (!dirty || playerInv.player.level().isClientSide || !hasBoundHost()) return;
        OrbStats stats = ((EchoBounceOrbItem) orbStack.getItem()).getOrCreateStats(orbStack);
        int cap = Math.min(stats.getCapacity(), gridSize * gridSize);
        for (int i = 0; i < cap; i++) {
            ItemStack s = internal.getItem(i);
            stats.setRuneAt(i, s.getItem() instanceof RuneItem runeItem ? runeItem.getDefinition().id() : "");
            stats.setNestedOrbAt(i, s.getItem() instanceof EchoBounceOrbItem ? s : ItemStack.EMPTY);
            stats.setStoredItemAt(i, isProgramItem(s) ? ItemStack.EMPTY : s);
        }
        stats.saveToItemStack(orbStack);
        playerInv.setChanged();
        dirty = false;
    }

    private boolean isHostMenuSlot(int index) {
        return hostInventorySlot != Inventory.SLOT_OFFHAND && index == HOTBAR_START + hostInventorySlot;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (!validateForAction(player)) return;
        if (isHostMenuSlot(slotId) || (clickType == ClickType.SWAP && button == hostInventorySlot)) {
            if (clickType != ClickType.QUICK_CRAFT) resetQuickCraft();
            return;
        }
        super.clicked(slotId, button, clickType, player);
        // Commit after vanilla has transferred both sides of the click, not mid-transfer.
        if (validateForAction(player)) saveRunesToOrb();
    }

    @Override
    public void removed(Player player) {
        removed = true;
        saveRunesToOrb();
        super.removed(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!validateForAction(player) || index < 0 || index >= slots.size() || isHostMenuSlot(index)) {
            return ItemStack.EMPTY;
        }
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot != null && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            result = stack.copy();
            if (index < MAX_RUNE_SLOTS) {
                if (!this.moveItemStackTo(stack, MAX_RUNE_SLOTS, this.slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (!moveIntoBackpack(stack)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
            if (validateForAction(player)) saveRunesToOrb();
        }
        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        return !removed && (player.level().isClientSide || hasBoundHost());
    }
}
