package dev.aegisps.guard;

import io.netty.buffer.ByteBuf;

/**
 * Bounded inspection of a Minecraft frame before zlib decompression.
 * The first VarInt of a compressed frame is the declared decompressed size.
 * The frame is only read, never modified.
 */
public final class CompressionFrameInspector {
    private CompressionFrameInspector() {
    }

    public record Header(int declaredLength, int prefixBytes) {
    }

    public enum Verdict {
        ACCEPT,
        TOO_LARGE_DECOMPRESSED,
        TOO_LARGE_COMPRESSED,
        MALFORMED
    }

    /** Returns the parsed varint header, or {@code null} when it is malformed. */
    public static Header header(ByteBuf frame) {
        int start = frame.readerIndex();
        int end = frame.writerIndex();
        int value = 0;
        int shift = 0;
        for (int i = 0; i < 5; i++) {
            int index = start + i;
            if (index >= end) {
                return null;
            }
            int current = frame.getUnsignedByte(index);
            value |= (current & 0x7F) << shift;
            if ((current & 0x80) == 0) {
                if (value < 0) {
                    return null;
                }
                return new Header(value, i + 1);
            }
            shift += 7;
        }
        return null;
    }

    /**
     * Checks both the compressed payload size and the declared decompressed
     * size before vanilla's decompressor can allocate the output buffer.
     */
    public static Verdict evaluate(ByteBuf frame, int maxDecompressedBytes, int maxCompressedBytes) {
        Header header = header(frame);
        if (header == null) {
            return Verdict.MALFORMED;
        }
        int payloadBytes = frame.readableBytes() - header.prefixBytes();
        if (payloadBytes < 0) {
            return Verdict.MALFORMED;
        }
        if (header.declaredLength() == 0) {
            // Compression is enabled, but this particular packet is sent uncompressed.
            return payloadBytes > maxDecompressedBytes
                    ? Verdict.TOO_LARGE_DECOMPRESSED
                    : Verdict.ACCEPT;
        }
        if (header.declaredLength() > maxDecompressedBytes) {
            return Verdict.TOO_LARGE_DECOMPRESSED;
        }
        if (payloadBytes > maxCompressedBytes) {
            return Verdict.TOO_LARGE_COMPRESSED;
        }
        return Verdict.ACCEPT;
    }

    /** Number of compressed payload bytes after the decompressed-size VarInt. */
    public static int payloadBytes(ByteBuf frame) {
        Header header = header(frame);
        return header == null ? -1 : frame.readableBytes() - header.prefixBytes();
    }
}
