package de.gymos.compactpilot;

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

/** Standalone lab isolated process, fixed public synthetic cases only. */
public final class CompactPilotService extends Service {
    private static final int GENERATE = PilotSpec.GENERATE, CANCEL = PilotSpec.CANCEL, RESULT = PilotSpec.RESULT;
    private static final long MODEL_BYTES = PilotSpec.BYTES;
    private static final String MODEL_SHA256 = PilotSpec.SHA256;
    private static final int MAX_OUTPUT = PilotSpec.MAX_OUTPUT;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final class Request extends AtomicBoolean {
        final String id;
        final PilotSpec.Case test;
        long sampledPssMiB = -1;
        final long started = android.os.SystemClock.elapsedRealtime();
        volatile long verifyDone = -1, initDone = -1, generateStart = -1, firstText = -1;
        volatile String phase = "START", detail = "NONE";
        volatile boolean sawText, sawThought;
        Request(String id, PilotSpec.Case test) { this.id = id; this.test = test; }
        void sample() { try { sampledPssMiB = Math.max(sampledPssMiB, PilotSpec.roundedMiB(android.os.Debug.getPss()*1024L)); } catch (RuntimeException ignored) {} }
        String bucket(long elapsed) {
            if (elapsed < 0) return "UNKNOWN";
            if (elapsed < 1000) return "LT1S";
            if (elapsed < 5000) return "LT5S";
            if (elapsed < 15000) return "LT15S";
            if (elapsed < 30000) return "LT30S";
            return "GE30S";
        }
    }
    private static final AtomicReference<Request> active = new AtomicReference<>(); // process-wide, even across service rebind
    private volatile Request owned;
    private final Messenger inbound = new Messenger(new Handler(Looper.getMainLooper(), this::handle));

    @Override public IBinder onBind(Intent intent) { return inbound.getBinder(); }

    private boolean handle(Message msg) {
        try { return handleMessage(msg); }
        catch (RuntimeException ignored) {
            if (msg.replyTo != null) reply(msg.replyTo, "runtime", null);
            return true;
        }
    }

