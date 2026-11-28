package com.echobounce.block;

import com.echobounce.core.OrbStats;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.registry.ModBlockEntities;
import com.echobounce.safety.OrbTethers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

public final class RepairPedestalBlockEntity extends BlockEntity {
    private static final int ORB_SLOT = 0;
    private static final int FUEL_SLOT = 1;
    private static final int SLOT_COUNT = 2;
    private static final int REPAIR_INTERVAL = 10;
    private static final int REPAIR_PER_SHARD = 250;

    private final ItemStackHandler inventory = new ItemStackHandler(SLOT_COUNT) {
        @Override
        public int getSlotLimit(int slot) {
            return slot == ORB_SLOT ? 1 : 64;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return switch (slot) {
                case ORB_SLOT -> stack.getItem() instanceof EchoBounceOrbItem && !OrbTethers.isLocked(stack);
                case FUEL_SLOT -> stack.is(Items.AMETHYST_SHARD);
                default -> false;
            };
        }

        @Override
        protected void onContentsChanged(int slot) {
            // BlockEntity#setChanged also notifies nearby comparators in 1.20.1.
            setChanged();
        }
    };

    private LazyOptional<IItemHandler> input = LazyOptional.of(() -> new SidedHandler(false));
    private LazyOptional<IItemHandler> output = LazyOptional.of(() -> new SidedHandler(true));

    public RepairPedestalBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.REPAIR_PEDESTAL.get(), pos, state);
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, RepairPedestalBlockEntity pedestal) {
        if (!(level instanceof ServerLevel server) || level.getGameTime() % REPAIR_INTERVAL != 0
                || !level.hasNeighborSignal(pos)) {
            return;
        }
        ItemStack orb = pedestal.inventory.getStackInSlot(ORB_SLOT);
        if (orb.isEmpty() || pedestal.inventory.getStackInSlot(FUEL_SLOT).isEmpty()) {
            return;
        }
        OrbStats stats = OrbStats.fromItemStack(orb);
        int missing = stats.getMaxDurability() - stats.getDurability();
        if (missing <= 0) {
            return;
        }

        ItemStack repaired = orb.copy();
        stats.repairDurability(Math.min(REPAIR_PER_SHARD, missing));
        stats.saveToItemStack(repaired);
        pedestal.inventory.extractItem(FUEL_SLOT, 1, false);
        pedestal.inventory.setStackInSlot(ORB_SLOT, repaired);

        server.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8f, 1.0f);
        server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.AMETHYST_BLOCK.defaultBlockState()),
                pos.getX() + 0.5, pos.getY() + 0.98, pos.getZ() + 0.5, 10, 0.22, 0.12, 0.22, 0.04);
    }

    ItemStack insertContents(ItemStack stack) {
        int slot = stack.getItem() instanceof EchoBounceOrbItem ? ORB_SLOT : FUEL_SLOT;
        return inventory.insertItem(slot, stack, false);
    }

    ItemStack takeContents() {
        ItemStack orb = inventory.extractItem(ORB_SLOT, 1, false);
        return orb.isEmpty() ? inventory.extractItem(FUEL_SLOT, inventory.getSlotLimit(FUEL_SLOT), false) : orb;
    }

    int getComparatorSignal() {
        ItemStack stack = inventory.getStackInSlot(ORB_SLOT);
        if (stack.isEmpty()) {
            return 0;
        }
        OrbStats stats = OrbStats.fromItemStack(stack);
        // Integer division implements floor exactly while the long product avoids overflow.
        int max = stats.getMaxDurability();
        return max <= 0 ? 0 : (int) (15L * Math.min(stats.getDurability(), max) / max);
    }

    void dropContents(Level level, BlockPos pos) {
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            ItemStack contents = inventory.getStackInSlot(slot);
            if (!contents.isEmpty()) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), contents);
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Inventory", inventory.serializeNBT());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        CompoundTag contents = tag.getCompound("Inventory").copy();
        contents.putInt("Size", SLOT_COUNT);
        inventory.deserializeNBT(contents);
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
        if (!isRemoved() && capability == ForgeCapabilities.ITEM_HANDLER) {
            return (side == Direction.DOWN ? output : input).cast();
        }
        return super.getCapability(capability, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        input.invalidate();
        output.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        input = LazyOptional.of(() -> new SidedHandler(false));
        output = LazyOptional.of(() -> new SidedHandler(true));
    }

    private final class SidedHandler implements IItemHandler {
        private final boolean extraction;

        private SidedHandler(boolean extraction) {
            this.extraction = extraction;
        }

        @Override
        public int getSlots() {
            return extraction ? 1 : SLOT_COUNT;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return inventory.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return extraction ? stack : inventory.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (!extraction || slot != ORB_SLOT) {
                return ItemStack.EMPTY;
            }
            ItemStack orb = inventory.getStackInSlot(ORB_SLOT);
            if (orb.isEmpty()) {
                return ItemStack.EMPTY;
            }
            OrbStats stats = OrbStats.fromItemStack(orb);
            return stats.getDurability() >= stats.getMaxDurability()
                    ? inventory.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return inventory.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return !extraction && inventory.isItemValid(slot, stack);
        }
    }
}
