package com.echobounce.rune;

/**
 * Immutable metadata definition for a programmable rune.
 */
public record RuneDefinition(
        String id,
        RuneCategory category,
        float resonanceCost,
        int tier,
        int extraDraws,
        boolean consumesSlotInBlock,
        boolean stackable
) {
    public String getTranslationKey() {
        return "rune.echo_orb." + id;
    }

    public String getDescriptionKey() {
        return "rune.echo_orb." + id + ".desc";
    }
}
