package com.echobounce.fx;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.fx.OrbVisuals.Style;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.EnumMap;
import java.util.Map;

/** Server-authored impact/return effects and budgeted client-only ambient trails. */
public final class OrbEffects {
    private static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, EchoBounceOrbMod.MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, EchoBounceOrbMod.MOD_ID);
    private static final Map<Style, RegistryObject<SimpleParticleType>> MOTES = new EnumMap<>(Style.class);
    private static final Map<Style, RegistryObject<SimpleParticleType>> WAVES = new EnumMap<>(Style.class);
    private static final RegistryObject<SoundEvent> LAUNCH = sound("launch");
    private static final RegistryObject<SoundEvent> BOUNCE = sound("bounce");
    private static final RegistryObject<SoundEvent> FIZZLE = sound("fizzle");
    private static final RegistryObject<SoundEvent> RECALL = sound("recall");

    static {
        for (Style style : Style.values()) {
            MOTES.put(style, PARTICLES.register(style.path + "_mote", () -> new SimpleParticleType(false)));
            WAVES.put(style, PARTICLES.register(style.path + "_wave", () -> new SimpleParticleType(false)));
        }
    }

    private OrbEffects() {}

    public static void register(IEventBus bus) {
        PARTICLES.register(bus);
        SOUNDS.register(bus);
    }

    public static SimpleParticleType mote(Style style) {
        return MOTES.get(style).get();
    }

    public static SimpleParticleType wave(Style style) {
        return WAVES.get(style).get();
    }

    public static void launch(ServerLevel level, Vec3 pos, int variant) {
        Style style = OrbVisuals.style(variant);
        level.sendParticles(wave(style), pos.x, pos.y, pos.z, 1, 0, 0, 0, 0);
        level.sendParticles(mote(style), pos.x, pos.y, pos.z, 5, 0.07, 0.06, 0.07, 0.055);
        play(level, pos, LAUNCH, 0.56f, style.pitch);
    }

    public static void bounce(ServerLevel level, Vec3 pos, Vec3 normal, int variant, int bounceCount) {
        Style style = OrbVisuals.style(variant);
        Vec3 n = normal == null ? Vec3.ZERO : normal.normalize();
        if (n.lengthSqr() < 0.5) n = new Vec3(0, 1, 0);
        Vec3 tangent = n.cross(Math.abs(n.y) > 0.8 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 bitangent = n.cross(tangent);
        Vec3 center = pos.add(n.scale(0.075));
        level.sendParticles(wave(style), center.x, center.y, center.z, 1, 0, 0, 0, 0);
        for (int i = 0; i < 8; i++) {
            double angle = (i + (bounceCount & 1) * 0.5) * Math.PI / 4;
            Vec3 radial = tangent.scale(Math.cos(angle)).add(bitangent.scale(Math.sin(angle)));
            Vec3 start = center.add(radial.scale(0.08));
            Vec3 velocity = radial.scale(0.07).add(n.scale(0.026));
            // A zero count in the vanilla packet transmits an exact velocity rather than a spray.
            level.sendParticles(mote(style), start.x, start.y, start.z, 0,
                    velocity.x, velocity.y, velocity.z, 1.0);
        }
        play(level, pos, BOUNCE, 0.64f, style.pitch * (1 + 0.05f * Math.floorMod(bounceCount, 4)));
    }

    public static void fizzle(ServerLevel level, Vec3 pos, int variant) {
        Style style = OrbVisuals.style(variant);
        level.sendParticles(mote(style), pos.x, pos.y, pos.z, 6, 0.13, 0.13, 0.13, 0.035);
        play(level, pos, FIZZLE, 0.56f, style.pitch);
    }

    public static void recall(ServerLevel level, Vec3 pos, int variant) {
        Style style = OrbVisuals.style(variant);
        level.sendParticles(wave(style), pos.x, pos.y, pos.z, 1, 0, 0, 0, 0);
        level.sendParticles(mote(style), pos.x, pos.y, pos.z, 12, 0.11, 0.14, 0.11, 0.065);
        play(level, pos, RECALL, 0.65f, style.pitch);
    }

    public static void trail(Level level, Vec3 center, Vec3 velocity, int variant, boolean hovering) {
        if (!level.isClientSide) return;
        Style style = OrbVisuals.style(variant);
        if (!hovering && velocity.lengthSqr() < 0.01) return;
        if (hovering && (level.getGameTime() & 3L) != 0L) return;
        int samples = !hovering && velocity.lengthSqr() > 0.64 ? 2 : 1;
        for (int i = 0; i < samples; i++) {
            Vec3 back = center.subtract(velocity.scale(i == 0 ? 0.16 : 0.50));
            double swayX = (level.random.nextDouble() - 0.5) * 0.075;
            double swayZ = (level.random.nextDouble() - 0.5) * 0.075;
            level.addParticle(mote(style), back.x + swayX, back.y, back.z + swayZ,
                    swayX * 0.35, hovering ? 0.028 : 0.006, swayZ * 0.35);
        }
    }

    private static RegistryObject<SoundEvent> sound(String path) {
        String key = "orb." + path;
        return SOUNDS.register(key,
                () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(EchoBounceOrbMod.MOD_ID, key)));
    }

    private static void play(ServerLevel level, Vec3 pos, RegistryObject<SoundEvent> sound,
                             float volume, float pitch) {
        level.playSound(null, pos.x, pos.y, pos.z, sound.get(), SoundSource.PLAYERS, volume, pitch);
    }
}
