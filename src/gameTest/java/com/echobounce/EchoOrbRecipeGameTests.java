package com.echobounce;

import com.echobounce.datagen.ModTagProviders;
import com.echobounce.menu.OrbBenchMenu;
import com.echobounce.registry.ModItems;
import com.echobounce.rune.RuneRegistry;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EchoOrbRecipeGameTests {
    private static final String TEMPLATE = "acceptance_room";

    @GameTest(template = TEMPLATE)
    public static void generatedShapelessInputsAreUnique(GameTestHelper t) {
        // Key each ingredient by accepted items and each recipe by a multiset of those keys.
        // This ignores ingredient/alternative order without collapsing repeated ingredients.
        Map<Map<Set<Item>, Integer>, ResourceLocation> byInputs = new HashMap<>();
        var recipes = t.getLevel().getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING);
        for (var recipe : recipes) {
            if (!(recipe instanceof ShapelessRecipe) || !EchoBounceOrbMod.MOD_ID.equals(recipe.getId().getNamespace())) {
                continue;
            }
            Map<Set<Item>, Integer> inputs = new HashMap<>();
            for (var ingredient : recipe.getIngredients()) {
                t.assertTrue(ingredient.isSimple(), "Unexpected non-item-based ingredient in " + recipe.getId());
                Set<Item> accepted = Arrays.stream(ingredient.getItems()).map(ItemStack::getItem)
                        .collect(Collectors.toSet());
                t.assertTrue(!accepted.isEmpty(), "Empty ingredient in " + recipe.getId());
                inputs.merge(accepted, 1, Integer::sum);
            }
            ResourceLocation previous = byInputs.putIfAbsent(inputs, recipe.getId());
            t.assertTrue(previous == null, "Duplicate shapeless inputs: " + previous + " and " + recipe.getId());
        }
        t.assertTrue(!byInputs.isEmpty(), "Expected to load generated Echo Orb shapeless recipes");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void generatedRuneRecipesCraftAndDeprecatedRecipesAreAbsent(GameTestHelper t) {
        assertCraftsRune(t, "support_insulator", Items.CLAY_BALL);
        assertCraftsRune(t, "mod_elasticity_down", Items.WHITE_WOOL);
        assertCraftsRune(t, "terrain_protect", Items.BRICK);
        assertCraftsRune(t, "owner_homing", Items.COMPASS, Items.ENDER_PEARL);
        assertCraftsRune(t, "child_track_mother", Items.COMPASS, Items.AMETHYST_SHARD);
        assertCraftsRune(t, "mod_child_split", Items.ECHO_SHARD, Items.PRISMARINE_CRYSTALS);

        for (String id : List.of("material_sensor", "mod_hitbox_up", "mod_hitbox_down",
                "support_dir_up", "support_dir_down", "support_dir_left", "support_dir_right", "support_overload_core",
                "time_slow", "excavate_3x3", "healing_wave")) {
            t.assertTrue(RuneRegistry.exists(id) && !RuneRegistry.isEnabled(id),
                    "Deprecated rune ID must remain registered but disabled: " + id);
            t.assertTrue(!RuneRegistry.getRuneIdsByTierRange(1, 4).contains(id)
                            && !RuneRegistry.getRuneIdsByMaxTier(4).contains(id), "Deprecated rune in loot pool: " + id);
            t.assertTrue(!new ItemStack(ModItems.RUNE_ITEMS.get(id).get()).is(ModTagProviders.RUNES_TAG),
                    "Deprecated rune present in enabled item tag: " + id);
            t.assertTrue(t.getLevel().getRecipeManager().byKey(runeRecipeId(id)).isEmpty(),
                    "Deprecated rune recipe still loads: " + id);
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void consumableRecipeMakesOneProgrammableOrb(GameTestHelper t) {
        var level = t.getLevel();
        var slots = NonNullList.withSize(4, ItemStack.EMPTY);
        slots.set(0, new ItemStack(Items.AMETHYST_SHARD));
        slots.set(1, new ItemStack(Items.SLIME_BALL));
        slots.set(3, new ItemStack(Items.REDSTONE));
        var grid = new TransientCraftingContainer(null, 2, 2, slots);
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        t.assertTrue(recipe.getId().equals(new ResourceLocation(EchoBounceOrbMod.MOD_ID, "consumable_echo_orb")),
                "One of each ingredient should match the consumable orb recipe in a 2×2 grid");
        ItemStack crafted = recipe.assemble(grid, level.registryAccess());
        t.assertTrue(crafted.is(ModItems.CONSUMABLE_ORB.get()) && crafted.getCount() == 1,
                "The crafting output must be exactly one orb");

        // A detached server-side player uses the real item/menu path; discard outbound packets.
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(java.util.UUID.randomUUID(), "orb-recipe-test"));
        var connection = new Connection(PacketFlow.SERVERBOUND) {
            @Override
            public void send(Packet<?> packet) { }
        };
        new ServerGamePacketListenerImpl(level.getServer(), connection, player);
        player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
        player.setShiftKeyDown(true);
        var result = crafted.getItem().use(level, player, InteractionHand.MAIN_HAND);
        t.assertTrue(result.getResult().consumesAction() && player.containerMenu instanceof OrbBenchMenu menu
                        && menu.getGridSize() == 2 && menu.isBoundHost(crafted),
                "Sneak-right-click must open the programming menu on the unmodified crafting output");
        player.doCloseContainer();
        t.succeed();
    }

    private static void assertCraftsRune(GameTestHelper t, String id, Item... catalysts) {
        var level = t.getLevel();
        var slots = NonNullList.withSize(9, ItemStack.EMPTY);
        // Put the blank rune last and separate the catalysts to exercise shapeless matching.
        slots.set(8, new ItemStack(ModItems.BLANK_RUNE.get()));
        for (int i = 0; i < catalysts.length; i++) {
            slots.set(i * 2, new ItemStack(catalysts[i]));
        }
        var grid = new TransientCraftingContainer(null, 3, 3, slots);
        var matches = level.getRecipeManager().getRecipesFor(RecipeType.CRAFTING, grid, level);
        var expectedId = runeRecipeId(id);
        t.assertTrue(matches.size() == 1 && matches.get(0).getId().equals(expectedId),
                "Expected only " + expectedId + " to match, got " + matches.stream().map(Recipe::getId).toList());
        var result = matches.get(0).assemble(grid, level.registryAccess());
        t.assertTrue(result.is(ModItems.RUNE_ITEMS.get(id).get()) && result.getCount() == 1,
                "Wrong crafting result for " + expectedId);
    }

    private static ResourceLocation runeRecipeId(String id) {
        return new ResourceLocation(EchoBounceOrbMod.MOD_ID, "rune_" + id);
    }
}
