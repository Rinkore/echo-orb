package com.echobounce.item;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.core.OrbStats;
import com.echobounce.engine.OrbDeckEngine;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.menu.OrbBenchMenu;
import com.echobounce.registry.ModItems;
import com.echobounce.rune.RuneDefinition;
import com.echobounce.rune.RuneRegistry;
import com.echobounce.safety.OrbRecoverySavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockSource;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Programmable Echo Orb item with durability bar, anvil amethyst repair,
 * zero re-equip jitter, and shift-right-click rune backpack.
 */
@Mod.EventBusSubscriber(modid = EchoBounceOrbMod.MOD_ID)
public class EchoBounceOrbItem extends Item {

    private static final int REPAIR_PER_SHARD = 250;
    private final OrbStats.RecoveryMode defaultRecoveryMode;
    private final int defaultGridSize;

    public EchoBounceOrbItem(OrbStats.RecoveryMode defaultRecoveryMode, int defaultGridSize, Properties properties) {
        super(properties);
        this.defaultRecoveryMode = defaultRecoveryMode;
        this.defaultGridSize = defaultGridSize;
    }

    public OrbStats.RecoveryMode getDefaultRecoveryMode() {
        return defaultRecoveryMode;
    }

    public OrbStats getOrCreateStats(ItemStack stack) {
        if (stack.getTag() == null || !stack.getTag().contains(OrbStats.NBT_ROOT)) {
            OrbStats defaults = defaultGridSize <= 2 ? OrbStats.createConsumable() : OrbStats.createApprentice();
            defaults.setGridSize(defaultGridSize);
            defaults.setRecoveryMode(defaultRecoveryMode);
            defaults.saveToItemStack(stack);
            return defaults;
        }
        return OrbStats.fromItemStack(stack);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        OrbStats stats = getOrCreateStats(stack);
        return stats.getMaxDurability() > 0 && stats.getDurability() < stats.getMaxDurability();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        OrbStats stats = getOrCreateStats(stack);
        if (stats.getMaxDurability() <= 0) return 0;
        return Math.round(13.0f * stats.getDurability() / stats.getMaxDurability());
    }

    @Override
    public int getBarColor(ItemStack stack) {
        OrbStats stats = getOrCreateStats(stack);
        float ratio = stats.getMaxDurability() > 0 ? (float) stats.getDurability() / stats.getMaxDurability() : 0.0f;
        return Mth.hsvToRgb(Math.max(0.0f, ratio) / 3.0f, 1.0f, 1.0f);
    }

