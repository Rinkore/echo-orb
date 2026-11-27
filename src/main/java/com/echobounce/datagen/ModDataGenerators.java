package com.echobounce.datagen;

import com.echobounce.EchoBounceOrbMod;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.DataGenerator;
import net.minecraft.data.PackOutput;
import net.minecraftforge.common.data.ExistingFileHelper;
import net.minecraftforge.data.event.GatherDataEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.CompletableFuture;

@Mod.EventBusSubscriber(modid = EchoBounceOrbMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ModDataGenerators {

    private ModDataGenerators() {}

    @SubscribeEvent
    public static void gatherData(GatherDataEvent event) {
        DataGenerator gen = event.getGenerator();
        PackOutput output = gen.getPackOutput();
        ExistingFileHelper efh = event.getExistingFileHelper();
        CompletableFuture<HolderLookup.Provider> lookup = event.getLookupProvider();

        gen.addProvider(event.includeServer(), new ModRecipeProvider(output));
        gen.addProvider(event.includeServer(), new ModLootTableProvider(output));
        gen.addProvider(event.includeServer(), new ModGlobalLootModifierProvider(output));
        gen.addProvider(event.includeServer(), new ModAdvancementProvider(output, lookup, efh));

        ModTagProviders.Blocks blockTags = new ModTagProviders.Blocks(output, lookup, efh);
        gen.addProvider(event.includeServer(), blockTags);
        gen.addProvider(event.includeServer(), new ModTagProviders.Items(output, lookup, blockTags.contentsGetter(), efh));

        gen.addProvider(event.includeClient(), new ModBlockStateProvider(output, efh));
        gen.addProvider(event.includeClient(), new ModItemModelProvider(output, efh));
    }
}
