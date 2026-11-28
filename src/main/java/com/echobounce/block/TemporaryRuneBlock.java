package com.echobounce.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.ticks.LevelChunkTicks;

/** Shared expiration behavior; the deadline belongs to a placed block, not a queued tick. */
public abstract class TemporaryRuneBlock extends Block implements EntityBlock {
    protected TemporaryRuneBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TemporaryRuneBlockEntity(pos, state);
    }

    protected final void startDefaultLifetime(Level level, BlockPos pos, BlockState oldState, int duration) {
        if (level instanceof ServerLevel server && !oldState.is(this)) {
            startLifetime(server, pos, duration);
        }
    }

    public final void startLifetime(ServerLevel level, BlockPos pos, int duration) {
        int delay = Math.max(1, duration);
        if (level.getBlockEntity(pos) instanceof TemporaryRuneBlockEntity temporary) {
            temporary.setExpireGameTime(level.getGameTime() + delay);
        }
        // scheduleTick alone will not advance an existing (pos, block) alarm. Replace
        // only this block's queued alarm; leave fluids and other block types untouched.
        if (level.getBlockTicks().hasScheduledTick(pos, this)
                && level.getChunkAt(pos).getBlockTicks() instanceof LevelChunkTicks<Block> ticks) {
            ticks.removeIf(tick -> tick.type() == this && tick.pos().equals(pos));
        }
        level.scheduleTick(pos, this, delay);
    }

    @Override
    public final void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof TemporaryRuneBlockEntity temporary) {
            long remaining = temporary.getExpireGameTime() - level.getGameTime();
            if (remaining > 0) {
                // An old tick may already be in the server's current execution batch.
                // Never let it delete the replacement before the replacement's deadline.
                level.scheduleTick(pos, this, (int) Math.min(Integer.MAX_VALUE, remaining));
                return;
            }
        }
        // Preserve normal cleanup for legacy blocks with only a vanilla scheduled tick.
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
    }
}
