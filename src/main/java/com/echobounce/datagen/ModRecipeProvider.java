package com.echobounce.datagen;

import com.echobounce.registry.ModItems;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.function.Consumer;

public class ModRecipeProvider extends RecipeProvider {

    public ModRecipeProvider(PackOutput output) {
        super(output);
    }

    @Override
    protected void buildRecipes(Consumer<FinishedRecipe> writer) {
        // Consumable Orb (NONE) x4
        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, ModItems.CONSUMABLE_ORB.get(), 4)
                .pattern(" A ")
                .pattern("ASA")
                .pattern(" R ")
                .define('A', Items.AMETHYST_SHARD)
                .define('S', Items.SLIME_BALL)
                .define('R', Items.REDSTONE)
                .unlockedBy("has_amethyst", has(Items.AMETHYST_SHARD))
                .save(writer);

        // Apprentice Orb (DROP)
        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, ModItems.APPRENTICE_ORB.get())
                .pattern("CAC")
                .pattern("AEA")
                .pattern("CSC")
                .define('C', Items.COPPER_INGOT)
                .define('A', Items.AMETHYST_SHARD)
                .define('E', Items.ENDER_PEARL)
                .define('S', Items.SLIME_BLOCK)
                .unlockedBy("has_ender_pearl", has(Items.ENDER_PEARL))
                .save(writer);

        // Blank Rune x4
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.BLANK_RUNE.get(), 4)
                .pattern(" L ")
                .pattern("SAS")
                .pattern(" L ")
                .define('L', Items.LAPIS_LAZULI)
                .define('S', Items.SMOOTH_STONE)
                .define('A', Items.AMETHYST_SHARD)
                .unlockedBy("has_amethyst", has(Items.AMETHYST_SHARD))
                .save(writer);

        // T1-T2 Main & Support Runes
        runeRecipe(writer, "shockwave", Items.GUNPOWDER);
        runeRecipe(writer, "precision_mine", Items.IRON_PICKAXE);
        runeRecipe(writer, "glimmer_beacon", Items.GLOWSTONE_DUST);
        runeRecipe(writer, "redstone_pulse", Items.REDSTONE_TORCH);
        runeRecipe(writer, "mechanical_toggle", Items.LEVER);
        runeRecipe(writer, "vitality_pulse", Items.BONE_MEAL);
        runeRecipe(writer, "magnet_pickup", Items.IRON_INGOT);
        runeRecipe(writer, "terrain_protect", Items.CLAY_BALL);
        runeRecipe(writer, "ally_exempt", Items.GOLDEN_APPLE);

        // Modifier Runes (including opposite pairs)
        runeRecipe(writer, "speed_boost", Items.SUGAR);
        runeRecipe(writer, "air_brake", Items.FEATHER);
        runeRecipe(writer, "precision_focus", Items.SPYGLASS);
        runeRecipe(writer, "mod_scatter", Items.FIREWORK_STAR);
        runeRecipe(writer, "mod_elasticity_up", Items.SLIME_BALL);
        runeRecipe(writer, "mod_elasticity_down", Items.WHITE_WOOL);
        runeRecipe(writer, "mod_gravity_up", Items.ANVIL);
        runeRecipe(writer, "mod_gravity_down", Items.PHANTOM_MEMBRANE);
        runeRecipe(writer, "mod_bounces_up", Items.COPPER_INGOT);
        runeRecipe(writer, "mod_bounces_down", Items.FLINT);
        runeRecipe(writer, "mod_hitbox_up", Items.PUFFERFISH);
        runeRecipe(writer, "mod_hitbox_down", Items.RABBIT_FOOT);
        runeRecipe(writer, "mod_recovery_drop", Items.COBBLESTONE);
        runeRecipe2(writer, "mod_recovery_destroy", Items.AMETHYST_SHARD, Items.GUNPOWDER);
        runeRecipe(writer, "mod_orb_immune", Items.GLASS);

        // T2 utility recipes
        runeRecipe2(writer, "singularity_pull", Items.ENDER_PEARL, Items.IRON_BLOCK);
        runeRecipe2(writer, "blink_teleport", Items.ENDER_PEARL, Items.AMETHYST_SHARD);
        runeRecipe2(writer, "grapple_pull", Items.FISHING_ROD, Items.SLIME_BALL);
        runeRecipe2(writer, "void_platform", Items.AMETHYST_BLOCK, Items.FEATHER);
        runeRecipe2(writer, "echo_radar", Items.SCULK, Items.GLOW_INK_SAC);
        runeRecipe2(writer, "area_harvest", Items.IRON_HOE, Items.WHEAT);
        runeRecipe2(writer, "sponge_absorb", Items.SPONGE, Items.PRISMARINE_SHARD);
        runeRecipe2(writer, "obsidian_condense", Items.BLUE_ICE, Items.MAGMA_CREAM);
        runeRecipe2(writer, "healing_wave", Items.GLISTERING_MELON_SLICE, Items.GHAST_TEAR);
        runeRecipe2(writer, "double_cast", Items.QUARTZ, Items.REPEATER);
        runeRecipe2(writer, "split_two", Items.PRISMARINE_CRYSTALS, Items.ARROW);
        runeRecipe2(writer, "trigger_on_hit", Items.TRIPWIRE_HOOK, Items.REDSTONE);
        runeRecipe2(writer, "trigger_timer", Items.CLOCK, Items.REDSTONE);
        runeRecipe(writer, "support_insulator", Items.WHITE_WOOL);
        runeRecipe(writer, "redstone_signal_sampler", Items.OBSERVER);
        runeRecipe2(writer, "support_relay", Items.REPEATER, Items.COPPER_INGOT);
        runeRecipe2(writer, "support_dir_up", Items.PISTON, Items.FEATHER);
        runeRecipe2(writer, "support_dir_down", Items.PISTON, Items.FLINT);
        runeRecipe2(writer, "support_dir_left", Items.PISTON, Items.STICK);
        runeRecipe2(writer, "support_dir_right", Items.PISTON, Items.ARROW);
        runeRecipe2(writer, "echo_counter", Items.CLOCK, Items.COMPARATOR);
        runeRecipe2(writer, "echo_threshold", Items.SUGAR, Items.COMPARATOR);
        runeRecipe2(writer, "redstone_entity_counter", Items.SCULK_SENSOR, Items.COMPARATOR);
        runeRecipe2(writer, "owner_homing", Items.COMPASS, Items.ENDER_PEARL);
        runeRecipe2(writer, "child_track_mother", Items.COMPASS, Items.AMETHYST_SHARD);
        runeRecipe2(writer, "mod_child_split", Items.ECHO_SHARD, Items.PRISMARINE_CRYSTALS);
        runeRecipe2(writer, "mod_recovery_tether", Items.LEAD, Items.ECHO_SHARD);
        runeRecipe2(writer, "mod_impact_lock", Items.COMPASS, Items.SCULK_SENSOR);
        runeRecipe2(writer, "mod_ore_filter", Items.IRON_ORE, Items.AMETHYST_SHARD);
    }

    private void runeRecipe(Consumer<FinishedRecipe> writer, String runeId, Item catalyst) {
        Item result = ModItems.RUNE_ITEMS.get(runeId).get();
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, result)
                .requires(ModItems.BLANK_RUNE.get())
                .requires(catalyst)
                .unlockedBy("has_blank_rune", has(ModItems.BLANK_RUNE.get()))
                .save(writer);
    }

    private void runeRecipe2(Consumer<FinishedRecipe> writer, String runeId, Item cat1, Item cat2) {
        Item result = ModItems.RUNE_ITEMS.get(runeId).get();
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, result)
                .requires(ModItems.BLANK_RUNE.get())
                .requires(cat1)
                .requires(cat2)
                .unlockedBy("has_blank_rune", has(ModItems.BLANK_RUNE.get()))
                .save(writer);
    }
}
