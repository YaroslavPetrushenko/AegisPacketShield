package dev.aegisps.guard;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CompressionFrameInspectorTest {
    private static byte[] varInt(int value) {
        byte[] buffer = new byte[5];
        int length = 0;
        int current = value;
        do {
            int next = current & 0x7F;
            current >>>= 7;
            buffer[length++] = (byte) (current != 0 ? next | 0x80 : next);
        } while (current != 0);
        return Arrays.copyOf(buffer, length);
    }

    private static ByteBuf frame(int declaredLength, int payloadBytes) {
        ByteBuf buffer = Unpooled.buffer();
        buffer.writeBytes(varInt(declaredLength));
        if (payloadBytes > 0) {
            buffer.writeZero(payloadBytes);
        }
        return buffer;
    }

    @Test
    void parsesSingleAndMultiByteDecompressedSizeWithoutMovingReaderIndex() {
        ByteBuf zero = Unpooled.wrappedBuffer(new byte[]{0x00});
        ByteBuf large = Unpooled.wrappedBuffer(new byte[]{(byte) 0x80, (byte) 0x80, 0x20});
        try {
            int before = large.readerIndex();
            assertEquals(new CompressionFrameInspector.Header(0, 1),
                    CompressionFrameInspector.header(zero));
            assertEquals(new CompressionFrameInspector.Header(524288, 3),
                    CompressionFrameInspector.header(large));
            assertEquals(before, large.readerIndex());
        } finally {
            zero.release();
            large.release();
        }
    }

    @Test
    void acceptsFrameAtBothLimits() {
        ByteBuf frame = frame(524288, 524288);
        try {
            assertEquals(CompressionFrameInspector.Verdict.ACCEPT,
                    CompressionFrameInspector.evaluate(frame, 524288, 524288));
        } finally {
            frame.release();
        }
    }

    @Test
    void rejectsDeclaredDecompressedSizeAboveLimit() {
        ByteBuf frame = frame(524289, 64);
        try {
            assertEquals(CompressionFrameInspector.Verdict.TOO_LARGE_DECOMPRESSED,
                    CompressionFrameInspector.evaluate(frame, 524288, 524288));
        } finally {
            frame.release();
        }
    }

    @Test
    void rejectsCompressedPayloadAboveLimit() {
        ByteBuf frame = frame(1024, 524289);
        try {
            assertEquals(CompressionFrameInspector.Verdict.TOO_LARGE_COMPRESSED,
                    CompressionFrameInspector.evaluate(frame, 524288, 524288));
            assertEquals(524289, CompressionFrameInspector.payloadBytes(frame));
        } finally {
            frame.release();
        }
    }

    @Test
    void checksUncompressedPayloadWhenCompressionHeaderIsZero() {
        ByteBuf accepted = frame(0, 524288);
        ByteBuf rejected = frame(0, 524289);
        try {
            assertEquals(CompressionFrameInspector.Verdict.ACCEPT,
                    CompressionFrameInspector.evaluate(accepted, 524288, 524288));
            assertEquals(CompressionFrameInspector.Verdict.TOO_LARGE_DECOMPRESSED,
                    CompressionFrameInspector.evaluate(rejected, 524288, 524288));
        } finally {
            accepted.release();
            rejected.release();
        }
    }

    @Test
    void rejectsMalformedOrOverflowingVarIntHeaders() {
        byte[][] malformed = {
                {},
                {(byte) 0x80},
                {(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80},
                {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x7F},
        };
        for (byte[] bytes : malformed) {
            ByteBuf frame = Unpooled.wrappedBuffer(bytes);
            try {
                assertNull(CompressionFrameInspector.header(frame));
                assertEquals(CompressionFrameInspector.Verdict.MALFORMED,
                        CompressionFrameInspector.evaluate(frame, 524288, 524288));
            } finally {
                frame.release();
            }
        }
    }
}
