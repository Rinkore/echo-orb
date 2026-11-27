package com.echobounce.item;

import com.echobounce.rune.RuneDefinition;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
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
        // School color is the fine-grained visual identity; the role color remains in the tooltip.
        return Component.translatable(definition.getTranslationKey())
                .withStyle(style -> style.withColor(definition.subcategory().getRgbColor()));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(definition.category().getTranslationKey())
                .withStyle(style -> style.withColor(definition.category().getRgbColor()))
                .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.translatable(definition.getSchoolTranslationKey())
                        .withStyle(style -> style.withColor(definition.subcategory().getRgbColor()))));

        tooltip.add(Component.translatable("tooltip.echo_orb.rune.meta",
                        definition.tier(), definition.durabilityCost())
                .withStyle(ChatFormatting.GRAY));

        MutableComponent stackLine = switch (definition.stackRule()) {
            case STACKABLE -> Component.translatable("tooltip.echo_orb.rune.stack.stackable");
            case UNIQUE_BY_NAME -> Component.translatable("tooltip.echo_orb.rune.stack.unique_name");
            case UNIQUE_BY_TYPE -> Component.translatable("tooltip.echo_orb.rune.stack.unique_group",
                    Component.translatable(definition.stackGroup().getTranslationKey()),
                    Component.translatable(definition.stackGroup().getHintKey()));
        };
        tooltip.add(stackLine.withStyle(definition.stackable() ? ChatFormatting.GREEN : ChatFormatting.RED));
        tooltip.add(Component.translatable(definition.getDescriptionKey())
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
