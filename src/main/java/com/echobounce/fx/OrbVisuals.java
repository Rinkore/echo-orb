package com.echobounce.fx;

import com.echobounce.registry.ModItems;
import net.minecraft.world.item.ItemStack;

/** Presentation identity. Tier comes from the source item, not mutable orb stats. */
public final class OrbVisuals {
    public static final int CONSUMABLE = 0;
    public static final int APPRENTICE = 1;
    public static final int RESONANT = 2;
    public static final int VOID = 3;

    public enum Style {
        CONSUMABLE("consumable", 0xFF9D50, 0xFFF0AB, 1.15f),
        APPRENTICE("apprentice", 0x46DCC5, 0xD5FFF3, 1.0f),
        RESONANT("resonant", 0xB39BFF, 0xF4D6FF, 0.9f),
        VOID("void", 0xE77BDD, 0xBDDFFF, 0.78f);

        public final String path;
        public final int glow;
        public final int glint;
        public final float pitch;

        Style(String path, int glow, int glint, float pitch) {
            this.path = path;
            this.glow = glow;
            this.glint = glint;
            this.pitch = pitch;
        }
    }

    private OrbVisuals() {}

    public static int variantOf(ItemStack stack) {
        if (stack.isEmpty()) return APPRENTICE;
        if (stack.is(ModItems.CONSUMABLE_ORB.get())) return CONSUMABLE;
        if (stack.is(ModItems.RESONANT_ORB.get())) return RESONANT;
        if (stack.is(ModItems.VOID_ORB.get())) return VOID;
        return APPRENTICE;
    }

    public static Style style(int variant) {
        return switch (variant) {
            case CONSUMABLE -> Style.CONSUMABLE;
            case RESONANT -> Style.RESONANT;
            case VOID -> Style.VOID;
            default -> Style.APPRENTICE;
        };
    }
}
