package com.echobounce.block;

import com.echobounce.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class TemporaryRuneBlockEntity extends BlockEntity {
    private static final String EXPIRE_GAME_TIME = "ExpireGameTime";
    private long expireGameTime;

    public TemporaryRuneBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TEMPORARY_RUNE.get(), pos, state);
    }

    long getExpireGameTime() {
        return expireGameTime;
    }

    void setExpireGameTime(long expireGameTime) {
        this.expireGameTime = expireGameTime;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putLong(EXPIRE_GAME_TIME, expireGameTime);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        expireGameTime = tag.getLong(EXPIRE_GAME_TIME);
    }
}
