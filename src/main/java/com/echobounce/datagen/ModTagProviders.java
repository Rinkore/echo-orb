package com.echobounce.datagen;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.registry.ModCreativeTabs;
import com.echobounce.registry.ModItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.ItemTagsProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.data.BlockTagsProvider;
import net.minecraftforge.common.data.ExistingFileHelper;
import com.echobounce.rune.RuneRegistry;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

public final class ModTagProviders {

    public static final TagKey<Item> ORBS_TAG = ItemTags.create(new ResourceLocation(EchoBounceOrbMod.MOD_ID, "orbs"));
    public static final TagKey<Item> RUNES_TAG = ItemTags.create(new ResourceLocation(EchoBounceOrbMod.MOD_ID, "runes"));

    public static class Blocks extends BlockTagsProvider {
        public Blocks(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, @Nullable ExistingFileHelper existingFileHelper) {
            super(output, lookupProvider, EchoBounceOrbMod.MOD_ID, existingFileHelper);
        }

        @Override
        protected void addTags(HolderLookup.Provider provider) {
            // No block tags required
        }
    }

    public static class Items extends ItemTagsProvider {
        public Items(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider,
                     CompletableFuture<TagLookup<Block>> blockTags, @Nullable ExistingFileHelper existingFileHelper) {
            super(output, lookupProvider, blockTags, EchoBounceOrbMod.MOD_ID, existingFileHelper);
        }

        @Override
        protected void addTags(HolderLookup.Provider provider) {
            tag(ORBS_TAG).add(
                    ModItems.CONSUMABLE_ORB.get(),
                    ModItems.APPRENTICE_ORB.get(),
                    ModItems.RESONANT_ORB.get(),
                    ModItems.VOID_ORB.get()
            );
            IntrinsicTagAppender<Item> runesTag = tag(RUNES_TAG).add(ModItems.BLANK_RUNE.get());
            ModItems.RUNE_ITEMS.forEach((id, entry) -> {
                if (!RuneRegistry.isEnabled(id)) return;
                var def = RuneRegistry.get(id);
                var item = entry.get();
                runesTag.add(item);
                tag(ItemTags.create(ModCreativeTabs.categoryTag(def.category()))).add(item);
                var school = ModCreativeTabs.schoolTag(null, def.subcategory());
                tag(ItemTags.create(school)).add(item);
                var scopedSchool = ModCreativeTabs.schoolTag(def.category(), def.subcategory());
                if (!school.equals(scopedSchool)) tag(ItemTags.create(scopedSchool)).add(item);
            });
        }
    }
}
