package com.echobounce;

import com.echobounce.core.OrbStats;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.menu.OrbBenchMenu;
import com.echobounce.registry.ModItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EchoOrbItemConservationGameTests {
    private static final String TEMPLATE = "acceptance_room";
    private static final int HOTBAR_MENU_START = OrbBenchMenu.MAX_RUNE_SLOTS + 27;

    @GameTest(template = TEMPLATE)
    public static void mainHandBenchKeepsItemsAndOriginalHotbarSlot(GameTestHelper t) {
        var player = t.makeMockSurvivalPlayer();
        var inv = player.getInventory();
        int originalSlot = 4;
        inv.selected = originalSlot;
        ItemStack host = new ItemStack(ModItems.APPRENTICE_ORB.get());
        Item childItem = ModItems.CONSUMABLE_ORB.get();
        ItemStack child = new ItemStack(childItem);
        t.assertTrue(child.getMaxStackSize() == 1, "Consumable orbs must stack to one");
        inv.setItem(originalSlot, host);
        inv.setItem(0, child);
        ItemStack offhand = new ItemStack(Items.TORCH, 3);
        inv.setItem(Inventory.SLOT_OFFHAND, offhand);
        var menu = new OrbBenchMenu(1, inv, OrbBenchMenu.hostSlotFor(inv, InteractionHand.MAIN_HAND), 3);
        int hostMenuSlot = HOTBAR_MENU_START + originalSlot;
        t.assertTrue(!menu.slots.get(hostMenuSlot).mayPickup(player), "Host slot must refuse pickup");
        menu.clicked(hostMenuSlot, 0, ClickType.PICKUP, player);
        menu.clicked(hostMenuSlot, 0, ClickType.THROW, player);
        menu.clicked(hostMenuSlot, 0, ClickType.SWAP, player);
        menu.clicked(hostMenuSlot, Inventory.SLOT_OFFHAND, ClickType.SWAP, player);
        t.assertTrue(menu.quickMoveStack(player, hostMenuSlot).isEmpty(), "Host cannot shift-move");
        t.assertTrue(menu.getCarried().isEmpty() && inv.getItem(originalSlot) == host && inv.getItem(0) == child
                        && inv.getItem(Inventory.SLOT_OFFHAND) == offhand,
                "A blocked click must not move the host or exchange the other stacks");

        inv.selected = 0;
        t.assertTrue(menu.stillValid(player), "Selecting another hotbar cell must not rebind the host");
        menu.clicked(HOTBAR_MENU_START, originalSlot, ClickType.SWAP, player);
        t.assertTrue(inv.getItem(originalSlot) == host && inv.getItem(0) == child,
                "The original hotbar key must stay blocked even after changing selection");
        t.assertTrue(!menu.quickMoveStack(player, HOTBAR_MENU_START).isEmpty(), "A smaller orb may enter the grid");
        t.assertTrue(inv.getItem(0).isEmpty(), "Transfer must consume the child stack from its inventory slot");
        t.assertTrue(inv.getItem(originalSlot) == host && OrbStats.fromItemStack(host).getNestedOrbAt(0).is(childItem),
                "Editing commits to the original host, not the presently selected slot");
        menu.removed(player);
        t.assertTrue(inv.getItem(originalSlot) == host && countInventory(inv, host.getItem()) == 1
                        && countInventory(inv, childItem) == 0
                        && OrbStats.fromItemStack(host).getNestedOrbAt(0).getCount() == 1
                        && inv.getItem(Inventory.SLOT_OFFHAND) == offhand && offhand.getCount() == 3,
                "Closing must leave exactly one parent and one socketed child, without duplicating or overwriting other stacks");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void offhandBenchRejectsSwapAndStaleWriteback(GameTestHelper t) {
        var player = t.makeMockSurvivalPlayer();
        var inv = player.getInventory();
        ItemStack host = new ItemStack(ModItems.APPRENTICE_ORB.get());
        Item runeItem = ModItems.RUNE_ITEMS.get("shockwave").get();
        ItemStack rune = new ItemStack(runeItem, 2);
        inv.setItem(Inventory.SLOT_OFFHAND, host);
        inv.setItem(0, rune);
        var menu = new OrbBenchMenu(1, inv, OrbBenchMenu.hostSlotFor(inv, InteractionHand.OFF_HAND), 3);
        player.containerMenu = menu;
        menu.clicked(HOTBAR_MENU_START, Inventory.SLOT_OFFHAND, ClickType.SWAP, player);
        menu.clicked(0, Inventory.SLOT_OFFHAND, ClickType.SWAP, player);
        t.assertTrue(inv.getItem(Inventory.SLOT_OFFHAND) == host && inv.getItem(0) == rune && menu.slots.get(0).getItem().isEmpty(),
                "F must not swap an offhand host with an inventory or grid cell");
        menu.clicked(HOTBAR_MENU_START, 0, ClickType.QUICK_MOVE, player);
        t.assertTrue(countInventory(inv, runeItem) == 0
                        && "shockwave".equals(OrbStats.fromItemStack(host).getRuneAt(0))
                        && "shockwave".equals(OrbStats.fromItemStack(host).getRuneAt(1)),
                "Both runes must be committed to the offhand host before it can be invalidated");
        ItemStack replacement = host.copy();
        inv.setItem(Inventory.SLOT_OFFHAND, replacement);
        inv.setItem(1, host);
        t.assertTrue(!menu.stillValid(player), "A value-identical copy is not the original bound stack");
        menu.clicked(0, 0, ClickType.PICKUP, player);
        t.assertTrue(player.containerMenu == player.inventoryMenu && menu.getCarried().isEmpty(),
                "An action on an invalidated menu must close it without returning stale grid items");
        ItemStack otherItem = new ItemStack(Items.STICK, 3);
        inv.setItem(Inventory.SLOT_OFFHAND, otherItem);
        menu.removed(player);
        t.assertTrue(inv.getItem(Inventory.SLOT_OFFHAND) == otherItem && otherItem.getCount() == 3
                        && inv.getItem(1) == host && countInventory(inv, host.getItem()) == 1
                        && countInventory(inv, runeItem) == 0
                        && "shockwave".equals(OrbStats.fromItemStack(host).getRuneAt(0))
                        && "shockwave".equals(OrbStats.fromItemStack(host).getRuneAt(1)),
                "A stale close must not replace the offhand item or duplicate socketed runes");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void anvilRejectsLegacyStackedOrbs(GameTestHelper t) {
        var player = t.makeMockSurvivalPlayer();
        var item = (EchoBounceOrbItem) ModItems.CONSUMABLE_ORB.get();
        var single = new ItemStack(item);
        OrbStats stats = item.getOrCreateStats(single);
        stats.setDurability(stats.getMaxDurability() - 1);
        stats.saveToItemStack(single);
        var stacked = single.copy();
        stacked.setCount(2);
        var reagent = new ItemStack(Items.AMETHYST_SHARD);
        var blocked = new AnvilUpdateEvent(stacked, reagent, "", 0, player);
        EchoBounceOrbItem.onAnvilUpdate(blocked);
        t.assertTrue(blocked.getOutput().isEmpty(), "A legacy multi-orb stack must not produce a repair output");
        var allowed = new AnvilUpdateEvent(single, reagent, "", 0, player);
        EchoBounceOrbItem.onAnvilUpdate(allowed);
        t.assertTrue(allowed.getOutput().getCount() == 1 && allowed.getMaterialCost() == 1,
                "Repair with one orb and one shard must still work");
        t.succeed();
    }

    private static int countInventory(Inventory inv, Item item) {
        int count = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }
}
