package com.echobounce.item;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.core.OrbStats;
import com.echobounce.engine.OrbDeckEngine;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.fx.OrbEffects;
import com.echobounce.fx.OrbVisuals;
import com.echobounce.menu.OrbBenchMenu;
import com.echobounce.registry.ModItems;
import com.echobounce.rune.RuneDefinition;
import com.echobounce.rune.RuneRegistry;
import com.echobounce.safety.OrbRecoverySavedData;
import com.echobounce.safety.OrbTethers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockSource;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.event.entity.living.LivingSwapItemsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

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
        OrbStats stats = OrbStats.createForItem(defaultGridSize, defaultRecoveryMode);
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(OrbStats.NBT_ROOT, Tag.TAG_COMPOUND)) {
            stats.saveToItemStack(stack);
            return stats;
        }

        CompoundTag saved = root.getCompound(OrbStats.NBT_ROOT);
        stats.load(saved);
        stats.applyItemBallisticBaseline(defaultGridSize);
        // Update only the rebalanced base values; preserve the rest of the existing item data.
        if (!saved.contains("MaxBounces", Tag.TAG_INT) || saved.getInt("MaxBounces") != stats.getMaxBounces()) {
            saved.putInt("MaxBounces", stats.getMaxBounces());
        }
        if (!saved.contains("Spread", Tag.TAG_FLOAT) || saved.getFloat("Spread") != stats.getSpread()) {
            saved.putFloat("Spread", stats.getSpread());
        }
        if (!saved.contains("LaunchSpeed", Tag.TAG_FLOAT) || saved.getFloat("LaunchSpeed") != stats.getLaunchSpeed()) {
            saved.putFloat("LaunchSpeed", stats.getLaunchSpeed());
        }
        return stats;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        OrbStats stats = getOrCreateStats(stack);
        return OrbTethers.isLocked(stack) || stats.getMaxDurability() > 0 && stats.getDurability() < stats.getMaxDurability();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        OrbStats stats = getOrCreateStats(stack);
        if (stats.getMaxDurability() <= 0) return 0;
        return Math.round(13.0f * stats.getDurability() / stats.getMaxDurability());
    }

    @Override
    public int getBarColor(ItemStack stack) {
        if (OrbTethers.isLocked(stack)) return 0xA68BFF;
        OrbStats stats = getOrCreateStats(stack);
        float ratio = stats.getMaxDurability() > 0 ? (float) stats.getDurability() / stats.getMaxDurability() : 0.0f;
        return Mth.hsvToRgb(Math.max(0.0f, ratio) / 3.0f, 1.0f, 1.0f);
    }

    @Override
    public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) {
        return repair.is(Items.AMETHYST_SHARD) || super.isValidRepairItem(toRepair, repair);
    }

    @SubscribeEvent
    public static void onSwapHands(LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof ServerPlayer player
                && player.containerMenu instanceof OrbBenchMenu bench && bench.blocksHandSwap()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAnvilUpdate(AnvilUpdateEvent event) {
        ItemStack left = event.getLeft();
        ItemStack right = event.getRight();
        if (left.getCount() != 1 || !(left.getItem() instanceof EchoBounceOrbItem orbItem)
                || !right.is(Items.AMETHYST_SHARD)) {
            return;
        }
        if (OrbTethers.isLocked(left)) return;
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
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level instanceof ServerLevel server && OrbTethers.isLocked(stack)) OrbTethers.get(server).refresh(server, stack);
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, net.minecraft.world.entity.item.ItemEntity itemEntity) {
        if (itemEntity.level() instanceof ServerLevel server && OrbTethers.isLocked(stack)) {
            ItemStack updated = stack.copy();
            OrbTethers.get(server).refresh(server, updated);
            if (!ItemStack.matches(stack, updated)) itemEntity.setItem(updated);
        }
        return false;
    }

    @Override
    public boolean onDroppedByPlayer(ItemStack stack, Player player) {
        return !(player.containerMenu instanceof OrbBenchMenu bench && bench.isBoundHost(stack));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // Outside-GUI action packets also cannot drop or launch the bound orb.
        if (player.containerMenu instanceof OrbBenchMenu bench && bench.isBoundHost(stack)) {
            return InteractionResultHolder.fail(stack);
        }
        if (level instanceof ServerLevel server && OrbTethers.isLocked(stack)) OrbTethers.get(server).refresh(server, stack);
        if (OrbTethers.isLocked(stack)) {
            if (player instanceof ServerPlayer sp) sp.displayClientMessage(Component.translatable("message.echo_orb.tether_locked"), true);
            return InteractionResultHolder.fail(stack);
        }

        if (player.isShiftKeyDown()) {
            // Legacy stacks must be split before one orb can own a programming grid.
            if (stack.getCount() != 1) return InteractionResultHolder.fail(stack);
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
                OrbEffects.fizzle(sp.serverLevel(), sp.position(), OrbVisuals.variantOf(stack));
                return InteractionResultHolder.fail(stack);
            }

            OrbStats effectiveStats = OrbDeckEngine.computeEffectiveStats(stats);
            boolean tethered = effectiveStats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER;
            if (tethered && stack.getCount() != 1) {
                sp.displayClientMessage(Component.translatable("message.echo_orb.tether_single"), true);
                return InteractionResultHolder.fail(stack);
            }
            ItemStack orbSnapshot = stack.copy();
            orbSnapshot.setCount(1);

            EchoBounceOrbEntity entity = new EchoBounceOrbEntity(level, sp, orbSnapshot, effectiveStats);
            entity.launchFromPlayer(sp, effectiveStats);
            if (!level.addFreshEntity(entity)) return InteractionResultHolder.fail(stack);
            OrbEffects.launch(sp.serverLevel(), entity.position(), entity.getVisualVariant());

            if (tethered) {
                OrbTethers.get(sp.serverLevel()).launch(sp.serverLevel(), entity.getUUID(), effectiveStats);
                OrbTethers.lockStack(stack, entity.getUUID());
            } else if (!sp.getAbilities().instabuild || effectiveStats.getRecoveryMode() != OrbStats.RecoveryMode.NONE) {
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
                ServerLevel level = source.getLevel();
                if (OrbTethers.isLocked(stack)) OrbTethers.get(level).refresh(level, stack);
                if (OrbTethers.isLocked(stack)) {
                    level.levelEvent(1001, source.getPos(), 0);
                    return stack;
                }
                OrbStats stats = orbItem.getOrCreateStats(stack);
                if (stats.getMaxDurability() > 0 && stats.getDurability() <= 0) {
                    level.levelEvent(1001, source.getPos(), 0);
                    return stack;
                }

                Direction facing = source.getBlockState().getValue(DispenserBlock.FACING);
                Position dispensePos = DispenserBlock.getDispensePosition(source);
                OrbStats effectiveStats = OrbDeckEngine.computeEffectiveStats(stats);
                boolean tethered = effectiveStats.getRecoveryMode() == OrbStats.RecoveryMode.TETHER;
                if (tethered && stack.getCount() != 1) {
                    level.levelEvent(1001, source.getPos(), 0);
                    return stack;
                }

                ItemStack orbSnapshot = stack.copy();
                orbSnapshot.setCount(1);

                EchoBounceOrbEntity entity = new EchoBounceOrbEntity(
                        level, dispensePos.x(), dispensePos.y(), dispensePos.z(),
                        source.getPos(), orbSnapshot, effectiveStats);
                entity.launchInDirection(Vec3.atLowerCornerOf(facing.getNormal()), effectiveStats);
                if (!level.addFreshEntity(entity)) return stack;
                OrbEffects.launch(level, entity.position(), entity.getVisualVariant());
                level.levelEvent(1000, source.getPos(), 0);

                if (tethered) {
                    OrbTethers.get(level).launch(level, entity.getUUID(), effectiveStats);
                    OrbTethers.lockStack(stack, entity.getUUID());
                } else {
                    stack.shrink(1);
                }
                return stack;
            }
        };

        DispenserBlock.registerBehavior(ModItems.CONSUMABLE_ORB.get(), behavior);
        DispenserBlock.registerBehavior(ModItems.APPRENTICE_ORB.get(), behavior);
        DispenserBlock.registerBehavior(ModItems.RESONANT_ORB.get(), behavior);
        DispenserBlock.registerBehavior(ModItems.VOID_ORB.get(), behavior);
    }

    protected void openPortableBench(ServerPlayer player, InteractionHand hand) {
        int hostSlot = OrbBenchMenu.hostSlotFor(player.getInventory(), hand);
        ItemStack host = player.getInventory().getItem(hostSlot);
        if (host.getCount() != 1 || !(host.getItem() instanceof EchoBounceOrbItem orbItem)) return;
        int gridSize = orbItem.getOrCreateStats(host).getGridSize();
        NetworkHooks.openScreen(player,
                new SimpleMenuProvider(
                        (id, inv, p) -> new OrbBenchMenu(id, inv, hostSlot, gridSize),
                        Component.translatable("container.echo_orb.portable_weave")
                ),
                buf -> {
                    buf.writeVarInt(hostSlot);
                    buf.writeVarInt(gridSize);
                });
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        OrbStats stats = OrbDeckEngine.computeEffectiveStats(getOrCreateStats(stack));
        if (OrbTethers.isLocked(stack)) {
            tooltip.add(Component.translatable("message.echo_orb.tether_locked").withStyle(ChatFormatting.LIGHT_PURPLE));
        }

        tooltip.add(Component.translatable("tooltip.echo_orb.summary",
                        stats.getGridSize(), stats.getGridSize(),
                        stats.getDurability(), stats.getMaxDurability())
                .withStyle(ChatFormatting.AQUA));

        tooltip.add(Component.translatable("tooltip.echo_orb.modes",
                        Component.translatable("tooltip.echo_orb.fluid." + stats.getFluidMode().name().toLowerCase(Locale.ROOT)),
                        Component.translatable("tooltip.echo_orb.recovery." + stats.getRecoveryMode().name().toLowerCase(Locale.ROOT)))
                .withStyle(ChatFormatting.YELLOW));

        tooltip.add(Component.translatable("tooltip.echo_orb.physics",
                        stats.getMaxBounces(),
                        String.format(Locale.ROOT, "%.2f", stats.getElasticity()),
                        String.format(Locale.ROOT, "%.3f", stats.getGravity()),
                        String.format(Locale.ROOT, "%.2f", stats.getLaunchSpeed()),
                        String.format(Locale.ROOT, "%.1f", stats.getSpread()))
                .withStyle(ChatFormatting.GRAY));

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
