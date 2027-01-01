package dev.aegisps.guard;

import dev.aegisps.config.Settings;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-session rate VL state with an independent episode-gated level for each
 * rate family. Policies decide whether a family is enforced, whether a
 * violation kicks immediately, and how the family level is weighted/decayed.
 */
public final class RateViolationState {
    public record Decision(int level, boolean kick) {
    }

    private final Map<String, RateViolationLevel> levels = new HashMap<>();

    public synchronized Decision record(
            String family,
            Settings.RateFamilyPolicy policy,
            boolean globalVlEnabled,
            long nowNanos
    ) {
        if (policy == null || !policy.enabled()) {
            return new Decision(0, false);
        }
        if (!globalVlEnabled || policy.action() == Settings.RateAction.KICK) {
            return new Decision(policy.maxVl(), true);
        }
        RateViolationLevel level = levels.computeIfAbsent(
                family, ignored -> new RateViolationLevel());
        int current = level.add(
                policy.weight(),
                policy.minVl(),
                policy.maxVl(),
                policy.episodeSeconds() * 1_000_000_000L,
                policy.decaySeconds() * 1_000_000_000L,
                nowNanos
        );
        return new Decision(current, current >= policy.maxVl());
    }

    public synchronized int current(
            String family,
            Settings.RateFamilyPolicy policy,
            long nowNanos
    ) {
        RateViolationLevel level = levels.get(family);
        if (level == null || policy == null) {
            return 0;
        }
        return level.current(policy.decaySeconds() * 1_000_000_000L, nowNanos);
    }

    public synchronized void reset() {
        levels.clear();
    }
}
