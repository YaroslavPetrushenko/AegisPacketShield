package dev.aegisps.util;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IpRangeTest {
    private static InetAddress address(String value) throws Exception {
        return InetAddress.getByName(value);
    }

    @Test
    void matchesExactAddressesAndIpv4Cidrs() throws Exception {
        IpRange exact = IpRange.parse("203.0.113.7");
        assertTrue(exact.matches(address("203.0.113.7")));
        assertFalse(exact.matches(address("203.0.113.8")));

        IpRange subnet = IpRange.parse("10.0.0.77/24");
        assertTrue(subnet.matches(address("10.0.0.1")));
        assertTrue(subnet.matches(address("10.0.0.255")));
        assertFalse(subnet.matches(address("10.0.1.0")));

        IpRange all = IpRange.parse("0.0.0.0/0");
        assertTrue(all.matches(address("192.0.2.123")));
        assertFalse(all.matches(address("2001:db8::1")), "families must not be mixed");
    }

    @Test
    void matchesIpv6CidrsAndKeepsFamiliesSeparate() throws Exception {
        IpRange subnet = IpRange.parse("2001:db8:1:2::/64");
        assertTrue(subnet.matches(address("2001:db8:1:2:abcd:1234::1")));
        assertFalse(subnet.matches(address("2001:db8:1:3::1")));
        assertFalse(subnet.matches(address("203.0.113.7")));

        IpRange allV6 = IpRange.parse("::/0");
        assertTrue(allV6.matches(address("2001:db8::1")));
        assertFalse(allV6.matches(address("203.0.113.7")));
    }

    @Test
    void matchesResolvedSocketAddressesOnly() throws Exception {
        IpRange range = IpRange.parse("10.0.0.0/8");
        assertTrue(range.matches(new InetSocketAddress(address("10.2.3.4"), 25565)));
        assertFalse(range.matches(new InetSocketAddress(address("192.0.2.5"), 25565)));
        assertFalse(range.matches(InetSocketAddress.createUnresolved("10.2.3.4", 25565)));
    }

    @Test
    void rejectsHostnamesAndMalformedCidrs() {
        for (String invalid : new String[]{
                "", " ", "proxy.example.com", "127.0.0.1:25565", "not-an-ip",
                "10.0.0.0/33", "10.0.0.0/-1", "10.0.0.0/", "2001:db8::/129",
                "10.0.0.0/24/7", "0x7f000001"}) {
            assertThrows(IllegalArgumentException.class, () -> IpRange.parse(invalid), invalid);
        }
    }
}
