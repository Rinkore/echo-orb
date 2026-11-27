package com.echobounce.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Common configuration for Echo Orb.
 * Stored in config/echo_orb-common.toml.
 */
public final class EchoOrbConfig {

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue MAX_ACTIVE_ORBS_PER_PLAYER;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.push("limits");
        MAX_ACTIVE_ORBS_PER_PLAYER = builder
                .comment("Maximum number of active Echo Orbs allowed per player simultaneously.")
                .defineInRange("maxActiveOrbsPerPlayer", 10000, 1, 100000);
        builder.pop();

        SPEC = builder.build();
    }

    private EchoOrbConfig() {}

    public static int getMaxActiveOrbsPerPlayer() {
        try {
            return MAX_ACTIVE_ORBS_PER_PLAYER.get();
        } catch (IllegalStateException e) {
            return 10000;
        }
    }
}
