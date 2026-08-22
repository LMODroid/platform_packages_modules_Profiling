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

import android.os.ProfilingTrigger;
import android.os.ProfilingTriggersWrapper;
import android.util.ArrayMap;
import android.util.Log;
import android.util.SparseArray;

import com.android.internal.annotations.VisibleForTesting;
import com.android.profiling.utils.FilePersistenceHelper;

import java.io.File;
import java.io.PrintWriter;
import java.util.Locale;
import java.util.Set;
import java.util.function.IntPredicate;

/**
 * In-memory store and disk persistence manager for registered application profiling triggers.
 *
 * <p>This store maintains {@link ProfilingTriggerData} objects indexed by package name, calling
 * UID, and trigger type, allowing applications to register for automated system events.
 *
 * <h3>Lifecycle & Persistence</h3>
 *
 * <ul>
 *   <li><b>Registration:</b> Application triggers are registered via {@link
 *       #addTrigger(ProfilingTriggerData)}.
 *   <li><b>Disk Persistence:</b> Stored triggers are serialized to disk using {@link
 *       FilePersistenceHelper} as a protobuf structure. On service initialization, {@link
 *       #loadFromDisk()} restores saved triggers.
 *   <li><b>Removal & Cleanup:</b> Triggers are removed when unregistered via {@link
 *       #removeTrigger(String, int, int)}, cleared, or purged upon package uninstall (via {@link
 *       #removePackage(String)} or {@link #removeUid(int)}).
 * </ul>
 *
 * <h3>Thread Safety</h3>
 *
 * <p>All read, write, clear, and disk persistence operations are synchronized on an internal lock,
 * guaranteeing thread-safe access.
 */
public class ProfilingAppTriggers {
    private static final String TAG = ProfilingAppTriggers.class.getSimpleName();
    private final ProcessMap<SparseArray<ProfilingTriggerData>> mMap = new ProcessMap<>();
    private boolean mNeedsPersistToDisk = false;
    private final File mPersistFile;
    private final Object mLock = new Object();

    /**
     * Creates an instance of {@link ProfilingAppTriggers}.
     *
     * @param persistFile File to persist the triggers to.
     */
    public ProfilingAppTriggers(File persistFile) {
        mPersistFile = persistFile;
    }

    /**
     * Adds a profiling trigger to the store.
     *
     * @param trigger The trigger to add.
     */
    public void addTrigger(ProfilingTriggerData trigger) {
        synchronized (mLock) {
            addTriggerInternal(trigger);
            mNeedsPersistToDisk = true;
        }
    }

