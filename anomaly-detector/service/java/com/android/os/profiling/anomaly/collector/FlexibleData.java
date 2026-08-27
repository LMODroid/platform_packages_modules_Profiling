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

package com.android.os.profiling.anomaly.collector;

import static android.annotation.SystemApi.Client.SYSTEM_SERVER;

import android.annotation.ElapsedRealtimeLong;
import android.annotation.FlaggedApi;
import android.annotation.NonNull;
import android.annotation.SystemApi;
import android.os.Bundle;

/**
 * Data produced by a flexible signal collector.
 *
 * <p>Each {@code FlexibleData} instance must represent a single logical data point (either a single
 * discrete event or a pre-aggregated metric representing an interval). This API does not support
 * batching multiple raw events into a single {@code FlexibleData} instance. High-frequency
 * collectors must perform pre-aggregation before emitting data to the framework.
 *
 * <p>Example usage:
 *
 * <pre>{@code
 * Bundle payload = new Bundle();
 * payload.putDouble("cpu_usage", 45.2);
 * payload.putString("pkg_name", "com.android.systemui"); // include applied parameter
 * FlexibleData data = new FlexibleData(
 *     android.os.SystemClock.elapsedRealtime(),
 *     targetUid,
 *     payload
 * );
 * }</pre>
 */
@SystemApi(client = SYSTEM_SERVER)
@FlaggedApi(android.os.profiling.anomaly.beta.flags.Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
public final class FlexibleData implements SignalCollectorData {
    private final long mTimestampMillis;
    private final int mUid;
    private final Bundle mPayload;

    /**
     * Constructs a new {@link FlexibleData} instance representing a single telemetry event or
     * metric.
     *
     * @param timestampMillis The timestamp of the data point, in elapsed realtime milliseconds
     *     since boot.
     * @param uid The target application UID associated with this metric, or {@link
     *     android.os.Process#INVALID_UID} if system-wide.
     * @param payload A {@link Bundle} containing the arbitrary key-value metrics for this data
     *     point. For all data, it must also include the parameters that were successfully applied
     *     (from configuration or query parameters). The value returned for these keys does not need
     *     to be an exact echo of the requested parameter; rather, it must represent the <b>actually
     *     applied or observed value</b> resulting from the operation (e.g., the actual aggregation
     *     window or matching filter value).
     */
    public FlexibleData(long timestampMillis, int uid, @NonNull Bundle payload) {
        mTimestampMillis = timestampMillis;
        mUid = uid;
        mPayload = new Bundle(payload);
    }

    /**
     * Returns the timestamp associated with this data point, in milliseconds since boot (based on
     * {@link android.os.SystemClock#elapsedRealtime()}).
     *
     * <p>For discrete events, this is the time the event occurred. For pre-aggregated metrics, this
     * is the time the aggregation was consolidated or emitted by the collector.
     */
    @ElapsedRealtimeLong
    public long getTimestampMillis() {
        return mTimestampMillis;
    }

    /**
     * Returns the target UID of the application this data is associated with, or {@link
     * android.os.Process#INVALID_UID} if the data is system-wide. For data containing interactions
     * between multiple UIDs, this should represent the primary subject (e.g., the calling app in a
     * transaction), and secondary UIDs should be placed inside the {@link #getPayload()} bundle.
     */
    public int getUid() {
        return mUid;
    }

    /**
     * Returns the raw metrics and measurements captured by the collector.
     *
     * <p>This bundle holds the actual data points that the flexible rule engine will evaluate
     * (e.g., {@code {"usage_percent": 85.5, "call_count": 600}}). The framework extracts these
     * values during Abstract Syntax Tree (AST) evaluation to determine if an anomaly condition has
     * been met.
     *
     * <p>The keys and value types within this bundle form the data contract for this specific
     * collector. For all data, this bundle must also contain the parameters that were successfully
     * applied (either configuration or query parameters) during collection. The value returned for
     * these keys does not need to be an exact echo of the requested parameter; rather, it must
     * represent the <b>actually applied or observed value</b> resulting from the operation.
     *
     * <p>To prevent memory exhaustion in the System Server, implementations must keep the size of
     * the returned Bundle small (typically less than 100 KB).
     *
     * <p>To ensure security and compatibility, implementations are strongly encouraged to limit the
     * contents of this bundle to types that are supported by {@link android.os.PersistableBundle}
     * (e.g., basic types, Strings, and arrays of these).
     *
     * @return A {@link Bundle} containing the payload data.
     */
    @NonNull
    public Bundle getPayload() {
        return new Bundle(mPayload);
    }

    @Override
    public String toString() {
        return "FlexibleData{"
                + "timestampMillis="
                + mTimestampMillis
                + ", uid="
                + mUid
                + ", payload="
                + mPayload
                + '}';
    }
}
