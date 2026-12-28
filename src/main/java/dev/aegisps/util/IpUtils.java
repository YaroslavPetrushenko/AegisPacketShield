package dev.aegisps.util;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;

/**
 * Canonicalisation and privacy-preserving grouping of client addresses.
 * IPv4 addresses stay exact; IPv6 addresses are grouped by a configurable prefix
 * (for example /64) so that rotating addresses inside one ISP prefix does not
 * bypass per-IP limits.
 */
public final class IpUtils {
    private static final Pattern IPV4_LITERAL = Pattern.compile(
            "(?:(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)");
    private static final Pattern IPV6_CHARS = Pattern.compile("[0-9a-fA-F:.]+");

    private IpUtils() {
    }

    public static String bucketKey(SocketAddress remote, int ipv6PrefixBits) {
        if (remote instanceof InetSocketAddress inet) {
            InetAddress address = inet.getAddress();
            if (address != null) {
                return bucketKey(address, ipv6PrefixBits);
            }
        }
        return null;
    }

    public static String bucketKey(InetAddress address, int ipv6PrefixBits) {
        if (address instanceof Inet4Address) {
            return address.getHostAddress();
        }
        if (address instanceof Inet6Address) {
            byte[] bytes = address.getAddress();
            if (bytes.length == 16 && isIpv4Mapped(bytes)) {
                try {
                    byte[] v4 = new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]};
                    return InetAddress.getByAddress(v4).getHostAddress();
                } catch (UnknownHostException impossible) {
                    throw new IllegalStateException(impossible);
                }
            }
            if (ipv6PrefixBits >= 128) {
                return canonicalV6(bytes);
            }
            byte[] masked = new byte[16];
            int fullBytes = ipv6PrefixBits / 8;
            int remainingBits = ipv6PrefixBits % 8;
            System.arraycopy(bytes, 0, masked, 0, fullBytes);
            if (remainingBits > 0) {
                int mask = 0xFF << (8 - remainingBits);
                masked[fullBytes] = (byte) (bytes[fullBytes] & mask);
            }
            return canonicalV6(masked) + "/" + ipv6PrefixBits;
        }
        return address.getHostAddress();
    }

    /**
     * Parses an IPv4/IPv6 literal (never a hostname) and returns the same bucket
     * key format used for live connections.
     *
     * @return canonical key or {@code null} when the input is not a valid literal
     */
    public static String parseLiteralKey(String input, int ipv6PrefixBits) {
        InetAddress address = parseLiteralAddress(input);
        return address == null ? null : bucketKey(address, ipv6PrefixBits);
    }

    /**
     * Parses an IPv4/IPv6 literal (never a hostname).
     *
     * @return the parsed address or {@code null} for invalid input
     */
    public static InetAddress parseLiteralAddress(String input) {
        if (input == null) {
            return null;
        }
        String value = input.trim();
        if (value.startsWith("[") && value.endsWith("]")) {
            value = value.substring(1, value.length() - 1);
        }
        try {
            if (IPV4_LITERAL.matcher(value).matches()) {
                return InetAddress.getByName(value);
            }
            if (value.indexOf(':') >= 0 && IPV6_CHARS.matcher(value).matches()) {
                return InetAddress.getByName(value);
            }
        } catch (UnknownHostException | RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private static boolean isIpv4Mapped(byte[] bytes) {
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) {
                return false;
            }
        }
        return bytes[10] == (byte) 0xFF && bytes[11] == (byte) 0xFF;
    }

    private static String canonicalV6(byte[] bytes) {
        try {
            // Re-creating from bytes removes a scope id that getHostAddress() may append.
            return InetAddress.getByAddress(bytes).getHostAddress();
        } catch (UnknownHostException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
