package de.gymos.deviceai;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.Conversation;
import com.google.ai.edge.litertlm.ConversationConfig;
import com.google.ai.edge.litertlm.Content;
import com.google.ai.edge.litertlm.Role;
import com.google.ai.edge.litertlm.Engine;
import com.google.ai.edge.litertlm.EngineConfig;
import com.google.ai.edge.litertlm.MessageCallback;
import com.google.ai.edge.litertlm.LogSeverity;
import com.google.ai.edge.litertlm.SamplerConfig;
import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Private runtime process: native crash/OOM does not take down the training app. */
public final class LocalAiService extends Service {
    private static final int GENERATE = 100, CANCEL = 101, RESULT = 102;
    private static final long MODEL_BYTES = 614236160L;
    private static final String MODEL_SHA256 = "555579ff2f4fd13379abe69c1c3ab5200f7338bc92471557f1d6614a6e5ab0b4";
    private static final int MAX_PROMPT = 2000, MAX_OUTPUT = 700;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final class Request extends AtomicBoolean {
        final String id;
        final AtomicBoolean teardownWatchdog = new AtomicBoolean();
        final long started = android.os.SystemClock.elapsedRealtime();
        volatile long verifyDone = -1, initDone = -1, generateStart = -1, firstText = -1;
        volatile String phase = "START", detail = "NONE";
        volatile boolean sawText, sawThought;
        Request(String id) { this.id = id; }
        String bucket(long elapsed) {
            if (elapsed < 0) return "UNKNOWN";
            if (elapsed < 1000) return "LT1S";
            if (elapsed < 5000) return "LT5S";
            if (elapsed < 15000) return "LT15S";
            if (elapsed < 30000) return "LT30S";
            return "GE30S";
        }
    }
    private static final ProcessRequestGate<Request> PROCESS_GATE = new ProcessRequestGate<>();
    private final AtomicReference<Request> active = new AtomicReference<>();
    private final Messenger inbound = new Messenger(new Handler(Looper.getMainLooper(), this::handle));

    @Override public IBinder onBind(Intent intent) { return inbound.getBinder(); }

    private boolean handle(Message msg) {
        try { return handleMessage(msg); }
        catch (RuntimeException ignored) {
            if (msg.replyTo != null) reply(msg.replyTo, null, "runtime");
            return true;
        }
    }

