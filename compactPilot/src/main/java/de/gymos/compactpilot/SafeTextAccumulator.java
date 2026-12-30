package de.gymos.compactpilot;

/** Bounded in-memory stream accumulator; diagnostic fields contain no content. */
final class SafeTextAccumulator {
    enum Stop { NONE, OUTPUT_LIMIT, UNSUPPORTED, TOOL_CALL, CALLBACK_ERROR }
    private final StringBuilder output = new StringBuilder();
    private final int limit;
    private Stop stop = Stop.NONE;
    private boolean done, sawText, sawThought;
    SafeTextAccumulator(int limit) { this.limit = limit; }
    synchronized void thought() { if (!done && stop == Stop.NONE) sawThought = true; }
    synchronized void reject(Stop why) { if (!done && stop == Stop.NONE) stop = why; }
    synchronized void append(String text) {
        if (done || stop != Stop.NONE) return;
        if (text == null) { stop = Stop.UNSUPPORTED; return; }
        if (text.length() > limit - output.length()) { stop = Stop.OUTPUT_LIMIT; return; }
        output.append(text);
        if (!text.isEmpty()) sawText = true;
    }
    synchronized void done() { done = true; }
    synchronized void error() {
        // A callback invoked by deliberate output-limit/tool cancellation cannot
        // overwrite the original bounded stop reason.
        if (!done && stop == Stop.NONE) stop = Stop.CALLBACK_ERROR;
        done = true;
    }
    synchronized Stop stop() { return stop; }
    synchronized boolean sawText() { return sawText; }
    synchronized boolean sawThought() { return sawThought; }
    synchronized String answer() { return done && stop == Stop.NONE ? output.toString().trim() : null; }
}
