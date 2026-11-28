package com.echobounce.registry;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.rune.RuneCategory;
import com.echobounce.rune.RuneDefinition;
import com.echobounce.rune.RuneRegistry;
import com.echobounce.rune.RuneSubcategory;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import java.util.Comparator;
import java.util.Locale;

/** A single native creative tab; role and school filters are item tags, not more tabs. */
public final class ModCreativeTabs {
    private static final int SEARCH_WIDTH = 65;
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, EchoBounceOrbMod.MOD_ID);

    public static final RegistryObject<CreativeModeTab> MAIN_TAB = TABS.register("main_tab",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.echo_orb.main"))
                    .icon(() -> new ItemStack(ModItems.RESONANT_ORB.get()))
                    .withSearchBar(SEARCH_WIDTH)
                    .hideTitle()
                    .displayItems((params, output) -> {
                        output.accept(ModItems.CONSUMABLE_ORB.get());
                        output.accept(ModItems.APPRENTICE_ORB.get());
                        output.accept(ModItems.RESONANT_ORB.get());
                        output.accept(ModItems.VOID_ORB.get());
                        output.accept(ModItems.BLANK_RUNE.get());
                        output.accept(ModItems.REPAIR_PEDESTAL.get());
                        RuneRegistry.getAll().stream()
                                .filter(def -> RuneRegistry.isEnabled(def.id()))
                                .sorted(Comparator.comparing(RuneDefinition::category)
                                        .thenComparing(RuneDefinition::subcategory))
                                .forEach(def -> output.accept(ModItems.RUNE_ITEMS.get(def.id()).get()));
                    })
                    .build());

    public static ResourceLocation categoryTag(RuneCategory category) {
        return id("category/" + category.name().toLowerCase(Locale.ROOT));
    }

    public static ResourceLocation schoolTag(RuneCategory category, RuneSubcategory school) {
        String path = "school/" + school.name().toLowerCase(Locale.ROOT);
        return id(category == null || school.getRoles().size() == 1 ? path
                : path + "/" + category.name().toLowerCase(Locale.ROOT));
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(EchoBounceOrbMod.MOD_ID, "runes/" + path);
    }

    private ModCreativeTabs() {}

    public static void register(IEventBus bus) {
        TABS.register(bus);
    }
}
