package com.echobounce.registry;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.core.OrbStats;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.item.RuneItem;
import com.echobounce.rune.RuneDefinition;
import com.echobounce.rune.RuneRegistry;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashMap;
import java.util.Map;

public final class ModItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, EchoBounceOrbMod.MOD_ID);

    public static final RegistryObject<Item> CONSUMABLE_ORB = ITEMS.register("consumable_echo_orb",
            () -> new EchoBounceOrbItem(OrbStats.RecoveryMode.NONE, 2, new Item.Properties().stacksTo(16)));

    public static final RegistryObject<Item> APPRENTICE_ORB = ITEMS.register("apprentice_echo_orb",
            () -> new EchoBounceOrbItem(OrbStats.RecoveryMode.NONE, 3, new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> RESONANT_ORB = ITEMS.register("resonant_echo_orb",
            () -> new EchoBounceOrbItem(OrbStats.RecoveryMode.NONE, 4, new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> VOID_ORB = ITEMS.register("void_echo_orb",
            () -> new EchoBounceOrbItem(OrbStats.RecoveryMode.NONE, 5, new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BLANK_RUNE = ITEMS.register("blank_rune",
            () -> new Item(new Item.Properties().stacksTo(64)));

    public static final RegistryObject<Item> REPAIR_PEDESTAL = ITEMS.register("repair_pedestal",
            () -> new BlockItem(ModBlocks.REPAIR_PEDESTAL.get(), new Item.Properties()));

    public static final Map<String, RegistryObject<Item>> RUNE_ITEMS = new LinkedHashMap<>();

    static {
        for (RuneDefinition def : RuneRegistry.getAll()) {
            RUNE_ITEMS.put(def.id(), ITEMS.register("rune_" + def.id(),
                    () -> new RuneItem(def, new Item.Properties().stacksTo(16))));
        }
    }

    private ModItems() {}

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }
}
