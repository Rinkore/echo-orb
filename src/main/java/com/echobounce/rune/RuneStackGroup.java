package com.echobounce.rune;

import java.util.Locale;

/**
 * The only axis that actually restricts stacking.
 *
 * <p>NONE means "not part of an exclusive group". RECOVERY/FLUID are global mode
 * groups (last installed rune wins). SPLIT is local to a MAIN rune's 3x3 support
 * neighborhood, so two split runes can coexist as long as they assist different
 * MAIN runes.</p>
 */
public enum RuneStackGroup {
    NONE("", false),
    RECOVERY("recovery", true),
    SPLIT("split", false),
    FLUID("fluid", true),
    TRACKING("tracking", true);

    private final String key;
    private final boolean global;

    RuneStackGroup(String key, boolean global) {
        this.key = key;
        this.global = global;
    }

    public boolean isExclusive() {
        return this != NONE;
    }

    public boolean isGlobal() {
        return global;
    }

    public String getTranslationKey() {
        return key.isEmpty() ? "" : "tooltip.echo_orb.rune.stack_group." + key;
    }

    public String getHintKey() {
        return key.isEmpty() ? "" : "tooltip.echo_orb.rune.stack_group." + key + ".hint";
    }

    public String getDebugName() {
        return key.isEmpty() ? "none" : key.toLowerCase(Locale.ROOT);
    }
}