    /**
     * Removes a specific trigger type for a package and UID.
     *
     * @param packageName The package name.
     * @param uid The UID.
     * @param triggerType The trigger type to remove.
     * @return {@code true} if a trigger was removed, {@code false} otherwise.
     */
    public boolean removeTrigger(String packageName, int uid, int triggerType) {
        synchronized (mLock) {
            SparseArray<ProfilingTriggerData> perProcessTriggers = mMap.get(packageName, uid);
            if (perProcessTriggers != null) {
                int index = perProcessTriggers.indexOfKey(triggerType);
                if (index >= 0) {
                    perProcessTriggers.removeAt(index);
                    mNeedsPersistToDisk = true;
                    if (perProcessTriggers.size() == 0) {
                        mMap.remove(packageName, uid);
                    }
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Removes all triggers associated with a package name.
     *
     * @param packageName The package name.
     * @return {@code true} if any triggers were removed, {@code false} otherwise.
     */
    boolean removePackage(String packageName) {
        synchronized (mLock) {
            if (mMap.remove(packageName)) {
                mNeedsPersistToDisk = true;
                return true;
            }
            return false;
        }
    }

    /**
     * Removes all triggers associated with a package name and UID.
     *
     * @param packageName The package name.
     * @param uid The UID.
     * @return {@code true} if any triggers were removed, {@code false} otherwise.
     */
    public boolean remove(String packageName, int uid) {
        synchronized (mLock) {
            if (mMap.remove(packageName, uid)) {
                mNeedsPersistToDisk = true;
                return true;
            }
            return false;
        }
    }

    /**
     * Removes all triggers associated with a UID.
     *
     * @param uid The UID.
     * @return {@code true} if any triggers were removed, {@code false} otherwise.
     */
    public boolean removeUid(int uid) {
        synchronized (mLock) {
            if (mMap.removeUid(uid)) {
                mNeedsPersistToDisk = true;
                return true;
            }
            return false;
        }
    }

    /** Clears all triggers from the store. */
    public void clear() {
        synchronized (mLock) {
            if (mMap.size() > 0) {
                mMap.clear();
                mNeedsPersistToDisk = true;
            }
        }
    }

    /**
     * Returns a deep copy of the underlying map.
     *
     * @return A deep copy of the map.
     */
    @VisibleForTesting
    public ProcessMap<SparseArray<ProfilingTriggerData>> getMapCopy() {
        synchronized (mLock) {
            ProcessMap<SparseArray<ProfilingTriggerData>> copy = new ProcessMap<>();
            ArrayMap<String, SparseArray<SparseArray<ProfilingTriggerData>>> rawMap = mMap.getMap();
            for (int i = 0; i < rawMap.size(); i++) {
                String pkg = rawMap.keyAt(i);
                SparseArray<SparseArray<ProfilingTriggerData>> uids = rawMap.valueAt(i);
                if (uids != null) {
                    SparseArray<SparseArray<ProfilingTriggerData>> uidsCopy =
                            new SparseArray<>(uids.size());
                    for (int j = 0; j < uids.size(); j++) {
                        int uid = uids.keyAt(j);
                        SparseArray<ProfilingTriggerData> triggers = uids.valueAt(j);
                        if (triggers != null) {
                            SparseArray<ProfilingTriggerData> triggersCopy =
                                    new SparseArray<>(triggers.size());
                            for (int k = 0; k < triggers.size(); k++) {
                                triggersCopy.put(triggers.keyAt(k), triggers.valueAt(k));
                            }
                            uidsCopy.put(uid, triggersCopy);
                        }
                    }
                    copy.getMap().put(pkg, uidsCopy);
                }
            }
            return copy;
        }
    }

    /**
     * Returns the number of unique package names with registered triggers.
     *
     * @return The number of packages in the store.
     */
    public int size() {
        synchronized (mLock) {
            return mMap.size();
        }
    }

    /**
     * Returns the number of triggers registered for a package and UID.
     *
     * @param packageName The package name.
     * @param uid The UID.
     * @return The number of registered triggers.
     */
    public int getTriggerCount(String packageName, int uid) {
        synchronized (mLock) {
            SparseArray<ProfilingTriggerData> perProcessTriggers = mMap.get(packageName, uid);
            return perProcessTriggers != null ? perProcessTriggers.size() : 0;
        }
    }

    /**
     * Returns a specific trigger for a package, UID, and trigger type.
     *
     * @param packageName The package name.
     * @param uid The UID.
     * @param triggerType The trigger type.
     * @return The trigger data, or {@code null} if not found.
     */
    public ProfilingTriggerData getTrigger(String packageName, int uid, int triggerType) {
        synchronized (mLock) {
            SparseArray<ProfilingTriggerData> perProcessTriggers = mMap.get(packageName, uid);
            if (perProcessTriggers == null) {
                return null;
            }
            ProfilingTriggerData trigger = perProcessTriggers.get(triggerType);
            if (trigger == null) {
                trigger = perProcessTriggers.get(ProfilingTriggerData.TRIGGER_ALL);
            }
            return trigger;
        }
    }

    /**
     * Updates the last triggered time for a specific trigger.
     *
     * @param packageName The package name.
     * @param uid The UID.
     * @param triggerType The trigger type.
     * @param timeMs The last triggered time in milliseconds.
     */
    public void updateLastTriggeredTime(String packageName, int uid, int triggerType, long timeMs) {
        synchronized (mLock) {
            SparseArray<ProfilingTriggerData> perProcessTriggers = mMap.get(packageName, uid);
            if (perProcessTriggers != null) {
                ProfilingTriggerData trigger = perProcessTriggers.get(triggerType);
                if (trigger == null) {
                    trigger = perProcessTriggers.get(ProfilingTriggerData.TRIGGER_ALL);
                }
                if (trigger != null) {
                    trigger.setLastTriggeredTimeMs(timeMs);
                    mNeedsPersistToDisk = true;
                }
            }
        }
    }

    /**
     * Determines eligibility for background tracing across registered triggers.
     *
     * @param debugPackageName The debug package name if set, or null otherwise.
     * @param collectPackageNames If true, collects all package names eligible for a background
     *     trace into {@code outPackageNames}; if false, returns early on the first eligible app.
     * @param outPackageNames Set to populate with package names of eligible triggers.
     * @param uidQuotaChecker Predicate to check if a UID currently has rate limiter quota.
     * @return {@code true} if any eligible trigger satisfies quota, {@code false} otherwise.
     */
    boolean getBackgroundTraceEligibility(
            String debugPackageName,
            boolean collectPackageNames,
            Set<String> outPackageNames,
            IntPredicate uidQuotaChecker) {
        synchronized (mLock) {
            boolean anyAppHasQuota = false;

            if (debugPackageName != null) {
                // When not collecting package names, a debug package automatically satisfies
                // quota so return early.
                if (!collectPackageNames) {
                    return true;
                }
                anyAppHasQuota = true;
                outPackageNames.add(debugPackageName);
            }

            ArrayMap<String, SparseArray<SparseArray<ProfilingTriggerData>>> rawMap = mMap.getMap();
            for (int i = 0; i < rawMap.size(); i++) {
                String packageName = rawMap.keyAt(i);
                SparseArray<SparseArray<ProfilingTriggerData>> uidTriggersMap = rawMap.valueAt(i);
                if (uidTriggersMap == null) {
                    continue;
                }
                boolean eligibleTriggerFound = false;
                for (int j = 0; j < uidTriggersMap.size(); j++) {
                    int uid = uidTriggersMap.keyAt(j);
                    SparseArray<ProfilingTriggerData> triggersForUid = uidTriggersMap.valueAt(j);
                    if (triggersForUid == null) {
                        continue;
                    }
                    for (int k = 0; k < triggersForUid.size(); k++) {
                        ProfilingTriggerData triggerData = triggersForUid.valueAt(k);
                        // Check whether this trigger requires a background system trace.
                        if (ProfilingTrigger.usesBackgroundSystemTrace(
                                triggerData.getTriggerType())) {
                            if (collectPackageNames) {
                                outPackageNames.add(packageName);
                            }
                            eligibleTriggerFound = true;
                            break;
                        }
                    }

                    if (eligibleTriggerFound) {
                        if (anyAppHasQuota) {
                            break;
                        } else if (uidQuotaChecker.test(uid)) {
                            if (!collectPackageNames) {
                                return true;
                            }
                            anyAppHasQuota = true;
                            break;
                        }
                    }
                }
            }
            return anyAppHasQuota;
        }
    }

    /** Dumps the registered app triggers to a print writer. */
    public void dump(PrintWriter pw) {
        synchronized (mLock) {
            pw.println("  App Triggers:");
            if (mMap.size() == 0) {
                pw.println("    None");
                return;
            }
            ArrayMap<String, SparseArray<SparseArray<ProfilingTriggerData>>> map = mMap.getMap();
            for (int i = 0; i < map.size(); i++) {
                String packageName = map.keyAt(i);
                SparseArray<SparseArray<ProfilingTriggerData>> uids = map.valueAt(i);
                if (uids == null) {
                    continue;
                }
                for (int j = 0; j < uids.size(); j++) {
                    int uid = uids.keyAt(j);
                    SparseArray<ProfilingTriggerData> triggers = uids.valueAt(j);
                    if (triggers == null) {
                        continue;
                    }
                    for (int k = 0; k < triggers.size(); k++) {
                        ProfilingTriggerData trigger = triggers.valueAt(k);
                        pw.println(
                                String.format(
                                        Locale.US,
                                        "    Package: %s, UID: %d, Type: %d",
                                        packageName,
                                        uid,
                                        trigger.getTriggerType()));
                    }
                }
            }
        }
    }

    /**
     * Persists the triggers to disk if there are unpersisted changes.
     *
     * @return {@code true} if the data was written or deleted, {@code false} otherwise.
     */
    public boolean persistToDisk() {
        synchronized (mLock) {
            if (!mNeedsPersistToDisk) {
                return false;
            }

            if (mMap.size() == 0) {
                FilePersistenceHelper.delete(mPersistFile);
                mNeedsPersistToDisk = false;
                return true;
            }

            ProfilingTriggersWrapper.Builder builder = ProfilingTriggersWrapper.newBuilder();
            ArrayMap<String, SparseArray<SparseArray<ProfilingTriggerData>>> rawMap = mMap.getMap();
            for (int i = 0; i < rawMap.size(); i++) {
                SparseArray<SparseArray<ProfilingTriggerData>> uidTriggersMap = rawMap.valueAt(i);
                if (uidTriggersMap != null) {
                    for (int j = 0; j < uidTriggersMap.size(); j++) {
                        int uidKey = uidTriggersMap.keyAt(j);
                        SparseArray<ProfilingTriggerData> triggersList = uidTriggersMap.get(uidKey);
                        if (triggersList != null) {
                            for (int k = 0; k < triggersList.size(); k++) {
                                builder.addTriggers(triggersList.valueAt(k).toProto());
                            }
                        }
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

    /** Loads the triggers from disk. */
    public void loadFromDisk() {
        synchronized (mLock) {
            ProfilingTriggersWrapper wrapper =
                    FilePersistenceHelper.readProto(
                            mPersistFile, ProfilingTriggersWrapper.parser());
            boolean success = wrapper != null;
            if (success) {
                mMap.clear();
                for (ProfilingTriggersWrapper.ProfilingTrigger triggerProto :
                        wrapper.getTriggersList()) {
                    try {
                        ProfilingTriggerData trigger = new ProfilingTriggerData(triggerProto);
                        if (ProfilingTrigger.isValidRequestTriggerType(trigger.getTriggerType())
                                || trigger.getTriggerType() == ProfilingTriggerData.TRIGGER_ALL) {
                            addTriggerInternal(trigger);
                        }
                    } catch (IllegalArgumentException e) {
                        Log.e(
                                TAG,
                                "Failed to load trigger from storage with invalid or unsupported"
                                        + " type",
                                e);
                    }
                }
                mNeedsPersistToDisk = false;
            }
            if ((!success || mMap.size() == 0) && mPersistFile != null && mPersistFile.exists()) {
                FilePersistenceHelper.delete(mPersistFile);
            }
        }
    }

    private void addTriggerInternal(ProfilingTriggerData trigger) {
        SparseArray<ProfilingTriggerData> perProcessTriggers =
                mMap.get(trigger.getPackageName(), trigger.getUid());
        if (perProcessTriggers == null) {
            perProcessTriggers = new SparseArray<>();
            mMap.put(trigger.getPackageName(), trigger.getUid(), perProcessTriggers);
        }
        perProcessTriggers.put(trigger.getTriggerType(), trigger);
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
