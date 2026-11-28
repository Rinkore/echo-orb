package com.echobounce.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Temporary translucent platform created by the Void Platform rune.
 */
public class TempBridgeBlock extends TemporaryRuneBlock {

    public static final BooleanProperty MANAGED = BooleanProperty.create("managed");
    public static final int DEFAULT_LIFETIME_TICKS = 100;
    private static final VoxelShape SHAPE = Block.box(0, 12, 0, 16, 16, 16);

    public TempBridgeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(MANAGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MANAGED);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        if (!state.getValue(MANAGED)) startDefaultLifetime(level, pos, oldState, DEFAULT_LIFETIME_TICKS);
    }
}