    private boolean handleMessage(Message msg) {
        if (msg.what == CANCEL) {
            Request current = active.get();
            if (current != null && current.id.equals(msg.getData().getString("requestId"))) current.set(true);
            return true;
        }
        if (msg.what != GENERATE || msg.replyTo == null) return false;
        String prompt = msg.getData().getString("prompt", "");
        Messenger target = msg.replyTo;
        String id = msg.getData().getString("requestId", "");
        if (prompt.isEmpty() || prompt.length() > MAX_PROMPT || id.length() != 36) { reply(target, null, "rejected"); return true; }
        Request cancelled = new Request(id);
        if (!active.compareAndSet(null, cancelled)) { reply(target, null, "busy"); return true; }
        if (!PROCESS_GATE.acquire(cancelled)) {
            active.compareAndSet(cancelled, null); reply(target, null, "busy"); return true;
        }
        try {
            worker.execute(() -> {
                String result = null;
                String status = "rejected";
                try {
                    result = infer(prompt, cancelled);
                    if (result != null && !result.trim().isEmpty()) status = "answer";
                } catch (ResourceUnavailable ex) { status = ex.code; }
                catch (InferenceTimedOut ignored) { status = "timeout"; }
                catch (Exception | LinkageError | OutOfMemoryError ignored) { status = "runtime"; }
                finally { active.compareAndSet(cancelled, null); PROCESS_GATE.release(cancelled); }
                reply(target, cancelled.get() ? null : result, cancelled.get() ? "interrupted" : status, cancelled);
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            active.compareAndSet(cancelled, null); PROCESS_GATE.release(cancelled);
            reply(target, null, "busy");
        }
        return true;
    }

    private void discardOwned(Request request) {
        // Poison before trying the dedicated-process kill; never admit another engine if it returns.
        if (PROCESS_GATE.poisonAndClaimKill(request) && isDedicatedProcess())
            android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void cancelOwnedWithDeadline() {
        Request request = active.get();
        if (request == null) return;
        request.set(true);
        if (request.teardownWatchdog.compareAndSet(false, true)) {
            // An uninterruptible native initialization cannot block the app indefinitely.
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (active.get() == request && request.get()) discardOwned(request);
            }, 5000L);
        }
    }

    @Override public boolean onUnbind(Intent intent) {
        cancelOwnedWithDeadline();
        return false;
    }
    @Override public void onDestroy() { cancelOwnedWithDeadline(); worker.shutdown(); super.onDestroy(); }

    private static void reply(Messenger target, String result, String status) { reply(target,result,status,null); }
    private static void reply(Messenger target, String result, String status, Request request) {
        Message msg = Message.obtain(null, RESULT);
        Bundle data = new Bundle();
        data.putBoolean("ok", result != null && "answer".equals(status));
        data.putString("status", status);
        if (result != null) data.putString("answer", result);
        if (request != null) {
            data.putString("workerPhase", request.phase);
            data.putString("workerDetail", request.detail);
            data.putString("verifyTime", request.bucket(request.verifyDone < 0 ? -1 : request.verifyDone-request.started));
            data.putString("initTime", request.bucket(request.initDone < 0 || request.verifyDone < 0 ? -1 : request.initDone-request.verifyDone));
            data.putString("firstTextTime", request.bucket(request.firstText < 0 || request.generateStart < 0 ? -1 : request.firstText-request.generateStart));
            data.putString("totalTime", request.bucket(android.os.SystemClock.elapsedRealtime()-request.started));
            data.putBoolean("sawText", request.sawText);
            data.putBoolean("sawThought", request.sawThought);
        }
        msg.setData(data);
        try { target.send(msg); } catch (RemoteException | RuntimeException ignored) { }
    }

    private boolean verify(File file, AtomicBoolean cancelled, ResourceCheckGate gate) throws Exception {
        if (!file.isFile() || file.length() != MODEL_BYTES) return false;
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[128 * 1024];
        long length = 0;
        try (FileInputStream input = new FileInputStream(file)) {
            int n;
            while ((n = input.read(buffer)) != -1) {
                if (cancelled.get()) return false;
                String block = gate.check(false);
                if (block != null) throw new ResourceUnavailable(block);
                length += n;
                if (length > MODEL_BYTES) return false;
                sha.update(buffer, 0, n);
            }
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : sha.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
        return length == MODEL_BYTES && MODEL_SHA256.contentEquals(hex);
    }

    private boolean isDedicatedProcess() {
        String name = null;
        if (android.os.Build.VERSION.SDK_INT >= 28) name = android.app.Application.getProcessName();
        else {
            android.app.ActivityManager am = getSystemService(android.app.ActivityManager.class);
            java.util.List<android.app.ActivityManager.RunningAppProcessInfo> processes = am == null ? null : am.getRunningAppProcesses();
            if (processes != null) for (android.app.ActivityManager.RunningAppProcessInfo proc : processes) {
                if (proc.pid == android.os.Process.myPid()) { name = proc.processName; break; }
            }
        }
        return (getPackageName() + ":localai").equals(name);
    }

    private static final class ResourceUnavailable extends Exception {
        final String code;
        ResourceUnavailable(String code) { this.code = code; }
    }
    private static final class InferenceTimedOut extends Exception {}
    private String resourceBlock(boolean preflight) {
        try {
            android.app.ActivityManager am = getSystemService(android.app.ActivityManager.class);
            if (am == null) return "resource_unknown";
            android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            boolean thermalApi = android.os.Build.VERSION.SDK_INT >= 29;
            Integer thermal = null;
            if (thermalApi) {
                android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
                if (pm == null) return "resource_unknown";
                thermal = pm.getCurrentThermalStatus();
            }
            return MemoryPressurePolicy.block(preflight, am.isLowRamDevice(), info.totalMem,
                    info.availMem, info.threshold, info.lowMemory, thermalApi, thermal);
        } catch (RuntimeException ignored) { return "resource_unknown"; }
    }
    private void phase(String value) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            try {
                android.app.ActivityManager am = getSystemService(android.app.ActivityManager.class);
                if (am != null) am.setProcessStateSummary(value.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            } catch (RuntimeException ignored) { }
        }
    }

    private String infer(String prompt, Request cancelled) throws Exception {
        if (!isDedicatedProcess()) throw new IllegalStateException();
        if (cancelled.get()) return null;
        ResourceCheckGate gate = new ResourceCheckGate(android.os.SystemClock::elapsedRealtime, () -> resourceBlock(true));
        String block = gate.check(true);
        if (block != null) throw new ResourceUnavailable(block);
        cancelled.phase = "VERIFY"; phase("verify");
        File model = new File(new File(getNoBackupFilesDir(), "local-coach"), "qwen3-0.6b.litertlm");
        if (!verify(model, cancelled, gate)) {
            if (cancelled.get()) return null;
            cancelled.detail = "MODEL_INTEGRITY"; throw new IllegalStateException();
        }
        cancelled.verifyDone = android.os.SystemClock.elapsedRealtime();
        if (cancelled.get()) return null;
        // CPU is the conservative portable default; no vendor GPU libraries or network required.
        File cache = new File(getCacheDir(), "local-ai-runtime");
        if (!cache.isDirectory() && !cache.mkdirs()) throw new ResourceUnavailable("cache_unavailable");
        block = gate.check(true);
        if (block != null) throw new ResourceUnavailable(block);
        if (cancelled.get()) return null;
        cancelled.phase = "INITIALIZE"; phase("initialize");
        Engine engine = null;
        boolean initialized = false, callbackPending = false, creatingConversation = false;
        boolean timedOut = false;
        Conversation conversation = null;
        try {
            Engine.Companion.setNativeMinLogSeverity(LogSeverity.INFINITY);
            engine = new Engine(new EngineConfig(model.getAbsolutePath(), new Backend.CPU(2),
                    null, null, 1536, null, cache.getAbsolutePath()));
            engine.initialize();
            initialized = true;
            cancelled.initDone = android.os.SystemClock.elapsedRealtime();
            if (cancelled.get()) return null;
            ResourceCheckGate activePressure = new ResourceCheckGate(android.os.SystemClock::elapsedRealtime,
                    () -> resourceBlock(false));
            block = activePressure.check(true);
            if (block != null) throw new ResourceUnavailable(block);
            ConversationConfig config = new ConversationConfig(null, Collections.emptyList(),
                    Collections.emptyList(), new SamplerConfig(20, 0.9, 0.25, 0), false,
                    null, Collections.emptyMap(), null);
            cancelled.phase = "CONVERSATION"; phase("conversation");
            creatingConversation = true;
            conversation = engine.createConversation(config);
            creatingConversation = false;
            SafeTextAccumulator output = new SafeTextAccumulator(MAX_OUTPUT);
            CountDownLatch done = new CountDownLatch(1);
            block = activePressure.check(true);
            if (block != null) throw new ResourceUnavailable(block);
            if (cancelled.get()) return null;
            callbackPending = true;
            // Qwen3's documented non-thinking soft switch. Bound total engine
            // context, streamed characters and elapsed time because v0.13.1 has no
            // separate ThinkingConfig or maxOutputToken setting.
            cancelled.phase = "GENERATE"; phase("generate");
            cancelled.generateStart = android.os.SystemClock.elapsedRealtime();
            conversation.sendMessageAsync(prompt + "\n/no_think", new MessageCallback() {
                @Override public void onMessage(com.google.ai.edge.litertlm.Message message) {
                    if (cancelled.get()) return;
                    try {
                        if (message.getRole() != Role.MODEL) { output.reject(SafeTextAccumulator.Stop.UNSUPPORTED); return; }
                        if (!message.getToolCalls().isEmpty()) { output.reject(SafeTextAccumulator.Stop.TOOL_CALL); return; }
                        for (String channel : message.getChannels().keySet()) {
                            if (!"thought".equals(channel)) { output.reject(SafeTextAccumulator.Stop.UNSUPPORTED); return; }
                            output.thought(); // Do not access or store the channel value.
                        }
                        for (Content content : message.getContents().getContents()) {
                            if (!(content instanceof Content.Text)) { output.reject(SafeTextAccumulator.Stop.UNSUPPORTED); return; }
                            String text = ((Content.Text) content).getText();
                            output.append(text);
                            if (output.sawText() && cancelled.firstText < 0)
                                cancelled.firstText = android.os.SystemClock.elapsedRealtime();
                        }
                    } catch (RuntimeException | LinkageError ignored) { output.reject(SafeTextAccumulator.Stop.CALLBACK_ERROR); }
                }
                @Override public void onDone() { output.done(); done.countDown(); }
                @Override public void onError(Throwable error) { output.error(); done.countDown(); }
            }, Collections.emptyMap());
            long deadline = android.os.SystemClock.elapsedRealtime() + 30_000L;
            String pressure = null;
            while (!done.await(100, TimeUnit.MILLISECONDS)) {
                boolean stopping = cancelled.get() || output.stop() != SafeTextAccumulator.Stop.NONE || android.os.SystemClock.elapsedRealtime() >= deadline;
                if (!stopping) pressure = activePressure.check(false);
                if (stopping || pressure != null) {
                    timedOut = pressure == null && !cancelled.get() && output.stop() == SafeTextAccumulator.Stop.NONE && android.os.SystemClock.elapsedRealtime() >= deadline;
                    conversation.cancelProcess();
                    if (!done.await(3, TimeUnit.SECONDS)) {
                        // Never close native objects while a generation callback is still live.
                        // This explicit private child process can be discarded safely on a stall.
                        discardOwned(cancelled);
                        throw new IllegalStateException("native cancellation unacknowledged");
                    }
                    break;
                }
            }
            callbackPending = false;
            cancelled.sawText = output.sawText();
            cancelled.sawThought = output.sawThought();
            cancelled.detail = output.stop().name();
            if (cancelled.get()) return null;
            if (timedOut) { cancelled.detail = "TIMEOUT"; throw new InferenceTimedOut(); }
            if (pressure != null) throw new ResourceUnavailable(pressure);
            if (output.stop() == SafeTextAccumulator.Stop.CALLBACK_ERROR) throw new IllegalStateException();
            if (output.stop() != SafeTextAccumulator.Stop.NONE) return null;
            block = activePressure.check(true);
            if (block != null) throw new ResourceUnavailable(block);
            if (cancelled.get()) return null;
            String answer = output.answer();
            cancelled.phase = "OUTPUT";
            if (answer == null || answer.isEmpty()) cancelled.detail = "OUTPUT_EMPTY";
            return answer;
        } finally {
            if (!initialized || creatingConversation || callbackPending) {
                // Allocation, async ownership, or termination is uncertain: never reuse this process.
                discardOwned(cancelled);
                throw new IllegalStateException("native ownership uncertain");
            } else {
                try {
                    if (conversation != null) conversation.close();
                    engine.close();
                } catch (Exception | Error failure) {
                    // Do not close another native object after an uncertain teardown.
                    discardOwned(cancelled);
                    throw failure;
                }
            }
        }
    }
}
