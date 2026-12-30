package de.gymos.compactpilot;

import java.util.UUID;

/** Fixed test cases and artifact identity. No arbitrary question, path or URL enters the worker. */
final class PilotSpec {
    static final String ID = "compact_qwen3_6aa2daf_v1";
    static final long BYTES = 347251840L;
    static final String SHA256 = "2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139";
    static final String FILE = "compact.litertlm";
    static final int GENERATE = 100, CANCEL = 101, RESULT = 102;
    static final long MIN_TOTAL = 5L << 30, MIN_AVAILABLE = 3L << 30;
    static final long ABORT_AVAILABLE = 768L << 20;
    static final int MAX_OUTPUT = 240;
    enum Case {
        RIR("RIR", "RIR schätzt, wie viele technisch saubere Wiederholungen am Satzende noch möglich wären."),
        CARDIO("Cardio", "Kraft- und Ausdauertraining ergänzen sich."),
        GREETING("Begrüßung", "Hallo! Was möchtest du über dein Training wissen?");
        final String label, canonical;
        Case(String label, String canonical) { this.label = label; this.canonical = canonical; }
        String prompt() { return "Schreibe genau diesen deutschen Satz ohne weitere Wörter, Namen, Markdown, Zahlen, Links oder Kommentare. " + canonical; }
    }
    static Case testCase(String value) {
        if (value == null || value.length() > 16) return null;
        try { return Case.valueOf(value); } catch (IllegalArgumentException ignored) { return null; }
    }
    static boolean requestId(String id) { 
        if (id == null || id.length() != 36) return false;
        try { return UUID.fromString(id).toString().equals(id); } catch (IllegalArgumentException ignored) { return false; }
    }
    // Strict *literal* smoke criterion only. A different paraphrase is not assumed accurate.
    static boolean matches(Case test, String raw) {
        if (test == null || raw == null || raw.length() > MAX_OUTPUT) return false;
        String text = raw.trim().replaceAll("\\s+", " ");
        return text.equals(test.canonical);
    }
    static boolean literalPassProtocol(String status,String phase,String detail,boolean text,boolean thought,boolean validMetadata) {
        return !"literal_pass".equals(status) || ("OUTPUT".equals(phase) && "NONE".equals(detail) && text && !thought && validMetadata);
    }
    static long roundedMiB(long bytes) { return bytes < 0 ? -1 : ((bytes + (128L<<20)-1)/(128L<<20))*128L; }
}