    @Override
    public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) {
        return repair.is(Items.AMETHYST_SHARD) || super.isValidRepairItem(toRepair, repair);
    }

    @SubscribeEvent
    public static void onAnvilUpdate(AnvilUpdateEvent event) {
        ItemStack left = event.getLeft();
        ItemStack right = event.getRight();
        if (!(left.getItem() instanceof EchoBounceOrbItem orbItem) || !right.is(Items.AMETHYST_SHARD)) {
            return;
        }
        OrbStats stats = orbItem.getOrCreateStats(left);
        if (stats.getDurability() >= stats.getMaxDurability()) {
            return;
        }
        int missing = stats.getMaxDurability() - stats.getDurability();
        int maxShardsNeeded = (int) Math.ceil((double) missing / REPAIR_PER_SHARD);
        int shardsUsed = Math.min(right.getCount(), maxShardsNeeded);
        if (shardsUsed <= 0) return;

        ItemStack out = left.copy();
        OrbStats outStats = orbItem.getOrCreateStats(out);
        outStats.repairDurability(shardsUsed * REPAIR_PER_SHARD);
        outStats.saveToItemStack(out);

        event.setOutput(out);
        event.setMaterialCost(shardsUsed);
        event.setCost(shardsUsed);
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !ItemStack.isSameItem(oldStack, newStack);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (player.isShiftKeyDown()) {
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
            if (stats.getMaxDurability() > 0 && stats.getDurability() <= 0) {
                sp.displayClientMessage(Component.translatable("message.echo_orb.no_durability"), true);
                level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        SoundEvents.NOTE_BLOCK_BASS.get(), SoundSource.PLAYERS, 0.8f, 0.5f);
                return InteractionResultHolder.fail(stack);
            }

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
     * Registers Dispenser launch behavior for all Echo Orb items.
     */
    public static void registerDispenserBehaviors() {
        DefaultDispenseItemBehavior behavior = new DefaultDispenseItemBehavior() {
            @Override
            protected ItemStack execute(BlockSource source, ItemStack stack) {
                if (!(stack.getItem() instanceof EchoBounceOrbItem orbItem)) {
                    return super.execute(source, stack);
                }
                Level level = source.getLevel();
                OrbStats stats = orbItem.getOrCreateStats(stack);
                if (stats.getMaxDurability() > 0 && stats.getDurability() <= 0) {
                    level.levelEvent(1001, source.getPos(), 0);
                    return stack;
                }

                Direction facing = source.getBlockState().getValue(DispenserBlock.FACING);
                Position dispensePos = DispenserBlock.getDispensePosition(source);
                OrbStats effectiveStats = OrbDeckEngine.computeEffectiveStats(stats);

                ItemStack orbSnapshot = stack.copy();
                orbSnapshot.setCount(1);

                EchoBounceOrbEntity entity = new EchoBounceOrbEntity(
                        level, dispensePos.x(), dispensePos.y(), dispensePos.z(),
                        source.getPos(), orbSnapshot, effectiveStats);
                entity.launchInDirection(Vec3.atLowerCornerOf(facing.getNormal()), effectiveStats);
                level.addFreshEntity(entity);

                level.playSound(null, dispensePos.x(), dispensePos.y(), dispensePos.z(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8f, 1.2f);
                level.levelEvent(1000, source.getPos(), 0);

                stack.shrink(1);
                return stack;
            }
        };

        DispenserBlock.registerBehavior(ModItems.CONSUMABLE_ORB.get(), behavior);
        DispenserBlock.registerBehavior(ModItems.APPRENTICE_ORB.get(), behavior);
        DispenserBlock.registerBehavior(ModItems.RESONANT_ORB.get(), behavior);
        DispenserBlock.registerBehavior(ModItems.VOID_ORB.get(), behavior);
    }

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

        tooltip.add(Component.translatable("tooltip.echo_orb.summary",
                        stats.getGridSize(), stats.getGridSize(),
                        stats.getDurability(), stats.getMaxDurability())
                .withStyle(ChatFormatting.AQUA));

        tooltip.add(Component.translatable("tooltip.echo_orb.modes",
                        Component.translatable("tooltip.echo_orb.fluid." + stats.getFluidMode().name().toLowerCase()),
                        Component.translatable("tooltip.echo_orb.recovery." + stats.getRecoveryMode().name().toLowerCase()))
                .withStyle(ChatFormatting.YELLOW));

        tooltip.add(Component.translatable("tooltip.echo_orb.physics",
                        stats.getMaxBounces(),
                        String.format("%.2f", stats.getElasticity()),
                        String.format("%.3f", stats.getGravity()),
                        String.format("%.1f", stats.getSpread()))
                .withStyle(ChatFormatting.GRAY));

        appendInlineRuneList(tooltip,
                Component.translatable("tooltip.echo_orb.always_cast").withStyle(ChatFormatting.GOLD),
                stats.getAlwaysCast());

        List<String> nonEmpty = stats.getNonEmptyRunes();
        int nestedCount = stats.getNestedOrbs().size();
        if (!nonEmpty.isEmpty() || nestedCount > 0) {
            appendInlineRuneList(tooltip,
                    Component.translatable("tooltip.echo_orb.runes_header", nonEmpty.size() + nestedCount, stats.getCapacity())
                            .withStyle(ChatFormatting.WHITE),
                    nonEmpty);
            for (ItemStack nested : stats.getNestedOrbs().values()) {
                if (!nested.isEmpty()) {
                    tooltip.add(Component.literal("  · ").withStyle(ChatFormatting.DARK_GRAY)
                            .append(nested.getHoverName().copy().withStyle(ChatFormatting.AQUA)));
                }
            }
        } else {
            tooltip.add(Component.translatable("tooltip.echo_orb.no_runes")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }

        tooltip.add(Component.translatable("tooltip.echo_orb.hint_weave")
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    private static void appendInlineRuneList(List<Component> tooltip, Component header, List<String> runeIds) {
        if (runeIds.isEmpty()) return;
        final int perLine = 4;
        net.minecraft.network.chat.MutableComponent line = header.copy();
        int countOnLine = 0;
        for (String id : runeIds) {
            RuneDefinition def = RuneRegistry.get(id);
            if (def == null) continue;
            if (countOnLine >= perLine) {
                tooltip.add(line);
                line = Component.literal("  ");
                countOnLine = 0;
            } else {
                line.append(Component.literal(countOnLine == 0 ? " " : " · ").withStyle(ChatFormatting.DARK_GRAY));
            }
            line.append(Component.translatable(def.getTranslationKey())
                    .withStyle(st -> st.withColor(def.subcategory().getRgbColor())));
            countOnLine++;
        }
        if (countOnLine > 0) {
            tooltip.add(line);
        }
    }
}
