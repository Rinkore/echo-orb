package com.echobounce.registry;

import com.echobounce.EchoBounceOrbMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class ModCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, EchoBounceOrbMod.MOD_ID);

    public static final RegistryObject<CreativeModeTab> MAIN_TAB = TABS.register("main_tab",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.echo_orb.main"))
                    .icon(() -> new ItemStack(ModItems.RESONANT_ORB.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModItems.CONSUMABLE_ORB.get());
                        output.accept(ModItems.APPRENTICE_ORB.get());
                        output.accept(ModItems.RESONANT_ORB.get());
                        output.accept(ModItems.VOID_ORB.get());
                        output.accept(ModItems.BLANK_RUNE.get());
                        for (RegistryObject<Item> runeItem : ModItems.RUNE_ITEMS.values()) {
                            output.accept(runeItem.get());
                        }
                    })
                    .build());

    private ModCreativeTabs() {}

    public static void register(IEventBus bus) {
        TABS.register(bus);
    }
}
