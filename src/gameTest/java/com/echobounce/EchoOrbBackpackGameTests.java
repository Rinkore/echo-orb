package com.echobounce;

import com.echobounce.core.OrbStats;
import com.echobounce.menu.OrbBenchMenu;
import com.echobounce.registry.ModItems;
import com.echobounce.rune.RuneRegistry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EchoOrbBackpackGameTests {
    private static final int HOTBAR = OrbBenchMenu.MAX_RUNE_SLOTS + 27;

    @GameTest(template = "acceptance_room")
    public static void storageRuneEnablesStackingAndPreservesCargo(GameTestHelper t) {
        var player = t.makeMockSurvivalPlayer();
        var inventory = player.getInventory();
        var host = new ItemStack(ModItems.APPRENTICE_ORB.get());
        var storageRune = ModItems.RUNE_ITEMS.get(RuneRegistry.BACKPACK_STORAGE).get();
        inventory.setItem(0, host);
        var menu = new OrbBenchMenu(1, inventory, 0, 3);

        ItemStack named = new ItemStack(Items.SNOWBALL, 12);
        named.setHoverName(Component.literal("Cargo"));
        inventory.setItem(1, named.copy());
        menu.clicked(HOTBAR + 1, 0, ClickType.QUICK_MOVE, player);
        t.assertTrue(inventory.getItem(1).getCount() == 12 && menu.slots.get(0).getItem().isEmpty(),
                "Ordinary items must not enter the backpack without the rune");
        menu.setCarried(new ItemStack(storageRune, 2));
        menu.clicked(0, 0, ClickType.PICKUP, player);
        t.assertTrue(menu.getCarried().getCount() == 1 && menu.slots.get(0).getItem().getCount() == 1,
                "Runes must still occupy single-item sockets");
        menu.setCarried(ItemStack.EMPTY);
        t.assertTrue(!menu.slots.get(1).mayPlace(new ItemStack(Items.SHULKER_BOX))
                        && !menu.slots.get(1).mayPlace(new ItemStack(ModItems.APPRENTICE_ORB.get()))
                        && menu.slots.get(1).mayPlace(new ItemStack(ModItems.CONSUMABLE_ORB.get())),
                "Storage must preserve container and child-orb restrictions");

        menu.clicked(HOTBAR + 1, 0, ClickType.QUICK_MOVE, player);
        inventory.setItem(1, named.copyWithCount(8));
        menu.clicked(HOTBAR + 1, 0, ClickType.QUICK_MOVE, player);
        menu.setCarried(new ItemStack(Items.SNOWBALL, 5));
        menu.clicked(3, 0, ClickType.PICKUP, player);
        t.assertTrue(inventory.getItem(1).isEmpty() && menu.getCarried().isEmpty(),
                "Both shift-click and cursor insertion should move the input stacks");
        OrbStats stats = OrbStats.fromItemStack(host);
        t.assertTrue(ItemStack.isSameItemSameTags(named, stats.getStoredItemAt(1))
                        && stats.getStoredItemAt(1).getCount() == 16 && stats.getStoredItemAt(2).getCount() == 4
                        && stats.getStoredItemAt(3).getCount() == 5 && !stats.getStoredItemAt(3).hasCustomHoverName()
                        && stats.getRuneAt(1).isEmpty() && stats.getNestedOrbAt(1).isEmpty(),
                "Cargo must persist its count and tags, respect the item's stack limit, and stay out of the program");

        menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
        menu.removed(player);
        var reopened = new OrbBenchMenu(2, inventory, 0, 3);
        t.assertTrue(reopened.slots.get(1).getItem().getCount() == 16 && reopened.slots.get(2).getItem().getCount() == 4
                        && !reopened.slots.get(2).mayPlace(named),
                "Cargo must survive reopening with no rune, but not accept more items");
        inventory.setItem(1, named.copyWithCount(2));
        reopened.clicked(HOTBAR + 1, 0, ClickType.QUICK_MOVE, player);
        t.assertTrue(inventory.getItem(1).getCount() == 2 && reopened.slots.get(2).getItem().getCount() == 4,
                "Without the rune, shift-click must not merge even into an existing stack");
        reopened.clicked(2, 0, ClickType.PICKUP, player);
        t.assertTrue(ItemStack.isSameItemSameTags(named, reopened.getCarried()) && reopened.getCarried().getCount() == 4
                        && OrbStats.fromItemStack(host).getStoredItemAt(2).isEmpty(),
                "Cargo must be withdrawable and removed from the writeback immediately");
        t.succeed();
    }
}
