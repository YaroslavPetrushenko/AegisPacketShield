package dev.aegisps.proxy;

import dev.aegisps.config.Settings.ProxyConfig;
import dev.aegisps.util.IpRange;
import dev.aegisps.util.IpUtils;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProxyAddressResolverTest {
    private static ProxyConfig config(boolean use, String... ranges) {
        List<IpRange> parsed = Arrays.stream(ranges).map(IpRange::parse).toList();
        return new ProxyConfig(use, parsed);
    }

    private static SocketAddress peer(String address) throws Exception {
        return new InetSocketAddress(InetAddress.getByName(address), 25566);
    }

    private static InetSocketAddress client(String address) throws Exception {
        return new InetSocketAddress(InetAddress.getByName(address), 49152);
    }

    @Test
    void resolvesDistinctForwardedAddressFromAnyOrTrustedPeer() throws Exception {
        ProxyConfig any = config(true);
        assertEquals("203.0.113.9", ProxyAddressResolver.resolveForwardedKey(
                peer("10.1.2.3"), client("203.0.113.9"), 64, any, true));

        ProxyConfig trusted = config(true, "10.0.0.0/8", "2001:db8:ffff::/48");
        assertEquals("203.0.113.9", ProxyAddressResolver.resolveForwardedKey(
                peer("10.1.2.3"), client("203.0.113.9"), 64, trusted, true));
        assertNull(ProxyAddressResolver.resolveForwardedKey(
                peer("192.0.2.5"), client("203.0.113.9"), 64, trusted, true));
    }

    @Test
    void disabledOrIndistinguishableForwardingStaysUnresolved() throws Exception {
        ProxyConfig enabled = config(true);
        assertNull(ProxyAddressResolver.resolveForwardedKey(
                peer("203.0.113.9"), client("203.0.113.9"), 64, enabled, true));
        assertNull(ProxyAddressResolver.resolveForwardedKey(
                peer("10.1.2.3"), client("203.0.113.9"), 64, enabled, false));
        assertNull(ProxyAddressResolver.resolveForwardedKey(
                peer("10.1.2.3"), client("203.0.113.9"), 64, config(false), true));
        assertNull(ProxyAddressResolver.resolveForwardedKey(
                peer("10.1.2.3"), null, 64, enabled, true));
        assertNull(ProxyAddressResolver.resolveForwardedKey(
                peer("10.1.2.3"), InetSocketAddress.createUnresolved("203.0.113.9", 25565),
                64, enabled, true));
    }

    @Test
    void forwardedIpv6UsesTheConfiguredBucketPrefix() throws Exception {
        String key = ProxyAddressResolver.resolveForwardedKey(
                peer("127.0.0.1"), client("2001:db8:1:2::1234"), 64, config(true), true);
        assertEquals(IpUtils.parseLiteralKey("2001:db8:1:2::1234", 64), key);
        assertEquals("2001:db8:1:2:0:0:0:0/64", key);
    }

    @Test
    void emptyTrustedListMatchesAnyPeerAndRulesMatchExplicitPeers() throws Exception {
        assertTrue(ProxyAddressResolver.isTrustedProxy(peer("198.51.100.20"), List.of()));
        ProxyConfig trusted = config(true, "127.0.0.1", "10.0.0.0/8");
        assertTrue(ProxyAddressResolver.isTrustedProxy(peer("127.0.0.1"), trusted.trustedProxies()));
        assertTrue(ProxyAddressResolver.isTrustedProxy(peer("10.4.5.6"), trusted.trustedProxies()));
        assertFalse(ProxyAddressResolver.isTrustedProxy(peer("192.0.2.5"), trusted.trustedProxies()));
        assertFalse(ProxyAddressResolver.isTrustedProxy(null, trusted.trustedProxies()));
    }
}
