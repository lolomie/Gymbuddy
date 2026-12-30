package de.gymos.deviceai;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

public class MemoryPressurePolicyTest {
    private static final long G = 1024L * 1024L * 1024L;
    private static String sample(boolean pre, long total, long avail, long threshold, boolean low, boolean api, Integer thermal) {
        return MemoryPressurePolicy.block(pre, false, total, avail, threshold, low, api, thermal);
    }
    @Test public void initialFloorsAreNotLowered() {
        assertEquals("total_ram",sample(true,5*G-1,3*G,G,false,true,0));
        assertEquals("available_ram",sample(true,5*G,3*G-1,G,false,true,0));
        assertNull(sample(true,5*G,3*G,G,false,true,0));
        assertEquals("low_ram_device",MemoryPressurePolicy.block(true,true,6*G,4*G,G,false,true,0));
    }
    @Test public void activePressureIndependentOfInitialHeadroom() {
        assertNull(sample(false,6*G,2*G,G,false,true,2));
        assertEquals("low_memory",sample(false,6*G,G,G,false,true,0));
        assertEquals("low_memory",sample(false,6*G,2*G,G,true,true,0));
        assertEquals("thermal_severe",sample(false,6*G,2*G,G,false,true,3));
    }
    @Test public void missingAndImpossibleSignalsFailClosed() {
        assertEquals("resource_unknown",sample(false,0,0,G,false,true,0));
        assertEquals("resource_unknown",sample(false,6*G,7*G,G,false,true,0));
        assertEquals("resource_unknown",sample(false,6*G,-1,G,false,true,0));
        assertEquals("resource_unknown",sample(false,6*G,2*G,0,false,true,0));
        assertEquals("resource_unknown",sample(false,6*G,2*G,7*G,false,true,0));
        assertEquals("resource_unknown",sample(false,6*G,2*G,G,false,true,null));
        assertEquals("resource_unknown",sample(false,6*G,2*G,G,false,true,7));
        assertNull(sample(false,6*G,2*G,G,false,false,null));
    }
    @Test public void activePollCanStopAfterSafeInit() {
        AtomicLong now = new AtomicLong(1000);
        AtomicReference<String> block = new AtomicReference<>();
        ResourceCheckGate active = new ResourceCheckGate(now::get,block::get);
        assertNull(active.check(true));
        block.set("thermal_severe");
        now.set(1999);
        assertNull(active.check(false));
        now.set(2000);
        assertEquals("thermal_severe",active.check(false));
        block.set("low_memory");
        assertEquals("low_memory",active.check(true));
    }
}
