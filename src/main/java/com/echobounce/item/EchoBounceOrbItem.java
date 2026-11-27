package com.echobounce.item;

import com.echobounce.core.OrbStats;
import com.echobounce.engine.OrbDeckEngine;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.menu.OrbBenchMenu;
import com.echobounce.rune.RuneDefinition;
import com.echobounce.rune.RuneRegistry;
import com.echobounce.safety.OrbRecoverySavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Programmable Echo Orb item.
 * Supports lazy resonance calculation, zero re-equip jitter, and shift-right-click portable weaving.
 */
public class EchoBounceOrbItem extends Item {

    private final OrbStats.RecoveryMode defaultRecoveryMode;

    public EchoBounceOrbItem(OrbStats.RecoveryMode defaultRecoveryMode, Properties properties) {
        super(properties);
        this.defaultRecoveryMode = defaultRecoveryMode;
    }

    public OrbStats.RecoveryMode getDefaultRecoveryMode() {
        return defaultRecoveryMode;
    }

    public OrbStats getOrCreateStats(ItemStack stack) {
        if (stack.getTag() == null || !stack.getTag().contains(OrbStats.NBT_ROOT)) {
            OrbStats defaults = switch (defaultRecoveryMode) {
                case NONE -> OrbStats.createConsumable();
                case DROP -> OrbStats.createApprentice();
                case RETURN, TELEPORT -> {
                    OrbStats s = OrbStats.createApprentice();
                    s.setRecoveryMode(defaultRecoveryMode);
                    s.setGridSize(defaultRecoveryMode == OrbStats.RecoveryMode.TELEPORT ? 5 : 4);
                    s.setMaxBounces(defaultRecoveryMode == OrbStats.RecoveryMode.TELEPORT ? 4 : 3);
                    s.setMaxResonance(160.0f);
                    s.setResonance(160.0f);
                    s.setRegenPerTick(0.85f);
                    yield s;
                }
            };
            defaults.saveToItemStack(stack);
            return defaults;
        }
        return OrbStats.fromItemStack(stack);
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !ItemStack.isSameItem(oldStack, newStack);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (player.isShiftKeyDown()) {
            // Portable weaving GUI (wired in Stage 3)
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                openPortableBench(sp, hand);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            int maxOrbs = OrbRecoverySavedData.getMaxActiveOrbsPerPlayer();
            if (OrbRecoverySavedData.getActiveOrbCount(sp.getUUID()) >= maxOrbs) {
                sp.displayClientMessage(Component.translatable("message.echo_orb.max_active_orbs", maxOrbs), true);
                return InteractionResultHolder.fail(stack);
            }

            OrbStats stats = getOrCreateStats(stack);
            stats.syncResonance(level.getGameTime());
            stats.saveToItemStack(stack);

            OrbStats effectiveStats = OrbDeckEngine.computeEffectiveStats(stats);
            ItemStack orbSnapshot = stack.copy();
            orbSnapshot.setCount(1);

            EchoBounceOrbEntity entity = new EchoBounceOrbEntity(level, sp, orbSnapshot, effectiveStats);
            entity.launchFromPlayer(sp, effectiveStats);
            level.addFreshEntity(entity);

            level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.2f);

            if (!sp.getAbilities().instabuild || stats.getRecoveryMode() != OrbStats.RecoveryMode.NONE) {
                stack.shrink(1);
            }
        }

        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /**
     * Hook for opening portable OrbBenchMenu; completed in Stage 3.
     */
    protected void openPortableBench(ServerPlayer player, InteractionHand hand) {
        NetworkHooks.openScreen(player,
                new SimpleMenuProvider(
                        (id, inv, p) -> new OrbBenchMenu(id, inv, false, hand, BlockPos.ZERO),
                        Component.translatable("container.echo_orb.portable_weave")
                ),
                buf -> {
                    buf.writeBoolean(false);
                    buf.writeBoolean(hand == InteractionHand.MAIN_HAND);
                    buf.writeBlockPos(BlockPos.ZERO);
                });
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        OrbStats stats = getOrCreateStats(stack);
        long gameTime = level != null ? level.getGameTime() : 0L;
        float currentRes = level != null ? stats.getCurrentResonance(gameTime) : stats.getResonance();

        // Grid Capacity & Resonance
        tooltip.add(Component.translatable("tooltip.echo_orb.capacity",
                        stats.getGridSize(), stats.getGridSize(), stats.getCapacity())
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.echo_orb.resonance",
                        String.format("%.0f", currentRes),
                        String.format("%.0f", stats.getMaxResonance()),
                        String.format("%.1f", stats.getRegenPerTick() * 20.0f))
                .withStyle(ChatFormatting.AQUA));

        // Spread
        tooltip.add(Component.translatable("tooltip.echo_orb.wrap_spread",
                        String.format("%.1f", stats.getSpread()))
                .withStyle(ChatFormatting.DARK_AQUA));

        // Physics
        tooltip.add(Component.translatable("tooltip.echo_orb.physics",
                        String.format("%.2f", stats.getElasticity()),
                        stats.getMaxBounces(),
                        String.format("%.3f", stats.getGravity()))
                .withStyle(ChatFormatting.GRAY));

        // Fluid & Recovery
        tooltip.add(Component.translatable("tooltip.echo_orb.modes",
                        Component.translatable("tooltip.echo_orb.fluid." + stats.getFluidMode().name().toLowerCase()),
                        Component.translatable("tooltip.echo_orb.recovery." + stats.getRecoveryMode().name().toLowerCase()))
                .withStyle(ChatFormatting.YELLOW));

        // AlwaysCast
        if (!stats.getAlwaysCast().isEmpty()) {
            tooltip.add(Component.translatable("tooltip.echo_orb.always_cast")
                    .withStyle(ChatFormatting.GOLD));
            for (String ac : stats.getAlwaysCast()) {
                RuneDefinition def = RuneRegistry.get(ac);
                if (def != null) {
                    tooltip.add(Component.literal("  ★ ").withStyle(ChatFormatting.GOLD)
                            .append(Component.translatable(def.getTranslationKey())
                                    .withStyle(s -> s.withColor(def.category().getRgbColor()))));
                }
            }
        }

        // Socketed Runes
        List<String> nonEmpty = stats.getNonEmptyRunes();
        if (!nonEmpty.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.echo_orb.runes_header", nonEmpty.size(), stats.getCapacity())
                    .withStyle(ChatFormatting.WHITE));
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < nonEmpty.size(); i++) {
                RuneDefinition def = RuneRegistry.get(nonEmpty.get(i));
                if (def != null) {
                    tooltip.add(Component.literal("  • ").withStyle(ChatFormatting.DARK_GRAY)
                            .append(Component.translatable(def.getTranslationKey())
                                    .withStyle(s -> s.withColor(def.category().getRgbColor()))));
                }
            }
        } else {
            tooltip.add(Component.translatable("tooltip.echo_orb.no_runes")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }

        tooltip.add(Component.translatable("tooltip.echo_orb.hint_weave")
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
