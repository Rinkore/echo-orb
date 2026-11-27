package com.echobounce.item;

import com.echobounce.rune.RuneDefinition;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Item representation of a programmable rune.
 */
public class RuneItem extends Item {

    private final RuneDefinition definition;

    public RuneItem(RuneDefinition definition, Properties properties) {
        super(properties);
        this.definition = definition;
    }

    public RuneDefinition getDefinition() {
        return definition;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(definition.getTranslationKey())
                .withStyle(style -> style.withColor(definition.category().getRgbColor()));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.echo_orb.rune.category." + definition.category().name().toLowerCase())
                .withStyle(style -> style.withColor(definition.category().getRgbColor())));
        tooltip.add(Component.translatable("tooltip.echo_orb.rune.cost", String.format("%.0f", definition.resonanceCost()))
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.echo_orb.rune.tier", definition.tier())
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(definition.stackable()
                        ? "tooltip.echo_orb.rune.stackable.yes"
                        : "tooltip.echo_orb.rune.stackable.no")
                .withStyle(definition.stackable() ? ChatFormatting.GREEN : ChatFormatting.RED));
        tooltip.add(Component.translatable(definition.getDescriptionKey())
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
