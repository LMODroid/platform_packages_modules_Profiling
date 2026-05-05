/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package android.os.profiling;

import android.os.ProfilingResult;
import android.text.TextUtils;
import android.util.Log;

import com.android.internal.annotations.GuardedBy;
import com.android.internal.annotations.VisibleForTesting;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Handles trace redaction sequentially. TODO b/507852056: Add tests for this class. */
public final class TraceRedactor {
    private static final String TAG = TraceRedactor.class.getSimpleName();
    private static final boolean DEBUG = false;

    private volatile ExecutorService mExecutor;

    private final Object mLock = new Object();

    @GuardedBy("mLock")
    private final Map<String, CompletableFuture<Boolean>> mScheduledRedactions = new HashMap<>();

    /** Returns the executor for the redaction thread. */
    public Executor getRedactionThreadExecutor() {
        if (mExecutor == null) {
            // Double-check lock pattern for performant thread-safe init.
            synchronized (this) {
                if (mExecutor == null) {
                    mExecutor =
                            Executors.newSingleThreadExecutor(
                                    r -> {
                                        Thread t = new Thread(r, "Redactor");
                                        android.os.Process.setThreadPriority(
                                                android.os.Process.THREAD_PRIORITY_LOWEST);
                                        return t;
                                    });
                }
            }
        }
        return mExecutor;
    }

    /**
     * Schedules a redaction task for a tracing session if none has been scheduled yet.
     *
     * @param session The tracing session.
     * @param maxRuntimeMs Maximum runtime for redaction in milliseconds.
     * @return If a redaction is in progress, null will be returned. If no redaction is in progress,
     *     then a CompletableFuture will be returned which completes with true if successful, and
     *     false otherwise.
     */
    public CompletableFuture<Boolean> scheduleRedaction(TracingSession session, int maxRuntimeMs) {
        if (session == null) {
            return CompletableFuture.completedFuture(false);
        }

        synchronized (mLock) {
            CompletableFuture<Boolean> future = mScheduledRedactions.get(session.getKey());
            if (future == null) {
                future = performRedactionAsync(session, maxRuntimeMs);
                mScheduledRedactions.put(session.getKey(), future);
                return future;
            } else {
                if (DEBUG) {
                    Log.d(TAG, "Redaction already in progress for session " + session.getKey());
                }
                return null;
            }
        }
    }

    private CompletableFuture<Boolean> performRedactionAsync(
            TracingSession session, int maxRuntimeMs) {
        return CompletableFuture.supplyAsync(
                () -> {
                    boolean redactionSuccess = performRedaction(session, maxRuntimeMs);
                    synchronized (mLock) {
                        mScheduledRedactions.remove(session.getKey());
                    }
                    return redactionSuccess;
                },
                getRedactionThreadExecutor());
    }

    private boolean performRedaction(TracingSession session, int maxRuntimeMs) {
        try {
            android.os.Trace.beginSection("performRedaction " + session.getKey());
            if (TextUtils.isEmpty(session.getFileName())) {
                if (DEBUG) {
                    Log.e(TAG, "Session requires redaction but has no file to redact.");
                }

                session.setError(
                        ProfilingResult.ERROR_FAILED_POST_PROCESSING,
                        "Redaction failed due to missing file.");
                return false;
            }

            String tempTracePath = ProfilingService.sTempTracePath;
            File emptyRedactedTraceFile = new File(tempTracePath + session.getRedactedFileName());
            try {
                if (DEBUG) {
                    Log.d(
                            TAG,
                            "Start redaction, create empty file for redactor output="
                                    + session.getRedactedFileName());
                }
                emptyRedactedTraceFile.createNewFile();
            } catch (Exception exception) {
                Log.e(TAG, "Creating empty redacted file failed.", exception);
                session.setError(
                        ProfilingResult.ERROR_FAILED_POST_PROCESSING,
                        "Redaction failed to create file.");
                return false;
            }

            try {
                ProcessBuilder redactionProcess =
                        new ProcessBuilder(
                                "/apex/com.android.profiling/bin/trace_redactor",
                                tempTracePath + session.getFileName(),
                                tempTracePath + session.getRedactedFileName(),
                                session.getPackageName());

                Process process = redactionProcess.start();

                // This will perform a polled wait that wakes every 100 ms. If redaction
                // the expected wait time should not be so long as redaction's execution
                // is not delayed. However, if redactor every wants to be seriously delayed
                // it may be better to perform a non-polled wait like waitFor(long) to avoid
                // waking up the thread constantly.
                boolean completed = process.waitFor(maxRuntimeMs, TimeUnit.MILLISECONDS);

                if (!completed) {
                    // We do not expect time outs to occur, if they do, we want to know about them.
                    Log.e(TAG, "Redaction process has timed out");
                    process.destroyForcibly();
                    session.setError(
                            ProfilingResult.ERROR_FAILED_POST_PROCESSING, "Redaction timed out.");
                    return false;
                }

                int exitCode = process.exitValue();
                if (exitCode != 0) {
                    Log.e(TAG, "Redaction process failed with error code: " + exitCode);
                    session.setError(
                            ProfilingResult.ERROR_FAILED_POST_PROCESSING,
                            "Redaction failed with error code: " + exitCode);
                    return false;
                }

                return true;

            } catch (InterruptedException e) {
                if (DEBUG) {
                    Log.e(TAG, "Redaction interrupted", e);
                }
                session.setError(
                        ProfilingResult.ERROR_FAILED_POST_PROCESSING, "Redaction interrupted.");
                return false;
            } catch (Exception exception) {
                if (DEBUG) {
                    Log.e(TAG, "Redaction failed to run completely.", exception);
                }
                session.setError(
                        ProfilingResult.ERROR_FAILED_POST_PROCESSING,
                        "Redaction failed to complete.");
                return false;
            }
        } finally {
            android.os.Trace.endSection();
        }
    }
}
