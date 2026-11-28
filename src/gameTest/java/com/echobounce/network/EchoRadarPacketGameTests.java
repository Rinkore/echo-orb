package com.echobounce.network;

import com.echobounce.EchoBounceOrbMod;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(EchoBounceOrbMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EchoRadarPacketGameTests {
    @GameTest(template = "acceptance_room", batch = "echo_radar")
    public static void radarPacketRoundTripsAndRejectsOversizedPulses(GameTestHelper test) {
        var packet = new EchoRadarPacket(Level.NETHER, List.of(new BlockPos(-251, -50, 184), BlockPos.ZERO), 162);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            EchoRadarPacket.encode(packet, buffer);
            test.assertTrue(packet.equals(EchoRadarPacket.decode(buffer)) && !buffer.isReadable(),
                    "Packet must preserve the dimension, positions and duration");
            buffer.clear();
            buffer.writeResourceLocation(Level.NETHER.location());
            buffer.writeVarInt(120);
            buffer.writeVarInt(EchoRadarPacket.MAX_POSITIONS + 1);
            try {
                EchoRadarPacket.decode(buffer);
                test.fail("Oversized position counts must be rejected before reading positions");
            } catch (IllegalArgumentException expected) {
                test.succeed();
            }
        } finally {
            buffer.release();
        }
    }
}
