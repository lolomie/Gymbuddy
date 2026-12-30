package de.gymos.deviceai;

import java.util.concurrent.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProcessRequestGateTest {
    @Test public void exactOwnerAndStaleCallbacksCannotAffectNewRequest() {
        ProcessRequestGate<Object> gate = new ProcessRequestGate<>();
        Object old = new Object(), next = new Object();
        assertTrue(gate.acquire(old)); assertFalse(gate.acquire(next));
        assertFalse(gate.release(next)); assertFalse(gate.poisonAndClaimKill(next));
        assertTrue(gate.release(old)); assertTrue(gate.acquire(next));
        assertFalse(gate.release(old)); assertFalse(gate.poisonAndClaimKill(old));
        assertTrue(gate.release(next));
    }
    @Test public void uncertainNativeOwnerPoisonsProcessAndClaimsOnlyOneKill() {
        ProcessRequestGate<Object> gate = new ProcessRequestGate<>();
        Object old = new Object(), next = new Object();
        assertTrue(gate.acquire(old)); assertTrue(gate.poisonAndClaimKill(old));
        assertFalse(gate.poisonAndClaimKill(old)); assertFalse(gate.release(old));
        assertFalse(gate.acquire(next)); assertFalse(gate.poisonAndClaimKill(next));
        assertFalse(gate.acquire(old));
    }
    @Test public void concurrentServiceInstancesAdmitExactlyOneOwner() throws Exception {
        ProcessRequestGate<Object> gate = new ProcessRequestGate<>();
        Object old = new Object(), next = new Object();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> a=pool.submit(()->{start.await();return gate.acquire(old);});
            Future<Boolean> b=pool.submit(()->{start.await();return gate.acquire(next);});
            start.countDown();
            boolean first=a.get(2,TimeUnit.SECONDS), second=b.get(2,TimeUnit.SECONDS);
            assertTrue(first ^ second);
            assertFalse(gate.release(first ? next : old));
            assertTrue(gate.release(first ? old : next));
        } finally { pool.shutdownNow(); }
    }
    @Test public void pureFailureOrRejectedExecutorCanReleaseBeforeNativeStarts() {
        ProcessRequestGate<Object> gate = new ProcessRequestGate<>();
        Object old = new Object(), next = new Object();
        assertFalse(gate.acquire(null)); assertTrue(gate.acquire(old));
        assertTrue(gate.release(old)); assertTrue(gate.acquire(next)); assertTrue(gate.release(next));
    }
}
