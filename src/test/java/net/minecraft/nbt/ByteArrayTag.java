package net.minecraft.nbt;

/** Test-only stand-in for the decoded NMS ByteArrayTag accessor shape. */
public final class ByteArrayTag {
    private final byte[] data;

    public ByteArrayTag(byte[] data) {
        this.data = data;
    }

    public byte[] getAsByteArray() {
        return data;
    }
}
