package dev.aegisps.guard;

import java.util.concurrent.atomic.LongAdder;

/** Lock-free counters exposed by /aps status. */
public final class GuardMetrics {
    public final LongAdder connectionsAccepted = new LongAdder();
    public final LongAdder connectionsRejected = new LongAdder();
    public final LongAdder rejectedBlockedIp = new LongAdder();
    public final LongAdder rejectedRateLimit = new LongAdder();
    public final LongAdder rejectedAttack = new LongAdder();
    public final LongAdder rejectedCapacity = new LongAdder();
    public final LongAdder autoBlocks = new LongAdder();

    public final LongAdder framesTotal = new LongAdder();
    public final LongAdder frameBytesTotal = new LongAdder();
    public final LongAdder frameViolations = new LongAdder();
    public final LongAdder oversizeFrames = new LongAdder();
    public final LongAdder globalFrameDrops = new LongAdder();

    public final LongAdder packetsTotal = new LongAdder();
    public final LongAdder packetRateViolations = new LongAdder();
    public final LongAdder payloadViolations = new LongAdder();
    public final LongAdder itemViolations = new LongAdder();
    public final LongAdder itemDecodeDenials = new LongAdder();

    public final LongAdder attackStarts = new LongAdder();
    public final LongAdder adaptiveTightenings = new LongAdder();
    public final LongAdder escalatedBlocks = new LongAdder();
    public final LongAdder proxyAddressesResolved = new LongAdder();
    public final LongAdder proxyJoinDenials = new LongAdder();
}
