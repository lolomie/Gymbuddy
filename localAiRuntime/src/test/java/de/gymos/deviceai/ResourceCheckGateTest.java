package de.gymos.deviceai;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

public class ResourceCheckGateTest {
    @Test public void initialPeriodicAndFinalChecksRemainBounded() {
        AtomicLong clock = new AtomicLong(1000L);
        AtomicReference<String> block = new AtomicReference<>();
        AtomicInteger checks = new AtomicInteger();
        ResourceCheckGate gate = new ResourceCheckGate(clock::get, () -> { checks.incrementAndGet(); return block.get(); });
        assertNull(gate.check(true)); assertEquals(1, checks.get());
        block.set("available_ram"); clock.set(1999L);
        assertNull(gate.check(false)); assertEquals(1, checks.get());
        clock.set(2000L); assertEquals("available_ram", gate.check(false)); assertEquals(2, checks.get());
        block.set("low_memory"); assertEquals("low_memory", gate.check(true)); assertEquals(3, checks.get());
        clock.set(1100L); assertEquals("low_memory", gate.check(false)); assertEquals(4, checks.get());
    }
}
