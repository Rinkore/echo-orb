package com.echobounce.datagen;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.registry.ModItems;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.FrameType;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.data.ExistingFileHelper;
import net.minecraftforge.common.data.ForgeAdvancementProvider;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public class ModAdvancementProvider extends ForgeAdvancementProvider {

    public ModAdvancementProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries, ExistingFileHelper existingFileHelper) {
        super(output, registries, existingFileHelper, List.of(new EchoAdvancements()));
    }

    private static class EchoAdvancements implements AdvancementGenerator {

        @Override
        public void generate(HolderLookup.Provider registries, Consumer<Advancement> saver, ExistingFileHelper existingFileHelper) {
            Advancement root = Advancement.Builder.advancement()
                    .display(
                            ModItems.APPRENTICE_ORB.get(),
                            Component.translatable("advancement.echo_orb.root.title"),
                            Component.translatable("advancement.echo_orb.root.desc"),
                            new ResourceLocation("minecraft:textures/block/amethyst_block.png"),
                            FrameType.TASK,
                            true, true, false
                    )
                    .addCriterion("has_blank_or_orb", InventoryChangeTrigger.TriggerInstance.hasItems(ModItems.BLANK_RUNE.get()))
                    .save(saver, new ResourceLocation(EchoBounceOrbMod.MOD_ID, "root"), existingFileHelper);

            Advancement firstOrb = Advancement.Builder.advancement()
                    .parent(root)
                    .display(
                            ModItems.APPRENTICE_ORB.get(),
                            Component.translatable("advancement.echo_orb.first_orb.title"),
                            Component.translatable("advancement.echo_orb.first_orb.desc"),
                            null,
                            FrameType.TASK,
                            true, true, false
                    )
                    .addCriterion("has_apprentice_orb", InventoryChangeTrigger.TriggerInstance.hasItems(ModItems.APPRENTICE_ORB.get()))
                    .save(saver, new ResourceLocation(EchoBounceOrbMod.MOD_ID, "first_orb"), existingFileHelper);

            Advancement.Builder.advancement()
                    .parent(firstOrb)
                    .display(
                            ModItems.VOID_ORB.get(),
                            Component.translatable("advancement.echo_orb.void_orb.title"),
                            Component.translatable("advancement.echo_orb.void_orb.desc"),
                            null,
                            FrameType.CHALLENGE,
                            true, true, false
                    )
                    .addCriterion("has_void_orb", InventoryChangeTrigger.TriggerInstance.hasItems(ModItems.VOID_ORB.get()))
                    .save(saver, new ResourceLocation(EchoBounceOrbMod.MOD_ID, "void_orb"), existingFileHelper);
        }
    }
}
