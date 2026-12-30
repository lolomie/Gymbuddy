package de.gymos.compactpilot;

import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Coarse resource recheck while hashing; no threshold or resource-policy changes. */
final class ResourceCheckGate {
    private final LongSupplier now;
    private final Supplier<String> block;
    private long lastCheck = -1L;
    ResourceCheckGate(LongSupplier now, Supplier<String> block) { this.now = now; this.block = block; }
    String check(boolean force) {
        long t = now.getAsLong();
        if (!force && lastCheck >= 0 && t >= lastCheck && t - lastCheck < 1000L) return null;
        lastCheck = t;
        return block.get();
    }
}
