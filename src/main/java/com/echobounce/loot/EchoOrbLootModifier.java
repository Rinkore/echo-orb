package com.echobounce.loot;

import com.echobounce.core.OrbStats;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.registry.ModItems;
import com.echobounce.rune.RuneRegistry;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Injects randomized RETURN/TELEPORT orbs and T3-T4 advanced runes into structure chests.
 */
public class EchoOrbLootModifier extends LootModifier {

    public static final Codec<EchoOrbLootModifier> CODEC = RecordCodecBuilder.create(inst ->
            codecStart(inst).and(
                    inst.group(
                            Codec.INT.fieldOf("tier").forGetter(m -> m.tier),
                            Codec.FLOAT.fieldOf("orb_chance").forGetter(m -> m.orbChance),
                            Codec.FLOAT.fieldOf("rune_chance").forGetter(m -> m.runeChance)
                    )
            ).apply(inst, EchoOrbLootModifier::new));

    private final int tier;
    private final float orbChance;
    private final float runeChance;

    public EchoOrbLootModifier(LootItemCondition[] conditionsIn, int tier, float orbChance, float runeChance) {
        super(conditionsIn);
        this.tier = tier;
        this.orbChance = orbChance;
        this.runeChance = runeChance;
    }

    @Override
    protected @NotNull ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        RandomSource random = context.getRandom();

        if (random.nextFloat() < orbChance) {
            boolean isTeleport = tier >= 3 && random.nextFloat() < 0.45f;
            Item orbItem = isTeleport ? ModItems.VOID_ORB.get() : ModItems.RESONANT_ORB.get();
            ItemStack stack = new ItemStack(orbItem);
            OrbStats stats = OrbStats.createRandomTiered(random, tier,
                    isTeleport ? OrbStats.RecoveryMode.TELEPORT : OrbStats.RecoveryMode.RETURN);
            stats.saveToItemStack(stack);
            generatedLoot.add(stack);
        }

        if (random.nextFloat() < runeChance) {
            List<String> pool = RuneRegistry.getRuneIdsByTierRange(Math.max(2, tier - 1), 4);
            if (!pool.isEmpty()) {
                String id = pool.get(random.nextInt(pool.size()));
                RegistryObject<Item> itemObj = ModItems.RUNE_ITEMS.get(id);
                if (itemObj != null) {
                    generatedLoot.add(new ItemStack(itemObj.get()));
                }
            }
        }

        return generatedLoot;
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
