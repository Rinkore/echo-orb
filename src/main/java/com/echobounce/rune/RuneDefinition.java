package com.echobounce.rune;

/**
 * Immutable metadata definition for a programmable rune.
 *
 * <p>The definition separates three concepts that used to be conflated in the UI:</p>
 * <ul>
 *     <li>{@link RuneCategory} - broad role (MAIN/SUPPORT/MODIFIER/ECHO). Does not restrict stacking.</li>
 *     <li>{@link RuneSubcategory} - finer functional school with its own color. Does not restrict stacking.</li>
 *     <li>{@link RuneStackGroup} - the actual exclusive group, used together with {@link StackRule}.</li>
 * </ul>
 */
public record RuneDefinition(
        String id,
        RuneCategory category,
        RuneSubcategory subcategory,
        int durabilityCost,
        int tier,
        int extraDraws,
        boolean consumesSlotInBlock,
        StackRule stackRule,
        RuneStackGroup stackGroup
) {
    public RuneDefinition {
        if (!subcategory.fits(category)) {
            throw new IllegalArgumentException("Rune " + id + " uses school " + subcategory
                    + " which does not belong to role " + category);
        }
        if ((stackRule == StackRule.UNIQUE_BY_TYPE) != stackGroup.isExclusive()) {
            throw new IllegalArgumentException("Rune " + id + " must define an exclusive stack group "
                    + "if and only if its stack rule is UNIQUE_BY_TYPE");
        }
    }

    public enum StackRule {
        STACKABLE,
        UNIQUE_BY_NAME,
        UNIQUE_BY_TYPE
    }

    public boolean stackable() {
        return stackRule == StackRule.STACKABLE;
    }

    /**
     * True when two copies conflict regardless of grid position (same name, or the
     * same global exclusive group such as RECOVERY/FLUID). Split conflicts are local
     * to the runes that can reach one MAIN (directly or by relays), as described by the tooltip.
     */
    public boolean conflictsGloballyWith(RuneDefinition other) {
        if (other == null) {
            return false;
        }
        return switch (stackRule) {
            case STACKABLE -> false;
            case UNIQUE_BY_NAME -> id.equals(other.id);
            case UNIQUE_BY_TYPE -> other.stackRule() == StackRule.UNIQUE_BY_TYPE
                    && stackGroup.isGlobal()
                    && stackGroup == other.stackGroup();
        };
    }

    public String getTranslationKey() {
        return "rune.echo_orb." + id;
    }

    public String getDescriptionKey() {
        return "rune.echo_orb." + id + ".desc";
    }

    public String getSchoolTranslationKey() {
        return subcategory.getTranslationKey();
    }
}