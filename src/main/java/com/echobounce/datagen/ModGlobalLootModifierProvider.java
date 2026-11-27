package com.echobounce.datagen;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.loot.EchoOrbLootModifier;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.data.GlobalLootModifierProvider;
import net.minecraftforge.common.loot.LootTableIdCondition;

public class ModGlobalLootModifierProvider extends GlobalLootModifierProvider {

    public ModGlobalLootModifierProvider(PackOutput output) {
        super(output, EchoBounceOrbMod.MOD_ID);
    }

    @Override
    protected void start() {
        addLoot("mineshaft_orb_loot", "minecraft:chests/abandoned_mineshaft", 2, 0.25f, 0.55f);
        addLoot("dungeon_orb_loot", "minecraft:chests/simple_dungeon", 2, 0.30f, 0.60f);
        addLoot("desert_pyramid_orb_loot", "minecraft:chests/desert_pyramid", 2, 0.35f, 0.65f);
        addLoot("jungle_temple_orb_loot", "minecraft:chests/jungle_temple", 2, 0.35f, 0.65f);
        addLoot("stronghold_orb_loot", "minecraft:chests/stronghold_corridor", 3, 0.45f, 0.75f);
        addLoot("ancient_city_orb_loot", "minecraft:chests/ancient_city", 4, 0.60f, 0.90f);
        addLoot("end_city_orb_loot", "minecraft:chests/end_city_treasure", 4, 0.65f, 0.95f);
    }

    private void addLoot(String name, String tableId, int tier, float orbChance, float runeChance) {
        add(name, new EchoOrbLootModifier(
                new LootItemCondition[]{LootTableIdCondition.builder(new ResourceLocation(tableId)).build()},
                tier, orbChance, runeChance
        ));
    }
}
