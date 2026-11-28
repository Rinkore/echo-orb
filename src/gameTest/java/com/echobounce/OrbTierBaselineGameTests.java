package com.echobounce;

import com.echobounce.core.OrbStats;
import com.echobounce.entity.EchoBounceOrbEntity;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OrbTierBaselineGameTests {
    private static final String TEMPLATE = "acceptance_room";

    @GameTest(template = TEMPLATE)
    public static void freshOrbsUseTheirItemTierBallistics(GameTestHelper t) {
        var items = new EchoBounceOrbItem[]{
                (EchoBounceOrbItem) ModItems.CONSUMABLE_ORB.get(),
                (EchoBounceOrbItem) ModItems.APPRENTICE_ORB.get(),
                (EchoBounceOrbItem) ModItems.RESONANT_ORB.get(),
                (EchoBounceOrbItem) ModItems.VOID_ORB.get()
        };
        int[] bounces = {1, 1, 2, 2};
        float[] spread = {15f, 10f, 5f, 5f};
        float[] speeds = {0.9f, 1.0f, 1.1f, 1.25f};
        for (int i = 0; i < items.length; i++) {
            var stack = new ItemStack(items[i]);
            var stats = items[i].getOrCreateStats(stack);
            assertBallistics(t, stats, bounces[i], spread[i], speeds[i]);
            assertBallistics(t, OrbStats.fromItemStack(stack), bounces[i], spread[i], speeds[i]);
            t.assertTrue(stats.getGridSize() == i + 2 && stats.getDurability() == 1000
                            && stats.getRecoveryMode() == OrbStats.RecoveryMode.NONE,
                    "Fresh orbs must retain their backpack size, full durability and recovery defaults");
        }
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void oldOrbNormalizationPreservesBackpackAndDurability(GameTestHelper t) {
        var item = (EchoBounceOrbItem) ModItems.RESONANT_ORB.get();
        var stack = new ItemStack(item);
        var old = new OrbStats();
        old.setGridSize(5); // The saved grid cannot select the item's ballistic tier.
        old.setMaxDurability(1400);
        old.setDurability(917);
        old.setRecoveryMode(OrbStats.RecoveryMode.DROP);
        old.setRuneAt(21, "mod_bounces_up");
        var child = legacyOrb((EchoBounceOrbItem) ModItems.APPRENTICE_ORB.get(), 3, 641);
        old.setNestedOrbAt(23, child);
        old.setStoredItemAt(24, new ItemStack(Items.IRON_INGOT, 6));
        old.saveToItemStack(stack);
        var tag = stack.getOrCreateTag().getCompound(OrbStats.NBT_ROOT);
        tag.remove("GridSize"); // Capacity-only legacy backpacks must still load correctly.
        tag.putString("UnrelatedField", "keep");

        var updated = item.getOrCreateStats(stack);
        assertBallistics(t, updated, 2, 5f, 1.1f);
        t.assertTrue(updated.getGridSize() == 5 && updated.getMaxDurability() == 1400
                        && updated.getDurability() == 917 && updated.getRecoveryMode() == OrbStats.RecoveryMode.DROP,
                "Normalization must retain the saved backpack dimensions, durability and recovery mode");
        t.assertTrue("mod_bounces_up".equals(updated.getRuneAt(21))
                        && ItemStack.matches(updated.getNestedOrbAt(23), child)
                        && ItemStack.matches(updated.getStoredItemAt(24), new ItemStack(Items.IRON_INGOT, 6)),
                "Normalization must leave the original rune, nested orb and cargo intact");
        t.assertTrue("keep".equals(tag.getString("UnrelatedField")), "Unrelated NBT must not be rewritten");
        assertBallistics(t, OrbStats.fromItemStack(stack), 2, 5f, 1.1f);
        var once = stack.copy();
        item.getOrCreateStats(stack);
        t.assertTrue(ItemStack.matches(stack, once), "Normalization must be idempotent");
        t.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void dispenserAndNestedLaunchApplyEachItemsOwnBaseline(GameTestHelper t) {
        BlockPos source = new BlockPos(3, 4, 3);
        BlockPos floor = source.below(2);
        var dispenser = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.DOWN);
        t.setBlock(source, dispenser);
        t.setBlock(floor, Blocks.STONE);
        var sourcePos = t.absolutePos(source);
        var dispenserEntity = (DispenserBlockEntity) t.getBlockEntity(source);
        var host = legacyOrb((EchoBounceOrbItem) ModItems.VOID_ORB.get(), 5, 800);
        var hostStats = OrbStats.fromItemStack(host);
        hostStats.setRuneAt(1, "mod_bounces_up"); // Keep the host alive after spending a bounce on the nested orb.
        hostStats.setNestedOrbAt(0, legacyOrb((EchoBounceOrbItem) ModItems.RESONANT_ORB.get(), 4, 641));
        hostStats.saveToItemStack(host);
        dispenserEntity.setItem(0, host);

        dispenser.tick(t.getLevel(), sourcePos, t.getLevel().random);
        var area = new AABB(sourcePos).inflate(3);
        var launched = t.getLevel().getEntitiesOfClass(EchoBounceOrbEntity.class, area);
        t.assertTrue(dispenserEntity.getItem(0).isEmpty() && launched.size() == 1, "Dispenser must launch the legacy host once");
        var parent = launched.get(0);
        assertBallistics(t, parent.getStats(), 3, 5f, 1.25f);
        t.assertTrue(parent.getStats().getDurability() == 800 && Math.abs(parent.getDeltaMovement().length() - 1.25) < 1e-5,
                "The dispenser must launch at the Void speed with the original durability");

        var impact = t.absolutePos(floor);
        parent.setPos(impact.getX() + 0.5, impact.getY() + 1.2, impact.getZ() + 0.5);
        parent.setDeltaMovement(0, -1, 0);
        parent.tick();
        var nested = t.getLevel().getEntitiesOfClass(EchoBounceOrbEntity.class, area, orb -> orb != parent);
        t.assertTrue(nested.size() == 1, "The host's first bounce must launch the nested orb");
        var child = nested.get(0);
        float nestedSpeed = 1.1f * 0.95f;
        assertBallistics(t, child.getStats(), 2, 5f, nestedSpeed);
        t.assertTrue(child.getStats().getDurability() == 641 && Math.abs(child.getDeltaMovement().length() - nestedSpeed) < 1e-5,
                "The nested orb must launch from its own Resonant baseline after attenuation, not from the host's stats");
        child.discard();
        parent.discard();
        t.succeed();
    }

    private static ItemStack legacyOrb(EchoBounceOrbItem item, int gridSize, int durability) {
        var stack = new ItemStack(item);
        var stats = new OrbStats(); // Pre-rebalance generic ballistic values.
        stats.setGridSize(gridSize);
        stats.setDurability(durability);
        stats.saveToItemStack(stack);
        return stack;
    }

    private static void assertBallistics(GameTestHelper t, OrbStats stats, int bounces, float spread, float speed) {
        t.assertTrue(stats.getMaxBounces() == bounces && stats.getSpread() == spread
                        && Math.abs(stats.getLaunchSpeed() - speed) < 1e-5f,
                "Expected bounces/spread/speed " + bounces + "/" + spread + "/" + speed
                        + ", got " + stats.getMaxBounces() + "/" + stats.getSpread() + "/" + stats.getLaunchSpeed());
    }
}
