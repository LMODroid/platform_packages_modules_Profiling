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

import android.os.QueuedResultsWrapper;
import android.util.SparseArray;

import com.android.internal.annotations.VisibleForTesting;
import com.android.profiling.utils.FilePersistenceHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * In-memory store and disk persistence manager for pending profiling results.
 *
 * <p>This store maintains completed {@link TracingSession} objects grouped by calling UID,
 * representing profiling results (such as Java heap dumps, heap profiles, system traces, and stack
 * samples) awaiting delivery to client applications.
 *
 * <h3>Lifecycle & Persistence</h3>
 *
 * <ul>
 *   <li><b>Addition:</b> Completed or generated profiling session results are stored in memory via
 *       {@link #addSession(int, TracingSession)} or {@link #addSessions(int, List)}.
 *   <li><b>Disk Persistence:</b> To preserve pending results across service restarts or device
 *       reboots, the sessions are serialized to disk using {@link FilePersistenceHelper} as a
 *       protobuf structure. On service initialization, {@link #loadFromDisk()} restores saved
 *       sessions back into memory.
 *   <li><b>Removal & Cleanup:</b> Sessions are removed when they are successfully delivered to the
 *       client, manually cleared (via {@link #remove(int)} or {@link #clear()}), or purged after
 *       exceeding the maximum retention duration (via {@link #cleanupOldSessions(long)}).
 * </ul>
 *
 * <h3>Thread Safety</h3>
 *
 * <p>All read, write, clear, and disk persistence operations are synchronized on an internal lock,
 * guaranteeing thread-safe access across concurrent binder service calls and background persistence
 * tasks.
 */
public class PendingProfilingResultStore {
    private static final String TAG = PendingProfilingResultStore.class.getSimpleName();

    private final SparseArray<List<TracingSession>> mQueue = new SparseArray<>();
    private boolean mNeedsPersistToDisk = false;
    private final File mPersistFile;
    private final Object mLock = new Object();

    /**
     * Creates an instance of {@link PendingProfilingResultStore}.
     *
     * @param persistFile File used for persisting pending profiling results to disk.
     */
    public PendingProfilingResultStore(File persistFile) {
        mPersistFile = persistFile;
    }

    /**
     * Adds a single profiling session result to the store for the specified UID and marks the store
     * dirty.
     *
     * @param uid The client UID.
     * @param session The session result to add.
     */
    public void addSession(int uid, TracingSession session) {
        synchronized (mLock) {
            getOrCreateSessions(uid).add(session);
            mNeedsPersistToDisk = true;
        }
    }

    /**
     * Adds a list of profiling session results to the store for the specified UID and marks the
     * store dirty.
     *
     * @param uid The client UID.
     * @param sessions The list of session results to add.
     */
    public void addSessions(int uid, List<TracingSession> sessions) {
        synchronized (mLock) {
            if (sessions == null || sessions.isEmpty()) {
                return;
            }
            getOrCreateSessions(uid).addAll(sessions);
            mNeedsPersistToDisk = true;
        }
    }

    /**
     * Removes a specific profiling session from the store for the specified UID.
     *
     * @param uid The client UID.
     * @param session The session to remove.
     * @return {@code true} if the session was removed, {@code false} otherwise.
     */
    boolean removeSession(int uid, TracingSession session) {
        synchronized (mLock) {
            List<TracingSession> sessions = mQueue.get(uid);
            if (sessions != null) {
                boolean removed = sessions.remove(session);
                if (removed) {
                    mNeedsPersistToDisk = true;
                    if (sessions.isEmpty()) {
                        mQueue.remove(uid);
                    }
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Removes and returns all pending profiling sessions for the specified UID.
     *
     * @param uid The client UID.
     * @return The list of removed sessions, or {@code null} if none were found.
     */
    List<TracingSession> remove(int uid) {
        synchronized (mLock) {
            List<TracingSession> sessions = mQueue.get(uid);
            if (sessions != null) {
                mQueue.remove(uid);
                mNeedsPersistToDisk = true;
            }
            return sessions;
        }
    }

    /**
     * Clears all profiling sessions from the store across all UIDs and returns them.
     *
     * @return The list of all sessions that were in the store.
     */
    public List<TracingSession> clear() {
        synchronized (mLock) {
            List<TracingSession> allSessions = new ArrayList<>();
            if (mQueue.size() > 0) {
                for (int i = 0; i < mQueue.size(); i++) {
                    List<TracingSession> sessions = mQueue.valueAt(i);
                    if (sessions != null) {
                        allSessions.addAll(sessions);
                    }
                }
                mQueue.clear();
                mNeedsPersistToDisk = true;
            }
            return allSessions;
        }
    }

    /**
     * Returns a thread-safe deep copy of the underlying UID-to-sessions store map.
     *
     * @return A copy of the store map.
     */
    SparseArray<List<TracingSession>> getResultsCopy() {
        synchronized (mLock) {
            SparseArray<List<TracingSession>> copy = new SparseArray<>(mQueue.size());
            for (int i = 0; i < mQueue.size(); i++) {
                copy.put(mQueue.keyAt(i), new ArrayList<>(mQueue.valueAt(i)));
            }
            return copy;
        }
    }

    /**
     * Returns the total number of UIDs with pending profiling sessions in the store.
     *
     * @return The count of UIDs in the store.
     */
    public int size() {
        synchronized (mLock) {
            return mQueue.size();
        }
    }

    /**
     * Checks whether the store contains any pending profiling sessions for the specified UID.
     *
     * @param uid The client UID.
     * @return {@code true} if the store contains sessions for the UID, {@code false} otherwise.
     */
    public boolean contains(int uid) {
        synchronized (mLock) {
            return mQueue.indexOfKey(uid) >= 0;
        }
    }

    /**
     * Returns a copy of all pending profiling sessions for the specified UID, or {@code null} if
     * none exist.
     *
     * @param uid The client UID.
     * @return A copy of the sessions list, or {@code null} if not found.
     */
    public List<TracingSession> getCopy(int uid) {
        synchronized (mLock) {
            List<TracingSession> sessions = mQueue.get(uid);
            return sessions != null ? new ArrayList<>(sessions) : null;
        }
    }

    /**
     * Returns the pending profiling session matching the specified session key for a given UID.
     *
     * @param uid The client UID.
     * @param key The unique session key.
     * @return The matching session, or {@code null} if not found.
     */
    TracingSession getSession(int uid, String key) {
        synchronized (mLock) {
            List<TracingSession> sessions = mQueue.get(uid);
            if (sessions == null) {
                return null;
            }
            for (int i = 0; i < sessions.size(); i++) {
                if (sessions.get(i).getKey().equals(key)) {
                    return sessions.get(i);
                }
            }
            return null;
        }
    }

    /**
     * Returns a list of profiling result filenames (including redacted versions) for all sessions
     * in the store.
     *
     * @return A list of profiling result filenames.
     */
    List<String> getAllFilenames() {
        synchronized (mLock) {
            List<String> filenames = new ArrayList<>();
            for (int i = 0; i < mQueue.size(); i++) {
                List<TracingSession> sessions = mQueue.valueAt(i);
                if (sessions != null) {
                    for (int j = 0; j < sessions.size(); j++) {
                        TracingSession session = sessions.get(j);
                        String filename = session.getFileName();
                        if (filename != null) {
                            filenames.add(filename);
                        }
                        String redactedFilename = session.getRedactedFileName();
                        if (redactedFilename != null) {
                            filenames.add(redactedFilename);
                        }
                    }
                }
            }
            return filenames;
        }
    }

    /**
     * Purges and returns all profiling sessions that exceed the specified maximum retention
     * duration.
     *
     * @param maxRetainedDurationMs The maximum allowed retention duration in milliseconds.
     * @return The list of sessions that were cleaned up.
     */
    List<TracingSession> cleanupOldSessions(long maxRetainedDurationMs) {
        synchronized (mLock) {
            List<TracingSession> sessionsToCleanup = new ArrayList<>();
            for (int i = mQueue.size() - 1; i >= 0; i--) {
                List<TracingSession> sessions = mQueue.valueAt(i);
                if (sessions != null) {
                    for (int j = sessions.size() - 1; j >= 0; j--) {
                        TracingSession session = sessions.get(j);
                        if (session.getProfilingStartTimeMs() + maxRetainedDurationMs
                                < System.currentTimeMillis()) {
                            sessionsToCleanup.add(session);
                            sessions.remove(j);
                            mNeedsPersistToDisk = true;
                        }
                    }
                    if (sessions.isEmpty()) {
                        mQueue.removeAt(i);
                        mNeedsPersistToDisk = true;
                    }
                }
            }
            return sessionsToCleanup;
        }
    }

    /**
     * Serializes and writes the current state of the pending profiling result store to disk if
     * there are unpersisted changes.
     *
     * @return {@code true} if the data was written or deleted, {@code false} if no unpersisted
     *     changes or write failed.
     */
    public boolean persistToDisk() {
        if (mPersistFile == null) {
            return false;
        }
        synchronized (mLock) {
            if (!mNeedsPersistToDisk) {
                return false;
            }

            if (mQueue.size() == 0) {
                FilePersistenceHelper.delete(mPersistFile);
                mNeedsPersistToDisk = false;
                return true;
            }

            QueuedResultsWrapper.Builder builder = QueuedResultsWrapper.newBuilder();
            for (int i = 0; i < mQueue.size(); i++) {
                List<TracingSession> perUidSessions = mQueue.valueAt(i);
                if (perUidSessions != null) {
                    for (int j = 0; j < perUidSessions.size(); j++) {
                        builder.addSessions(perUidSessions.get(j).toProto());
                    }
                }
            }
            boolean success = FilePersistenceHelper.writeProto(mPersistFile, builder.build());

            if (success) {
                mNeedsPersistToDisk = false;
                return true;
            }
            return false;
        }
    }

    /** Loads and deserializes previously persisted profiling results from disk into memory. */
    public void loadFromDisk() {
        if (mPersistFile == null) {
            return;
        }
        synchronized (mLock) {
            QueuedResultsWrapper wrapper =
                    FilePersistenceHelper.readProto(mPersistFile, QueuedResultsWrapper.parser());
            boolean success = wrapper != null;
            if (success) {
                mQueue.clear();
                for (int i = 0; i < wrapper.getSessionsCount(); i++) {
                    QueuedResultsWrapper.TracingSession sessionProto = wrapper.getSessions(i);
                    TracingSession session = new TracingSession(sessionProto);
                    getOrCreateSessions(session.getUid()).add(session);
                }
                mNeedsPersistToDisk = false;
            }
            if ((!success || mQueue.size() == 0) && mPersistFile != null && mPersistFile.exists()) {
                FilePersistenceHelper.delete(mPersistFile);
            }
        }
    }

    private List<TracingSession> getOrCreateSessions(int uid) {
        List<TracingSession> sessions = mQueue.get(uid);
        if (sessions == null) {
            sessions = new ArrayList<>();
            mQueue.put(uid, sessions);
        }
        return sessions;
    }

    /**
     * Sets whether there are in-memory changes that need to be persisted to disk.
     *
     * @param needsPersistToDisk {@code true} if there are unpersisted changes, {@code false}
     *     otherwise.
     */
    @VisibleForTesting
    public void setNeedsPersistToDisk(boolean needsPersistToDisk) {
        synchronized (mLock) {
            mNeedsPersistToDisk = needsPersistToDisk;
        }
    }

    /**
     * Returns whether there are in-memory changes that need to be persisted to disk.
     *
     * @return {@code true} if there are unpersisted changes, {@code false} otherwise.
     */
    @VisibleForTesting
    public boolean needsPersistToDisk() {
        synchronized (mLock) {
            return mNeedsPersistToDisk;
        }
    }
}
