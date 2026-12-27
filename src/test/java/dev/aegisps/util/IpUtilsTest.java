package dev.aegisps.util;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IpUtilsTest {
    @Test
    void ipv4KeysAreExact() {
        assertEquals("203.0.113.7", IpUtils.parseLiteralKey("203.0.113.7", 64));
        assertEquals("203.0.113.7", IpUtils.bucketKey(new InetSocketAddress("203.0.113.7", 25565), 64));
        assertNotEquals(IpUtils.parseLiteralKey("203.0.113.7", 64),
                IpUtils.parseLiteralKey("203.0.113.8", 64));
    }

    @Test
    void ipv6IsGroupedByConfiguredPrefix() throws Exception {
        String first = IpUtils.parseLiteralKey("2001:db8:1:2::10", 64);
        String second = IpUtils.parseLiteralKey("2001:db8:1:2:ffff:ffff:ffff:ffff", 64);
        String other = IpUtils.parseLiteralKey("2001:db8:1:3::10", 64);
        assertEquals("2001:db8:1:2:0:0:0:0/64", first);
        assertEquals(first, second);
        assertNotEquals(first, other);
        assertEquals("2001:db8:1:0:0:0:0:0/48", IpUtils.parseLiteralKey("2001:db8:1:2::10", 48));
    }

    @Test
    void ipv6FullPrefixKeepsTheWholeAddress() {
        String full = IpUtils.parseLiteralKey("2001:db8::1", 128);
        assertEquals("2001:db8:0:0:0:0:0:1", full);
        assertNotEquals(full, IpUtils.parseLiteralKey("2001:db8::2", 128));
    }

    @Test
    void ipv4MappedIpv6IsTreatedAsIpv4() throws Exception {
        InetAddress mapped = InetAddress.getByName("::ffff:198.51.100.9");
        assertEquals("198.51.100.9", IpUtils.bucketKey(mapped, 64));
        assertEquals("198.51.100.9", IpUtils.parseLiteralKey("[::ffff:198.51.100.9]", 64));
    }

    @Test
    void rejectsHostnamesMalformedAddressesAndEmptyInput() {
        assertNull(IpUtils.parseLiteralKey("example.com", 64));
        assertNull(IpUtils.parseLiteralKey("999.1.1.1", 64));
        assertNull(IpUtils.parseLiteralKey("2001:db8:::1", 64));
        assertNull(IpUtils.parseLiteralKey("player_name", 64));
        assertNull(IpUtils.parseLiteralKey("", 64));
        assertNull(IpUtils.parseLiteralKey(null, 64));
    }
}
