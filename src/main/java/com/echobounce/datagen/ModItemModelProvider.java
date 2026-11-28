package com.echobounce.datagen;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.registry.ModItems;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.client.model.generators.ItemModelProvider;
import net.minecraftforge.client.model.generators.ModelFile;
import net.minecraftforge.common.data.ExistingFileHelper;
import net.minecraftforge.registries.RegistryObject;

public class ModItemModelProvider extends ItemModelProvider {

    public ModItemModelProvider(PackOutput output, ExistingFileHelper exFileHelper) {
        super(output, EchoBounceOrbMod.MOD_ID, exFileHelper);
    }

    @Override
    protected void registerModels() {
        orbItem(ModItems.CONSUMABLE_ORB);
        orbItem(ModItems.APPRENTICE_ORB);
        orbItem(ModItems.RESONANT_ORB);
        orbItem(ModItems.VOID_ORB);
        basicItem(ModItems.BLANK_RUNE.get());

        for (RegistryObject<Item> entry : ModItems.RUNE_ITEMS.values()) {
            String path = entry.getId().getPath();
            withExistingParent(path, mcLoc("item/generated"))
                    .texture("layer0", new ResourceLocation(EchoBounceOrbMod.MOD_ID, "item/" + path));
        }
    }

    private void orbItem(RegistryObject<Item> entry) {
        ResourceLocation id = entry.getId();
        String path = id.getPath();
        getBuilder(path)
                .parent(new ModelFile.UncheckedModelFile(new ResourceLocation(id.getNamespace(), "item/echo_orb_base")))
                .texture("layer0", new ResourceLocation(id.getNamespace(), "item/" + path));
    }
}
