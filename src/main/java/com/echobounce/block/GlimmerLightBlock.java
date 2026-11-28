package com.echobounce.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Passable light source placed by the Glimmer Beacon rune.
 */
public class GlimmerLightBlock extends TemporaryRuneBlock {

    public static final BooleanProperty MANAGED = BooleanProperty.create("managed");
    public static final int DEFAULT_LIFETIME_TICKS = 600;
    private static final VoxelShape SHAPE = Block.box(5, 5, 5, 11, 11, 11);

    public GlimmerLightBlock(Properties properties) {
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
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        if (!state.getValue(MANAGED)) startDefaultLifetime(level, pos, oldState, DEFAULT_LIFETIME_TICKS);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.END_ROD,
                    pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.2,
                    pos.getY() + 0.5 + (random.nextDouble() - 0.5) * 0.2,
                    pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.2,
                    0, 0.01, 0);
        }
    }
}
