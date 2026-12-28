package dev.aegisps.util;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Objects;

/**
 * Immutable IPv4/IPv6 address or CIDR range used for trusted proxy lists.
 * Parsing accepts literal addresses only (never hostnames).
 */
public final class IpRange {
    private final byte[] network;
    private final int prefixBits;

    private IpRange(byte[] network, int prefixBits) {
        this.network = network;
        this.prefixBits = prefixBits;
    }

    public static IpRange parse(String input) {
        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException("IP address or CIDR must not be empty");
        }
        String value = input.trim();
        int slash = value.indexOf('/');
        String addressPart = slash >= 0 ? value.substring(0, slash) : value;
        if (slash >= 0 && value.indexOf('/', slash + 1) >= 0) {
            throw new IllegalArgumentException("invalid CIDR: " + input);
        }
        InetAddress address = IpUtils.parseLiteralAddress(addressPart);
        if (address == null) {
            throw new IllegalArgumentException("not an IP literal or CIDR: " + input);
        }
        byte[] bytes = address.getAddress();
        int maxBits = bytes.length * 8;
        int prefix;
        if (slash >= 0) {
            String prefixPart = value.substring(slash + 1);
            if (prefixPart.isEmpty()) {
                throw new IllegalArgumentException("missing CIDR prefix: " + input);
            }
            try {
                prefix = Integer.parseInt(prefixPart);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("invalid CIDR prefix: " + input);
            }
            if (prefix < 0 || prefix > maxBits) {
                throw new IllegalArgumentException("CIDR prefix out of range: " + input);
            }
        } else {
            prefix = maxBits;
        }
        return new IpRange(mask(bytes, prefix), prefix);
    }

    public boolean matches(InetAddress address) {
        Objects.requireNonNull(address, "address");
        byte[] candidate = normalize(address.getAddress());
        if (candidate.length != network.length) {
            return false;
        }
        int fullBytes = prefixBits / 8;
        for (int i = 0; i < fullBytes; i++) {
            if (candidate[i] != network[i]) {
                return false;
            }
        }
        int remaining = prefixBits % 8;
        if (remaining > 0) {
            int mask = 0xFF << (8 - remaining);
            return (candidate[fullBytes] & mask) == (network[fullBytes] & mask);
        }
        return true;
    }

    public boolean matches(SocketAddress address) {
        if (address instanceof InetSocketAddress inet && inet.getAddress() != null) {
            return matches(inet.getAddress());
        }
        return false;
    }

    private static byte[] mask(byte[] bytes, int prefixBits) {
        byte[] masked = bytes.clone();
        int fullBytes = prefixBits / 8;
        int remaining = prefixBits % 8;
        if (remaining > 0) {
            int mask = 0xFF << (8 - remaining);
            masked[fullBytes] = (byte) (masked[fullBytes] & mask);
        }
        for (int i = fullBytes + (remaining > 0 ? 1 : 0); i < masked.length; i++) {
            masked[i] = 0;
        }
        return masked;
    }

    private static byte[] normalize(byte[] bytes) {
        if (bytes.length == 16 && isIpv4Mapped(bytes)) {
            return new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]};
        }
        return bytes;
    }

    private static boolean isIpv4Mapped(byte[] bytes) {
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) {
                return false;
            }
        }
        return bytes[10] == (byte) 0xFF && bytes[11] == (byte) 0xFF;
    }
}