    private boolean handleMessage(Message msg) {
        if (msg.what == CANCEL) {
            Request current = active.get();
            if (current != null && current == owned && current.id.equals(msg.getData().getString("requestId"))) current.set(true);
            return true;
        }
        if (msg.what != GENERATE || msg.replyTo == null) return false;
        if (!isDedicatedProcess()) return false;
        PilotSpec.Case test = PilotSpec.testCase(msg.getData().getString("caseId"));
        Messenger target = msg.replyTo;
        String id = msg.getData().getString("requestId", "");
        if (!PilotSpec.requestId(id) || test == null || !PilotSpec.ID.equals(msg.getData().getString("modelId")) || !msg.getData().getBoolean("consent",false)) return false;
        Request cancelled = new Request(id,test);
        if (!active.compareAndSet(null, cancelled)) { reply(target, "busy", cancelled); return true; }
        owned=cancelled;
        try {
            worker.execute(() -> {
                String result = null;
                String status = "rejected";
                try {
                    result = infer(test.prompt(), cancelled);
                    if (result != null && !result.trim().isEmpty()) status = PilotSpec.matches(test,result) && !cancelled.sawThought ? "literal_pass" : "review";
                } catch (ResourceUnavailable ex) { status = ex.code; }
                catch (InferenceTimedOut ignored) { status = "timeout"; }
                catch (Exception | LinkageError | OutOfMemoryError ignored) { status = "runtime"; }
                finally { if (owned == cancelled) owned=null; active.compareAndSet(cancelled, null); }
                reply(target, cancelled.get() ? "interrupted" : status, cancelled);
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            if (owned==cancelled) owned=null; active.compareAndSet(cancelled, null);
            reply(target, "busy", cancelled);
        }
        return true;
    }

    private void cancel() {
        Request current=owned;
        if (current != null && active.get()==current) current.set(true);
    }

    @Override public boolean onUnbind(Intent intent) {
        Request request=owned;
        if (request != null && active.get()==request) {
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

    private static void reply(Messenger target, String status, Request request) {
        Message msg = Message.obtain(null, RESULT);
        Bundle data = new Bundle();
        data.putString("status", status); // No candidate output crosses IPC.
        if (request != null) {
            data.putString("requestId", request.id); data.putString("modelId", PilotSpec.ID); data.putString("caseId", request.test.name());
            data.putLong("sampledPssMiB", request.sampledPssMiB);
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
        return (getPackageName() + ":compactai").equals(name);
    }

    private static final class ResourceUnavailable extends Exception {
        final String code;
        ResourceUnavailable(String code) { this.code = code; }
    }
    private static final class InferenceTimedOut extends Exception {}
    private String resourceBlock() {return PilotResources.check(this,false);}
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
        ResourceCheckGate gate = new ResourceCheckGate(android.os.SystemClock::elapsedRealtime, this::resourceBlock);
        String block = gate.check(true);
        if (block != null) throw new ResourceUnavailable(block);
        cancelled.phase = "VERIFY"; phase("verify");
        File model = PilotStorage.model(getNoBackupFilesDir());
        if (!verify(model, cancelled, gate)) {
            if (cancelled.get()) return null;
            cancelled.detail = "MODEL_INTEGRITY"; throw new IllegalStateException();
        }
        cancelled.verifyDone = android.os.SystemClock.elapsedRealtime();
        if (cancelled.get()) return null;
        // CPU is the conservative portable default; no vendor GPU libraries or network required.
        File cache = new File(getCacheDir(), "compact-pilot-cache");
        if (!cache.isDirectory() && !cache.mkdirs()) throw new ResourceUnavailable("cache_unavailable");
        block = gate.check(true);
        if (block != null) throw new ResourceUnavailable(block);
        if (cancelled.get()) return null;
        cancelled.phase = "INITIALIZE"; phase("initialize");
        Engine.Companion.setNativeMinLogSeverity(LogSeverity.INFINITY);
        Engine engine = new Engine(new EngineConfig(model.getAbsolutePath(), new Backend.CPU(2),
                null, null, 1024, null, cache.getAbsolutePath()));
        boolean initialized = false, callbackPending = false;
        boolean timedOut = false;
        Conversation conversation = null;
        try {
            cancelled.sample();
            engine.initialize();
            initialized = true;
            cancelled.initDone = android.os.SystemClock.elapsedRealtime();
            cancelled.sample();
            String afterInit=PilotResources.check(this,true);
            if(afterInit!=null)throw new ResourceUnavailable(afterInit);
            if (cancelled.get()) return null;
            ConversationConfig config = new ConversationConfig(null, Collections.emptyList(),
                    Collections.emptyList(), new SamplerConfig(20, 0.9, 0.25, 0), false,
                    null, Collections.emptyMap(), null);
            cancelled.phase = "CONVERSATION"; phase("conversation");
            conversation = engine.createConversation(config);
            String afterConversation=PilotResources.check(this,true);
            if(afterConversation!=null)throw new ResourceUnavailable(afterConversation);
            if(cancelled.get())return null;
            SafeTextAccumulator output = new SafeTextAccumulator(MAX_OUTPUT);
            CountDownLatch done = new CountDownLatch(1);
            callbackPending = true;
            // No-think behavior is baked into this fixed model. No user text or tools.
            cancelled.phase = "GENERATE"; phase("generate");
            cancelled.generateStart = android.os.SystemClock.elapsedRealtime();
            long deadline = android.os.SystemClock.elapsedRealtime() + 30_000L;
            conversation.sendMessageAsync(prompt, new MessageCallback() {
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
            ResourceCheckGate generationGate = new ResourceCheckGate(android.os.SystemClock::elapsedRealtime, () -> {cancelled.sample(); return PilotResources.check(this,true);});
            String duringGeneration=null;
            while (!done.await(100, TimeUnit.MILLISECONDS)) {
                duringGeneration=generationGate.check(false);
                if (cancelled.get() || duringGeneration!=null || output.stop() != SafeTextAccumulator.Stop.NONE || android.os.SystemClock.elapsedRealtime() >= deadline) {
                    timedOut = !cancelled.get() && duringGeneration==null && output.stop() == SafeTextAccumulator.Stop.NONE && android.os.SystemClock.elapsedRealtime() >= deadline;
                    conversation.cancelProcess();
                    if (!done.await(3, TimeUnit.SECONDS)) {
                        // Never close native objects while a generation callback is still live.
                        // This explicit private child process can be discarded safely on a stall.
                        if(isDedicatedProcess()) android.os.Process.killProcess(android.os.Process.myPid());
                        return null;
                    }
                    break;
                }
            }
            callbackPending = false;
            cancelled.sample();
            if(duringGeneration!=null) throw new ResourceUnavailable(duringGeneration);
            String afterOutput=PilotResources.check(this,true);
            if(afterOutput!=null)throw new ResourceUnavailable(afterOutput);
            if(android.os.SystemClock.elapsedRealtime()>=deadline && !cancelled.get()) timedOut=true;
            cancelled.sawText = output.sawText();
            cancelled.sawThought = output.sawThought();
            cancelled.detail = output.stop().name();
            if (cancelled.get()) return null;
            if (timedOut) { cancelled.detail = "TIMEOUT"; throw new InferenceTimedOut(); }
            if (output.stop() == SafeTextAccumulator.Stop.CALLBACK_ERROR) throw new IllegalStateException();
            if (output.stop() != SafeTextAccumulator.Stop.NONE) return null;
            String answer = output.answer();
            cancelled.phase = "OUTPUT";
            if (answer == null || answer.isEmpty()) cancelled.detail = "OUTPUT_EMPTY";
            return answer;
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
