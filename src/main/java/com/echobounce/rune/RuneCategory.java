package com.echobounce.rune;

/**
 * Four simplified rune categories for backpack-style orb programming:
 * - MAIN: Produces actual world/entity effects.
 * - SUPPORT: Enhances or splits MAIN runes.
 * - MODIFIER: Modifies the orb's physical/resonance/recovery attributes (allows opposite effects).
 * - ECHO: Triggered when an assisted MAIN rune fires.
 */
public enum RuneCategory {
    MAIN(0xFF38BDF8, 0x38BDF8),       // Sky Cyan
    SUPPORT(0xFFF59E0B, 0xF59E0B),    // Amber
    MODIFIER(0xFF4ADE80, 0x4ADE80),   // Emerald
    ECHO(0xFFC084FC, 0xC084FC);       // Violet

    private final int argbColor;
    private final int rgbColor;

    RuneCategory(int argbColor, int rgbColor) {
        this.argbColor = argbColor;
        this.rgbColor = rgbColor;
    }

    public int getArgbColor() {
        return argbColor;
    }

    public int getRgbColor() {
        return rgbColor;
    }
}
