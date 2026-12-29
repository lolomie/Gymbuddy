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
        Request(String id) { this.id = id; }
    }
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
                finally { active.compareAndSet(cancelled, null); }
                reply(target, cancelled.get() ? null : result, cancelled.get() ? "interrupted" : status);
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            active.compareAndSet(cancelled, null);
            reply(target, null, "busy");
        }
        return true;
    }

    private void cancel() {
        AtomicBoolean current = active.get();
        if (current != null) current.set(true);
    }

    @Override public boolean onUnbind(Intent intent) {
        AtomicBoolean request = active.get();
        if (request != null) {
            request.set(true);
            // An uninterruptible native initialization cannot block the app indefinitely.
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (active.get() == request && request.get() && isDedicatedProcess())
                    android.os.Process.killProcess(android.os.Process.myPid());
            }, 5000L);
        }
        return false;
    }
    @Override public void onDestroy() { cancel(); worker.shutdown(); super.onDestroy(); }

    private static void reply(Messenger target, String result, String status) {
        Message msg = Message.obtain(null, RESULT);
        Bundle data = new Bundle();
        data.putBoolean("ok", result != null && "answer".equals(status));
        data.putString("status", status);
        if (result != null) data.putString("answer", result);
        msg.setData(data);
        try { target.send(msg); } catch (RemoteException | RuntimeException ignored) { }
    }

    private boolean verify(File file, AtomicBoolean cancelled) throws Exception {
        if (!file.isFile() || file.length() != MODEL_BYTES) return false;
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[128 * 1024];
        long length = 0;
        try (FileInputStream input = new FileInputStream(file)) {
            int n;
            while ((n = input.read(buffer)) != -1) {
                if (cancelled.get()) return false;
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
    private String resourceBlock() {
        try {
            android.app.ActivityManager am = getSystemService(android.app.ActivityManager.class);
            if (am == null) return "resource_unknown";
            if (am.isLowRamDevice()) return "low_ram_device";
            android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            if (info.lowMemory) return "low_memory";
            if (info.availMem < 3L * 1024 * 1024 * 1024) return "available_ram";
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
                if (pm == null) return "resource_unknown";
                int thermal = pm.getCurrentThermalStatus();
                if (thermal < 0 || thermal > 6) return "resource_unknown";
                if (thermal >= android.os.PowerManager.THERMAL_STATUS_SEVERE) return "thermal_severe";
            }
            return null;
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

    private String infer(String prompt, AtomicBoolean cancelled) throws Exception {
        if (!isDedicatedProcess()) throw new IllegalStateException();
        phase("verify");
        File model = new File(new File(getNoBackupFilesDir(), "local-coach"), "qwen3-0.6b.litertlm");
        if (!verify(model, cancelled)) {
            if (cancelled.get()) return null;
            throw new IllegalStateException();
        }
        if (cancelled.get()) return null;
        // CPU is the conservative portable default; no vendor GPU libraries or network required.
        File cache = new File(getCacheDir(), "local-ai-runtime");
        if (!cache.isDirectory() && !cache.mkdirs()) throw new ResourceUnavailable("cache_unavailable");
        String block = resourceBlock();
        if (block != null) throw new ResourceUnavailable(block);
        if (cancelled.get()) return null;
        phase("initialize");
        Engine.Companion.setNativeMinLogSeverity(LogSeverity.INFINITY);
        Engine engine = new Engine(new EngineConfig(model.getAbsolutePath(), new Backend.CPU(2),
                null, null, 1536, null, cache.getAbsolutePath()));
        boolean initialized = false, callbackPending = false;
        boolean timedOut = false;
        Conversation conversation = null;
        try {
            engine.initialize();
            initialized = true;
            if (cancelled.get()) return null;
            ConversationConfig config = new ConversationConfig(null, Collections.emptyList(),
                    Collections.emptyList(), new SamplerConfig(20, 0.9, 0.25, 0), false,
                    null, Collections.emptyMap(), null);
            phase("conversation");
            conversation = engine.createConversation(config);
            StringBuilder output = new StringBuilder();
            AtomicBoolean bad = new AtomicBoolean(false);
            AtomicBoolean runtimeError = new AtomicBoolean(false);
            CountDownLatch done = new CountDownLatch(1);
            callbackPending = true;
            // Qwen3's documented non-thinking soft switch. Bound total engine
            // context, streamed characters and elapsed time because v0.13.1 has no
            // separate ThinkingConfig or maxOutputToken setting.
            phase("generate");
            conversation.sendMessageAsync(prompt + "\n/no_think", new MessageCallback() {
                @Override public void onMessage(com.google.ai.edge.litertlm.Message message) {
                    synchronized (output) {
                        if (bad.get() || cancelled.get()) return;
                        try {
                            String chunk = message.getContents().toString();
                            if (!message.getToolCalls().isEmpty() || output.length() + chunk.length() > MAX_OUTPUT) {
                                bad.set(true);
                            } else output.append(chunk);
                        } catch (RuntimeException | LinkageError ignored) {
                            runtimeError.set(true); bad.set(true);
                        }
                    }
                }
                @Override public void onDone() { done.countDown(); }
                @Override public void onError(Throwable error) { runtimeError.set(true); bad.set(true); done.countDown(); }
            }, Collections.emptyMap());
            long deadline = android.os.SystemClock.elapsedRealtime() + 30_000L;
            while (!done.await(100, TimeUnit.MILLISECONDS)) {
                if (cancelled.get() || bad.get() || android.os.SystemClock.elapsedRealtime() >= deadline) {
                    timedOut = !cancelled.get() && !bad.get() && android.os.SystemClock.elapsedRealtime() >= deadline;
                    conversation.cancelProcess();
                    if (!done.await(3, TimeUnit.SECONDS)) {
                        // Never close native objects while a generation callback is still live.
                        // This explicit private child process can be discarded safely on a stall.
                        android.os.Process.killProcess(android.os.Process.myPid());
                        return null;
                    }
                    break;
                }
            }
            callbackPending = false;
            if (cancelled.get()) return null;
            if (timedOut) throw new InferenceTimedOut();
            if (runtimeError.get()) throw new IllegalStateException();
            if (bad.get()) return null;
            synchronized (output) { return output.toString().trim(); }
        } finally {
            if (!callbackPending) {
                try { if (conversation != null) conversation.close(); }
                finally { if (initialized) engine.close(); }
            } else if (isDedicatedProcess()) {
                // A failed native async start/finish leaves callback ownership uncertain.
                // Discard only the private child process instead of closing live native state.
                android.os.Process.killProcess(android.os.Process.myPid());
            }
        }
    }
}
