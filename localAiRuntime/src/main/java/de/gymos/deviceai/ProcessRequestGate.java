package de.gymos.deviceai;

/** One native engine request per process; an uncertain owner poisons this process until it exits. */
final class ProcessRequestGate<T> {
    private T owner;
    private boolean poisoned, killClaimed;
    synchronized boolean acquire(T request) {
        if (request == null || owner != null || poisoned) return false;
        owner = request; return true;
    }
    synchronized boolean release(T request) {
        if (request == null || owner != request || poisoned) return false;
        owner = null; return true;
    }
    synchronized boolean poisonAndClaimKill(T request) {
        if (request == null || owner != request) return false;
        poisoned = true;
        if (killClaimed) return false;
        killClaimed = true;
        return true;
    }
}
