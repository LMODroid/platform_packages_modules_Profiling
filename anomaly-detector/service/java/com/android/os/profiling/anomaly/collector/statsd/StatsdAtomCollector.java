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

package com.android.os.profiling.anomaly.collector.statsd;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.os.Process;
import android.os.SystemClock;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Log;
import android.util.SparseArray;

import com.android.internal.annotations.GuardedBy;
import com.android.internal.annotations.VisibleForTesting;
import com.android.os.profiling.anomaly.collector.FlexibleConfig;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.SubscriptionId;
import com.android.os.profiling.anomaly.internal.StatsdWrapper;
import com.android.os.profiling.anomaly.util.LogUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Collector for StatsD pushed atoms in the flexible rule engine.
 *
 * <p>This collector registers with {@link StatsdWrapper} for configured atom IDs and converts
 * incoming atom fields into {@link FlexibleData} payloads with typed field values.
 *
 * <p><b>Lifecycle & Process-Wide Singleton Note:</b> {@link StatsdWrapper} maintains a single
 * active native subscription per process. Consequently, {@link StatsdAtomCollector} acts as a
 * process-wide singleton for StatsD subscriptions; multiple instances in the same process share and
 * update the underlying process-wide StatsD subscription configuration.
 *
 * <p><b>UID Attribution & Zero-Value Wire Omission:</b> Pushed atom events default to {@link
 * Process#INVALID_UID} unless explicitly attributed by downstream rules or schemas. Furthermore,
 * Protobuf serialization omits default zero-values and proto2 optional unset fields on the wire.
 * Consequently, omitted field numbers are not present in the payload {@link Bundle} and evaluate to
 * {@code null} or default zero-values in downstream rule expressions.
 */
@Hide
public final class StatsdAtomCollector implements SignalCollector<FlexibleConfig, FlexibleData> {
    /** The unique registration name for the StatsD atom signal collector. */
    public static final String COLLECTOR_NAME = "android.profiling.statsd_atom_collector";

    private static final String TAG = "StatsdAtomCollector";
    private static final LogUtil sLog = new LogUtil(TAG);

    /** key containing the atom ID */
    public static final String KEY_ATOM_ID = "atom_id";

    private static final String[] FIELD_KEYS = new String[32];

    static {
        // Proto fields start at 1 - but one of the optimizations is to pass the original tuple,
        // without converting to/from proto - in which case we may have f0. Starting at one
        // would complicate the code - so keeping field 0 initialized.
        for (int i = 0; i < FIELD_KEYS.length; i++) {
            FIELD_KEYS[i] = "f" + i;
        }
    }

    private static final Object sLock = new Object();
    private static final Object sIpcLock = new Object();

    @GuardedBy("sLock")
    private static final ArrayMap<SubscriptionId, SubscriptionRecord> sSubscriptions =
            new ArrayMap<>();

    private static final StatsdWrapper.StatsdCallback sDispatcherCallback =
            new StatsdDispatcherCallback();

    private static final class SubscriptionRecord {
        final StatsdAtomConfig mConfig;
        final OutcomeReceiver<FlexibleData, Throwable> mListener;
        volatile boolean mUnsubscribed = false;

        SubscriptionRecord(
                StatsdAtomConfig config,
                OutcomeReceiver<FlexibleData, Throwable> listener) {
            this.mConfig = config;
            this.mListener = listener;
        }

        boolean containsAtom(int atomId) {
            return mConfig.getAtomId() == atomId;
        }
    }

    /** Explicit public constructor for reflection-based instantiation by name. */
    public StatsdAtomCollector() {}

    /**
     * Subscribes to StatsD pushed atoms specified in the configuration.
     *
     * <p>Note: {@link OutcomeReceiver} callbacks arrive concurrently across Binder/native threads
     * and must remain thread-safe and non-blocking.
     *
     * @param config configuration containing target atom IDs
     * @param listener receiver invoked when pushed atoms arrive or errors occur
     * @return unique identifier for the subscription
     */
    @NonNull
    @Override
    public SubscriptionId subscribe(
            @NonNull FlexibleConfig config,
            @NonNull OutcomeReceiver<FlexibleData, Throwable> listener) {
        Objects.requireNonNull(config, "config cannot be null");
        Objects.requireNonNull(config.getParams(), "config params cannot be null");
        Objects.requireNonNull(listener, "listener cannot be null");

        StatsdAtomConfig statsdConfig = new StatsdAtomConfig(config.getParams());
        if (statsdConfig.getAtomId() <= 0) {
            throw new IllegalArgumentException(
                    "Invalid or missing atom ID: " + statsdConfig.getAtomId());
        }
        SubscriptionId subscriptionId = SubscriptionId.generateNew();
        SubscriptionRecord record = new SubscriptionRecord(statsdConfig, listener);

        // Serialize state calculations and Binder delivery under sIpcLock so concurrent
        // subscribe/unsubscribe calls across multiple threads cannot reorder IPC updates relative
        // to sSubscriptions map state. sLock is held briefly only while modifying sSubscriptions
        // and computing the callback map, avoiding holding sLock during the Binder call.
        boolean success = false;
        synchronized (sIpcLock) {
            StatsdWrapper.SubscriptionInfo subInfo;
            synchronized (sLock) {
                sSubscriptions.put(subscriptionId, record);
                subInfo = createSubscriptionInfoLocked();
            }
            try {
                success = StatsdWrapper.updateSubscription(subInfo);
            } finally {
                // updateSubscription catches Throwable - but just in case it changes.
                if (!success) {
                    synchronized (sLock) {
                        sSubscriptions.remove(subscriptionId);
                    }
                }
            }
        }
        if (!success) {
            record.mUnsubscribed = true;
            throw new IllegalStateException("Failed to establish native StatsD subscription");
        }
        return subscriptionId;
    }

    /**
     * Unsubscribes an active subscription and updates process-wide StatsD subscriptions.
     *
     * <p>This method is idempotent; if the subscription ID is unknown or already removed, it logs a
     * warning and returns without throwing an exception.
     *
     * @param subscriptionId identifier of the subscription to cancel
     */
    @Override
    public void unsubscribe(@NonNull SubscriptionId subscriptionId) {
        Objects.requireNonNull(subscriptionId, "subscriptionId cannot be null");
        // Serialize state updates and Binder delivery under sIpcLock to guarantee FIFO ordering.
        synchronized (sIpcLock) {
            StatsdWrapper.SubscriptionInfo subInfo;
            synchronized (sLock) {
                SubscriptionRecord removed = sSubscriptions.remove(subscriptionId);
                if (removed == null) {
                    sLog.w("Ignoring unsubscribe for unknown subscriptionId: " + subscriptionId);
                    return;
                }
                removed.mUnsubscribed = true;
                subInfo = createSubscriptionInfoLocked();
            }
            StatsdWrapper.updateSubscription(subInfo);
        }
    }

    /**
     * Synchronous data retrieval is not supported for push-only StatsD collectors.
     *
     * @param subscriptionId identifier of the subscription
     * @return always {@code null} as this collector operates purely in push mode
     */
    @Nullable
    @Override
    public FlexibleData getData(@NonNull SubscriptionId subscriptionId) {
        Objects.requireNonNull(subscriptionId, "subscriptionId cannot be null");
        synchronized (sLock) {
            if (!sSubscriptions.containsKey(subscriptionId)) {
                sLog.w("getData called for unknown subscriptionId: " + subscriptionId);
            }
        }
        // StatsdAtomCollector is a push-only collector; synchronous pull is not supported.
        return null;
    }

    /**
     * Requests an on-demand update. For push-only StatsD collectors, this is a no-op.
     *
     * @param subscriptionId identifier of the subscription
     */
    @Override
    public void requestUpdate(@NonNull SubscriptionId subscriptionId) {
        Objects.requireNonNull(subscriptionId, "subscriptionId cannot be null");
        synchronized (sLock) {
            if (!sSubscriptions.containsKey(subscriptionId)) {
                sLog.w("requestUpdate called for unknown subscriptionId: " + subscriptionId);
                return;
            }
        }
        sLog.d("requestUpdate called on push-only collector for: " + subscriptionId);
    }

    /**
     * Resets the static subscription state in memory for unit testing.
     *
     * <p>This method intentionally clears local subscriber memory without propagating an empty
     * subscription update to {@link StatsdWrapper#updateSubscription}. Calling {@code
     * updateSubscription} triggers {@code loadNative()} and native StatsD IPC, which violates host
     * unit test isolation where native libraries are absent or mocked.
     *
     * <p>To prevent memory desynchronization between the collector and wrapper layers during unit
     * testing, callers must explicitly pair this invocation with {@link
     * StatsdWrapper#resetForTesting}.
     */
    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PACKAGE)
    public static void resetForTesting() {
        synchronized (sIpcLock) {
            synchronized (sLock) {
                sSubscriptions.clear();
            }
        }
    }

    @GuardedBy("sLock")
    private static StatsdWrapper.SubscriptionInfo createSubscriptionInfoLocked() {
        Map<Integer, Set<StatsdWrapper.StatsdCallback>> callbacksMap = new HashMap<>();
        for (int j = 0, subSize = sSubscriptions.size(); j < subSize; j++) {
            SubscriptionRecord record = sSubscriptions.valueAt(j);
            int atomId = record.mConfig.getAtomId();
            if (atomId > 0) {
                Set<StatsdWrapper.StatsdCallback> callbacks = callbacksMap.get(atomId);
                if (callbacks == null) {
                    callbacks = new ArraySet<>();
                    callbacks.add(sDispatcherCallback);
                    callbacksMap.put(atomId, callbacks);
                }
            }
        }
        // Top-level primitive scalar fields are extracted without requiring explicit proto schemas.
        return new StatsdWrapper.SubscriptionInfo(callbacksMap);
    }

    /** Dispatch 'onAtom' callbacks from statsd to the subscribers */
    private static final class StatsdDispatcherCallback implements StatsdWrapper.StatsdCallback {
        StatsdDispatcherCallback() {}

        @Override
        public void onAtom(int id, @NonNull SparseArray<Object> atomData) {
            List<SubscriptionRecord> matchingRecords = new ArrayList<>();
            synchronized (sLock) {
                for (int i = 0, size = sSubscriptions.size(); i < size; i++) {
                    SubscriptionRecord record = sSubscriptions.valueAt(i);
                    if (record.containsAtom(id) && !record.mUnsubscribed) {
                        matchingRecords.add(record);
                    }
                }
            }
            if (matchingRecords.isEmpty()) {
                return;
            }

            final Bundle payload = new Bundle();

            @SuppressWarnings("unchecked")
            final SparseArray<Object> fields;
            try {
                payload.putInt(KEY_ATOM_ID, id);

                // StatsdWrapper passes atom fields wrapped inside an outer container SparseArray
                // keyed by atom ID (e.g. {atomId -> SparseArray<fields>}), which may contain one
                // or more atoms from a batch.
                // Note: Nested sub-messages/repeated fields are not currently supported in this CL.
                // If inner is a SparseArray, we unwrap it assuming atomData is the container map.
                Object inner = atomData.get(id);
                if (!(inner instanceof SparseArray)) {
                    if (Log.isLoggable(TAG, Log.DEBUG)) {
                        sLog.d(
                                "Atom data for id "
                                        + id
                                        + " does not contain a SparseArray fields map; dropping");
                    }
                    return;
                }

                fields = (SparseArray<Object>) inner;

                for (int i = 0, size = fields.size(); i < size; i++) {
                    int fieldNumber = fields.keyAt(i);
                    Object val = fields.valueAt(i);
                    if (val == null) {
                        continue;
                    }
                    String key =
                            (fieldNumber >= 0 && fieldNumber < FIELD_KEYS.length)
                                    ? FIELD_KEYS[fieldNumber]
                                    : "f" + fieldNumber;

                    if (val instanceof Long) {
                        payload.putLong(key, (Long) val);
                    } else if (val instanceof Float) {
                        payload.putFloat(key, (Float) val);
                    } else if (val instanceof Double) {
                        payload.putDouble(key, (Double) val);
                    } else if (val instanceof Integer) {
                        payload.putInt(key, (Integer) val);
                    } else if (val instanceof Boolean) {
                        payload.putBoolean(key, (Boolean) val);
                    } else if (val instanceof byte[]) {
                        payload.putByteArray(key, (byte[]) val);
                    } else if (val instanceof String) {
                        payload.putString(key, (String) val);
                    } else if (val instanceof SparseArray
                            || val instanceof List
                            || val.getClass().isArray()) {
                        if (Log.isLoggable(TAG, Log.DEBUG)) {
                            sLog.d(
                                    "Skipping nested/repeated/array field "
                                            + key
                                            + " of type "
                                            + val.getClass().getSimpleName());
                        }
                    } else {
                        payload.putString(key, String.valueOf(val));
                    }
                }
            } catch (Throwable t) {
                sLog.e("Error extracting data for atom " + id, t);
                for (int i = 0, size = matchingRecords.size(); i < size; i++) {
                    SubscriptionRecord record = matchingRecords.get(i);
                    if (record.mUnsubscribed) {
                        continue;
                    }
                    try {
                        record.mListener.onError(t);
                    } catch (Throwable ignored) {
                        sLog.e("Error delivering onError callback for atom " + id, ignored);
                    }
                }
                return;
            }

            long timestamp = SystemClock.elapsedRealtime();
            for (int i = 0, size = matchingRecords.size(); i < size; i++) {
                SubscriptionRecord record = matchingRecords.get(i);
                if (record.mUnsubscribed) {
                    continue;
                }
                int uid = Process.INVALID_UID;
                int uidField = record.mConfig.getUidField();
                if (uidField > 0) {
                    Object uidVal = fields.get(uidField);
                    if (uidVal instanceof Number) {
                        uid = ((Number) uidVal).intValue();
                    }
                }
                FlexibleData data = new FlexibleData(timestamp, uid, payload);
                try {
                    record.mListener.onResult(data);
                } catch (Throwable t) {
                    sLog.e("Listener onResult threw exception for atom " + id, t);
                }
            }
        }
    }
}
