package dev.aegisps.guard;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PacketInspectorTest {
    @Test
    void movementSubclassesUseTheMovementRateLimit() {
        assertEquals("movement", PacketInspector.rateLimitKey("ServerboundMovePlayerPacket"));
        assertEquals("movement", PacketInspector.rateLimitKey("ServerboundMovePlayerPacket$Pos"));
        assertEquals("movement", PacketInspector.rateLimitKey("ServerboundMovePlayerPacket$PosRot"));
        assertEquals("movement", PacketInspector.rateLimitKey("ServerboundMovePlayerPacket$Rot"));
        assertEquals("movement", PacketInspector.rateLimitKey("ServerboundMovePlayerPacket$StatusOnly"));
    }

    @Test
    void nestedAndUnknownPacketsAreClassifiedSafely() {
        assertEquals("chat", PacketInspector.rateLimitKey("ServerboundChatPacket"));
        assertEquals("container-click", PacketInspector.rateLimitKey("ServerboundContainerClickPacket$1"));
        assertNull(PacketInspector.rateLimitKey("ServerboundUnknownPacket$Nested"));
        assertNull(PacketInspector.rateLimitKey("clientbound/minecraft:custom"));
    }

    @Test
    void brandLimitCountsCharactersNotUtf8Bytes() {
        assertEquals(7, PacketInspector.brandChars(encodedBrand("vanilla")));
        assertEquals(128, PacketInspector.brandChars(encodedBrand("B".repeat(128))));
        assertEquals(129, PacketInspector.brandChars(encodedBrand("B".repeat(129))));
        assertEquals(128, PacketInspector.brandChars(encodedBrand("\u00E9".repeat(128))));
    }

    @Test
    void malformedBrandBuffersAreRejectedByTheHelper() {
        ByteBuf truncated = Unpooled.buffer().writeByte(0x05).writeByte('A');
        assertEquals(-1, PacketInspector.brandChars(truncated));
        ByteBuf empty = Unpooled.buffer();
        assertEquals(-1, PacketInspector.brandChars(empty));
        ByteBuf noTerminator = Unpooled.buffer().writeBytes(new byte[]{(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80});
        assertEquals(-1, PacketInspector.brandChars(noTerminator));
        ByteBuf negative = Unpooled.buffer().writeBytes(new byte[]{(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0x0f, 0x41});
        assertEquals(-1, PacketInspector.brandChars(negative));
    }

    @Test
    void byteArrayBrandDataFromNewerServerVersionsIsSupported() {
        assertEquals(128, PacketInspector.brandChars(encodedBrandBytes("B".repeat(128))));
        assertEquals(129, PacketInspector.brandChars(encodedBrandBytes("B".repeat(129))));
        assertEquals(-1, PacketInspector.brandChars((byte[]) null));
        assertEquals(-1, PacketInspector.brandChars(new byte[]{0x05, 'A'}));
    }

    private static ByteBuf encodedBrand(String brand) {
        byte[] utf8 = brand.getBytes(StandardCharsets.UTF_8);
        ByteBuf buffer = Unpooled.buffer();
        writeVarInt(buffer, utf8.length);
        buffer.writeBytes(utf8);
        return buffer;
    }

    private static void writeVarInt(ByteBuf buffer, int value) {
        int current = value;
        while ((current & ~0x7F) != 0) {
            buffer.writeByte((current & 0x7F) | 0x80);
            current >>>= 7;
        }
        buffer.writeByte(current);
    }

    private static byte[] encodedBrandBytes(String brand) {
        byte[] utf8 = brand.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int current = utf8.length;
        while ((current & ~0x7F) != 0) {
            out.write((current & 0x7F) | 0x80);
            current >>>= 7;
        }
        out.write(current);
        out.writeBytes(utf8);
        return out.toByteArray();
    }
}
