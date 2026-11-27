package com.echobounce.datagen;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.item.RuneItem;
import com.echobounce.registry.ModItems;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.client.model.generators.ItemModelProvider;
import net.minecraftforge.common.data.ExistingFileHelper;
import net.minecraftforge.registries.RegistryObject;

public class ModItemModelProvider extends ItemModelProvider {

    public ModItemModelProvider(PackOutput output, ExistingFileHelper exFileHelper) {
        super(output, EchoBounceOrbMod.MOD_ID, exFileHelper);
    }

    @Override
    protected void registerModels() {
        basicItem(ModItems.CONSUMABLE_ORB.get());
        basicItem(ModItems.APPRENTICE_ORB.get());
        basicItem(ModItems.RESONANT_ORB.get());
        basicItem(ModItems.VOID_ORB.get());
        basicItem(ModItems.BLANK_RUNE.get());

        for (RegistryObject<Item> entry : ModItems.RUNE_ITEMS.values()) {
            String path = entry.getId().getPath();
            withExistingParent(path, mcLoc("item/generated"))
                    .texture("layer0", new ResourceLocation(EchoBounceOrbMod.MOD_ID, "item/" + path));
        }
    }
}
