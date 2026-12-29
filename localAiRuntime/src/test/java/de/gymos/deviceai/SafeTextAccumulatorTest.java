package de.gymos.deviceai;

import org.junit.Test;
import static org.junit.Assert.*;

public class SafeTextAccumulatorTest {
    @Test public void chunksAndThoughtChannelAreSeparateAndLateChunksIgnored() {
        SafeTextAccumulator a=new SafeTextAccumulator(700);
        a.thought(); a.append("Hallo, "); a.append("viel Erfolg."); a.done();
        assertTrue(a.sawThought()); assertTrue(a.sawText());
        assertEquals("Hallo, viel Erfolg.",a.answer());
        a.append("late"); a.error();
        assertEquals("Hallo, viel Erfolg.",a.answer());
    }
    @Test public void deliberateCapSurvivesCancellationCallback() {
        SafeTextAccumulator a=new SafeTextAccumulator(4);
        a.append("1234"); a.append("5"); a.error();
        assertEquals(SafeTextAccumulator.Stop.OUTPUT_LIMIT,a.stop()); assertNull(a.answer());
    }
    @Test public void toolsUnsupportedAndUnexpectedCallbackErrorsNeverProvideText() {
        for(SafeTextAccumulator.Stop stop:new SafeTextAccumulator.Stop[]{SafeTextAccumulator.Stop.TOOL_CALL,SafeTextAccumulator.Stop.UNSUPPORTED,SafeTextAccumulator.Stop.CALLBACK_ERROR}) {
            SafeTextAccumulator a=new SafeTextAccumulator(700);
            a.append("before"); a.reject(stop); a.error(); a.append("after");
            assertEquals(stop,a.stop()); assertNull(a.answer());
        }
        SafeTextAccumulator unknown=new SafeTextAccumulator(700);
        unknown.error(); assertEquals(SafeTextAccumulator.Stop.CALLBACK_ERROR,unknown.stop());
        assertNull(unknown.answer());
    }
    @Test public void rawThinkMarkersRemainUnmodifiedForAppGuardAndChannelOnlyIsEmpty() {
        SafeTextAccumulator a=new SafeTextAccumulator(700);
        a.append("<th"); a.append("ink>raw</think>"); a.done();
        assertEquals("<think>raw</think>",a.answer()); // app's unchanged output guard rejects this
        SafeTextAccumulator b=new SafeTextAccumulator(700);
        b.thought(); b.done(); assertEquals("",b.answer()); assertFalse(b.sawText());
    }
}
