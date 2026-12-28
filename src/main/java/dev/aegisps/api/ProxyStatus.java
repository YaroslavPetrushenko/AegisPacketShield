package dev.aegisps.api;

/**
 * Snapshot of proxy-aware client identity handling. {@code resolvedAddresses}
 * counts successful session rebinds to a forwarded client IP; {@code joinDenials}
 * counts joins rejected by a forwarded IP block or per-IP session limit.
 */
public record ProxyStatus(
        boolean behindProxy,
        boolean useForwardedAddress,
        int trustedProxyRules,
        long resolvedAddresses,
        long joinDenials
) {
    public ProxyStatus {
        if (trustedProxyRules < 0 || resolvedAddresses < 0L || joinDenials < 0L) {
            throw new IllegalArgumentException("counters must not be negative");
        }
    }

    /** True when proxy client identity resolution is configured and possible. */
    public boolean active() {
        return behindProxy && useForwardedAddress;
    }

    public static ProxyStatus inactive() {
        return new ProxyStatus(false, false, 0, 0L, 0L);
    }
}
