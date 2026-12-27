package dev.aegisps;

/** Lifecycle abstraction for the native Paper runtime and the PacketEvents compatibility runtime. */
public interface RuntimeHandle {
    String modeName();

    /** Stops accepting work and detaches hooks/listeners. Must be safe to call more than once. */
    void deactivate();

    /** Persists state and releases resources. Called after {@link #deactivate()}. */
    void shutdown();
}
