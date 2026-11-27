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
            RuneItem rune = (RuneItem) entry.get();
            String texName = switch (rune.getDefinition().category()) {
                case MAIN -> "rune_active";
                case SUPPORT -> "rune_modifier";
                case MODIFIER -> "rune_trigger";
                case ECHO -> "rune_multicast";
            };
            withExistingParent(entry.getId().getPath(), mcLoc("item/generated"))
                    .texture("layer0", new ResourceLocation(EchoBounceOrbMod.MOD_ID, "item/" + texName));
        }
    }
}
