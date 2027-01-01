package dev.aegisps.api;

/** Immutable snapshot of the protection counters exposed by /aps status. */
public record AegisMetrics(
        long connectionsAccepted,
        long connectionsRejected,
        long rejectedBlockedIp,
        long rejectedRateLimit,
        long rejectedAttack,
        long rejectedCapacity,
        long autoBlocks,
        long framesTotal,
        long frameBytesTotal,
        long frameViolations,
        long oversizeFrames,
        long globalFrameDrops,
        long packetsTotal,
        long packetRateViolations,
        long payloadViolations,
        long itemViolations,
        long itemDecodeDenials,
        long attackStarts
) {
    /** Backward-compatible constructor for callers compiled against 2.30.0. */
    public AegisMetrics(
            long connectionsAccepted,
            long connectionsRejected,
            long rejectedBlockedIp,
            long rejectedRateLimit,
            long rejectedAttack,
            long rejectedCapacity,
            long autoBlocks,
            long framesTotal,
            long frameBytesTotal,
            long frameViolations,
            long oversizeFrames,
            long globalFrameDrops,
            long packetsTotal,
            long packetRateViolations,
            long payloadViolations,
            long attackStarts
    ) {
        this(connectionsAccepted, connectionsRejected, rejectedBlockedIp, rejectedRateLimit,
                rejectedAttack, rejectedCapacity, autoBlocks, framesTotal, frameBytesTotal,
                frameViolations, oversizeFrames, globalFrameDrops, packetsTotal,
                packetRateViolations, payloadViolations, 0L, 0L, attackStarts);
    }

    public static AegisMetrics empty() {
        return new AegisMetrics(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }
}
