package com.echobounce.rune;

import java.util.Locale;
import java.util.Set;

/**
 * Second-level rune taxonomy ("school") used for tooltips, icons, and grid borders.
 *
 * <p>A school is a purely descriptive label. It never restricts stacking; the only
 * stacking restriction is the rune's {@link RuneStackGroup}. This separation is what
 * prevents the old misconception that every rune in the same broad category is
 * mutually exclusive.</p>
 */
public enum RuneSubcategory {
    // MAIN
    IMPACT(RuneCategory.MAIN, 0xFF22D3EE, 0x22D3EE),                 // Electric Cyan
    MOTION(RuneCategory.MAIN, 0xFF60A5FA, 0x60A5FA),                 // Sky Blue
    TERRAIN(RuneCategory.MAIN, 0xFF14B8A6, 0x14B8A6),                // Deep Teal
    DEVICE(RuneCategory.MAIN, 0xFF818CF8, 0x818CF8),                 // Indigo
    LIFE(RuneCategory.MAIN, 0xFF10B981, 0x10B981),                   // Emerald

    // SUPPORT
    AMPLIFY(RuneCategory.SUPPORT, 0xFFFBBF24, 0xFBBF24),             // Amber
    MULTICAST(RuneCategory.SUPPORT, 0xFFFB923C, 0xFB923C),           // Orange
    SPLIT(RuneCategory.SUPPORT, 0xFFFDE047, 0xFDE047),               // Lemon
    HARVEST(RuneCategory.SUPPORT, 0xFFA3E635, 0xA3E635),             // Lime

    // Shared defensive school: SUPPORT + MODIFIER
    WARD(RuneCategory.SUPPORT, RuneCategory.MODIFIER, 0xFFF87171, 0xF87171), // Coral

    // MODIFIER
    KINETIC(RuneCategory.MODIFIER, 0xFF4ADE80, 0x4ADE80),            // Green
    PHASE(RuneCategory.MODIFIER, 0xFF94A3B8, 0x94A3B8),              // Slate
    RECOVERY(RuneCategory.MODIFIER, 0xFFF472B6, 0xF472B6),           // Pink

    // ECHO
    TRIGGER(RuneCategory.ECHO, 0xFFC084FC, 0xC084FC),                // Violet
    META(RuneCategory.ECHO, 0xFFE879F9, 0xE879F9);                   // Fuchsia

    private final Set<RuneCategory> roles;
    private final int argbColor;
    private final int rgbColor;

    RuneSubcategory(RuneCategory role, int argbColor, int rgbColor) {
        this(role, null, argbColor, rgbColor);
    }

    RuneSubcategory(RuneCategory role, RuneCategory secondRole, int argbColor, int rgbColor) {
        this.roles = secondRole == null ? Set.of(role) : Set.of(role, secondRole);
        this.argbColor = argbColor;
        this.rgbColor = rgbColor;
    }

    public boolean fits(RuneCategory category) {
        return roles.contains(category);
    }

    public Set<RuneCategory> getRoles() {
        return roles;
    }

    public int getArgbColor() {
        return argbColor;
    }

    public int getRgbColor() {
        return rgbColor;
    }

    public String getTranslationKey() {
        return "tooltip.echo_orb.rune.school." + name().toLowerCase(Locale.ROOT);
    }
}