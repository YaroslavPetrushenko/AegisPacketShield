package dev.aegisps.proxy;

import dev.aegisps.config.Settings.ProxyConfig;
import dev.aegisps.util.IpRange;
import dev.aegisps.util.IpUtils;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.List;
import java.util.Objects;

/**
 * Decides whether a logged-in player's server-forwarded address can be used as
 * the client guard key. The server must already have accepted the proxy's
 * forwarding (Paper/Spigot do this before login/join); this class only prevents
 * using an address from an untrusted TCP peer or mistaking the proxy address
 * itself for a forwarded client.
 */
public final class ProxyAddressResolver {
    private ProxyAddressResolver() {
    }

    /**
     * @return the forwarded client guard key, or {@code null} when forwarding is
     *         disabled, the peer is untrusted, or no distinct address was forwarded
     */
    public static String resolveForwardedKey(SocketAddress peer,
                                             InetSocketAddress forwardedAddress,
                                             int ipv6PrefixBits,
                                             ProxyConfig proxy,
                                             boolean behindProxy) {
        Objects.requireNonNull(proxy, "proxy");
        if (!behindProxy || !proxy.useForwardedAddress() || forwardedAddress == null) {
            return null;
        }
        if (!isTrustedProxy(peer, proxy.trustedProxies())) {
            return null;
        }
        String peerKey = IpUtils.bucketKey(peer, ipv6PrefixBits);
        String forwardedKey = IpUtils.bucketKey(forwardedAddress, ipv6PrefixBits);
        if (peerKey == null || forwardedKey == null || peerKey.equals(forwardedKey)) {
            return null;
        }
        return forwardedKey;
    }

    /** An empty allowlist trusts the server's forwarding configuration for every peer. */
    public static boolean isTrustedProxy(SocketAddress peer, List<IpRange> trustedProxies) {
        Objects.requireNonNull(trustedProxies, "trustedProxies");
        if (trustedProxies.isEmpty()) {
            return true;
        }
        for (IpRange range : trustedProxies) {
            if (range.matches(peer)) {
                return true;
            }
        }
        return false;
    }
}
