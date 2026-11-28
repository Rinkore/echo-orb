package com.echobounce.block;

import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public final class RepairPedestalBlock extends BaseEntityBlock {
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 0, 0, 16, 4, 16),
            Block.box(3, 4, 3, 13, 11, 13),
            Block.box(1, 11, 1, 15, 14, 15));

    public RepairPedestalBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RepairPedestalBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModBlockEntities.REPAIR_PEDESTAL.get(),
                RepairPedestalBlockEntity::serverTick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        // Let an orb or shard in the offhand reach its own interaction before treating a click as retrieval.
        boolean take = hand == InteractionHand.MAIN_HAND && held.isEmpty() && !isInputItem(player.getOffhandItem());
        boolean insert = isInputItem(held);
        if ((!take && !insert) || !(level.getBlockEntity(pos) instanceof RepairPedestalBlockEntity pedestal)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            if (take) {
                ItemStack taken = pedestal.takeContents();
                if (!taken.isEmpty()) {
                    player.setItemInHand(hand, taken);
                }
            } else {
                // Copy so the player's held stack is never aliased to the pedestal's inventory.
                ItemStack remainder = pedestal.insertContents(held.copy());
                if (!player.getAbilities().instabuild) {
                    held.setCount(remainder.getCount());
                }
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static boolean isInputItem(ItemStack stack) {
        return stack.getItem() instanceof EchoBounceOrbItem || stack.is(Items.AMETHYST_SHARD);
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof RepairPedestalBlockEntity pedestal
                ? pedestal.getComparatorSignal() : 0;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof RepairPedestalBlockEntity pedestal) {
            pedestal.dropContents(level, pos);
            level.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}
