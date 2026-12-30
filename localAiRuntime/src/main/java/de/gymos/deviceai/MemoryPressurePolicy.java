package de.gymos.deviceai;

/** Preflight retains 5/3 GiB; active checks use Android's pressure threshold after allocation. */
final class MemoryPressurePolicy {
    private static final long GIB = 1024L * 1024L * 1024L;
    static String block(boolean preflight, boolean lowRam, long total, long available,
                        long threshold, boolean lowMemory, boolean thermalApi, Integer thermal) {
        if (lowRam) return "low_ram_device";
        if (total <= 0 || available < 0 || available > total || threshold <= 0 || threshold > total) return "resource_unknown";
        if (total < 5 * GIB) return "total_ram";
        if (lowMemory || available <= threshold) return "low_memory";
        if (preflight && available < 3 * GIB) return "available_ram";
        if (thermalApi && (thermal == null || thermal < 0 || thermal > 6)) return "resource_unknown";
        if (thermalApi && thermal >= 3) return "thermal_severe";
        return null;
    }
}
