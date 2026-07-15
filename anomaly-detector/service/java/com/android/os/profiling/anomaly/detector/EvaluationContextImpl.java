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

package com.android.os.profiling.anomaly.detector;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.os.Bundle;

import com.android.os.profiling.anomaly.collector.FlexibleConfig;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.SignalCollectorData;
import com.android.os.profiling.anomaly.collector.SubscriptionId;
import com.android.os.profiling.anomaly.engine.EvaluationContext;
import com.android.os.profiling.anomaly.util.LogUtil;

import java.util.Objects;

/** Implementation of EvaluationContext for flexible rule evaluation. */
@Hide
final class EvaluationContextImpl implements EvaluationContext {
    private static final LogUtil sLog = new LogUtil("EvaluationContextImpl");
    private final String mTriggerAlias;
    private final FlexibleData mTriggerData;
    private final long mTriggerTimestamp;
    private final RuleState mRuleState;

    // TODO(b/537072628): Look into the possibility of implementing a caching mechanism for pull
    // data.

    /**
     * Constructs a new {@link EvaluationContextImpl}.
     *
     * @param triggerAlias The source alias of the incoming push trigger signal collector.
     * @param triggerData The push trigger data payload received.
     * @param ruleState The active rule state containing subscriptions and registered pull signal
     *     collectors.
     */
    EvaluationContextImpl(
            @NonNull String triggerAlias,
            @NonNull FlexibleData triggerData,
            @NonNull RuleState ruleState) {
        mTriggerAlias = Objects.requireNonNull(triggerAlias, "triggerAlias cannot be null");
        mTriggerData = Objects.requireNonNull(triggerData, "triggerData cannot be null");
        mTriggerTimestamp = mTriggerData.getTimestampMillis();
        mRuleState = Objects.requireNonNull(ruleState, "ruleState cannot be null");
    }

    @Override
    @Nullable
    public SignalCollectorData getTriggerData() {
        return mTriggerData;
    }

    /**
     * Helper method to query pull signal data for a given source alias and query parameter bundle.
     *
     * <p>Note: EvaluationContextImpl does not maintain an internal cache of pull collector data.
     * Data caching, freshness, and lifecycle management are delegated to the internal caching
     * mechanisms of the respective {@link SignalCollector} implementations.
     *
     * @param sourceAlias The source alias of the pull signal collector.
     * @param queryParams Optional parameter bundle passed to pull signal collectors during data
     *     retrieval.
     * @return The {@link FlexibleData} received from the collector, or {@code null} if unavailable.
     */
    @Nullable
    private FlexibleData getPullData(@NonNull String sourceAlias, @Nullable Bundle queryParams) {
        SubscriptionId subId = mRuleState.subscriptionIds().get(sourceAlias);
        SignalCollector<FlexibleConfig, FlexibleData> collector =
                mRuleState.collectors().get(sourceAlias);
        if (subId == null || collector == null) {
            return null;
        }

        Bundle effectiveQueryParams = queryParams != null ? new Bundle(queryParams) : new Bundle();
        if (!effectiveQueryParams.containsKey("timestamp")) {
            effectiveQueryParams.putLong("timestamp", mTriggerTimestamp);
        }

        try {
            return collector.getData(subId, effectiveQueryParams);
        } catch (Exception e) {
            sLog.e("Error pulling data from collector for alias: " + sourceAlias, e);
            return null;
        }
    }

    @Override
    @Nullable
    public Bundle getSignalPayload(@NonNull String sourceAlias, @Nullable Bundle queryParams) {
        if (Objects.equals(sourceAlias, mTriggerAlias)) {
            return mTriggerData.getPayload();
        }
        FlexibleData data = getPullData(sourceAlias, queryParams);
        return data != null ? data.getPayload() : null;
    }

    @Override
    @Nullable
    public Long getTriggerTimestamp() {
        return mTriggerTimestamp;
    }

    @Override
    public void putIntoBundle(@NonNull Bundle b, @NonNull String k, @Nullable Object v) {
        if (v == null) {
            sLog.d("Skipping null value for bundle key: " + k);
        } else if (v instanceof Integer i) {
            b.putInt(k, i);
        } else if (v instanceof Long l) {
            b.putLong(k, l);
        } else if (v instanceof Float f) {
            b.putFloat(k, f);
        } else if (v instanceof Double d) {
            b.putDouble(k, d);
        } else if (v instanceof Short s) {
            b.putShort(k, s);
        } else if (v instanceof Byte byteVal) {
            b.putByte(k, byteVal);
        } else if (v instanceof Character ch) {
            b.putChar(k, ch);
        } else if (v instanceof Boolean bool) {
            b.putBoolean(k, bool);
        } else if (v instanceof String s) {
            b.putString(k, s);
        } else {
            sLog.w(
                    "Skipping unsupported value type for bundle key '"
                            + k
                            + "': "
                            + v.getClass().getName());
        }
    }

    @Override
    @Nullable
    public Object interpolate(@NonNull String template) {
        String trimmed = template.trim();
        if (trimmed.startsWith("{")
                && trimmed.endsWith("}")
                && trimmed.indexOf('{', 1) == -1
                && trimmed.indexOf('}') == trimmed.length() - 1) {
            String path = trimmed.substring(1, trimmed.length() - 1).trim();
            if (path.isEmpty() || path.endsWith(".")) {
                return null;
            }
            return resolvePath(path);
        }
        return null;
    }

    /**
     * Resolves a path expression against trigger and pull signal sources.
     *
     * <p>Path expressions MUST be prefixed with an active registered source alias.
     *
     * <p>Examples:
     *
     * <ul>
     *   <li>{@code "trigger_alias"} &rarr; returns trigger payload Bundle.
     *   <li>{@code "trigger_alias.uid"} &rarr; returns trigger UID.
     *   <li>{@code "trigger_alias.timestamp"} &rarr; returns trigger timestamp.
     *   <li>{@code "trigger_alias.process_name"} or {@code "trigger_alias.payload.process_name"}
     *       &rarr; returns field value.
     *   <li>{@code "pull_alias"} &rarr; returns pull payload Bundle.
     *   <li>{@code "pull_alias.uid"} &rarr; returns pull UID.
     *   <li>{@code "pull_alias.timestamp"} &rarr; returns pull timestamp.
     *   <li>{@code "pull_alias.host"} or {@code "pull_alias.payload.host"} &rarr; returns field
     *       value.
     * </ul>
     *
     * @param path The path expression to resolve.
     * @return The resolved object value, or {@code null} if the path cannot be resolved or uses an
     *     unrecognized alias prefix.
     */
    @Nullable
    private Object resolvePath(@NonNull String path) {
        int firstDot = path.indexOf('.');
        if (firstDot == -1) {
            if (Objects.equals(path, mTriggerAlias)) {
                return mTriggerData.getPayload();
            }
            if (mRuleState.collectors().containsKey(path)
                    && mRuleState.subscriptionIds().containsKey(path)) {
                FlexibleData pullData = getPullData(path, null);
                return pullData != null ? pullData.getPayload() : null;
            }
            return null;
        }

        String prefix = path.substring(0, firstDot);
        String subPath = path.substring(firstDot + 1);

        if (Objects.equals(prefix, mTriggerAlias)) {
            if ("uid".equals(subPath)) return mTriggerData.getUid();
            if ("timestamp".equals(subPath)) return mTriggerTimestamp;
            if ("payload".equals(subPath)) return mTriggerData.getPayload();
            if (subPath.startsWith("payload.")) {
                subPath = subPath.substring("payload.".length());
            }
            return extractNestedValue(mTriggerData.getPayload(), subPath);
        }

        if (mRuleState.collectors().containsKey(prefix)
                && mRuleState.subscriptionIds().containsKey(prefix)) {
            FlexibleData pullData = getPullData(prefix, null);
            if (pullData != null) {
                if ("uid".equals(subPath)) return pullData.getUid();
                if ("timestamp".equals(subPath)) return pullData.getTimestampMillis();
                if ("payload".equals(subPath)) return pullData.getPayload();
                if (subPath.startsWith("payload.")) {
                    subPath = subPath.substring("payload.".length());
                }
                return extractNestedValue(pullData.getPayload(), subPath);
            }
            return null;
        }

        return null;
    }

    /**
     * Recursively extracts a nested value from a multi-level {@link Bundle} structure using dot
     * notation.
     *
     * @param bundle The root bundle to traverse.
     * @param path The dot-delimited field path (e.g. "parent.child.target_key").
     * @return The extracted object value, or {@code null} if any level in the path is missing or
     *     invalid.
     */
    @Nullable
    @SuppressWarnings("deprecation")
    private static Object extractNestedValue(@NonNull Bundle bundle, @NonNull String path) {
        // bundle.get(path) is safe here because FlexibleData is @SystemApi(client = SYSTEM_SERVER),
        // guaranteeing that payloads originate exclusively from trusted system collectors rather
        // than untrusted third-party applications.
        int dotIndex = path.indexOf('.');
        if (dotIndex == -1) {
            return bundle.get(path);
        }
        String currentKey = path.substring(0, dotIndex);
        String remainingPath = path.substring(dotIndex + 1);
        Object child = bundle.get(currentKey);
        if (child instanceof Bundle nestedBundle) {
            return extractNestedValue(nestedBundle, remainingPath);
        }
        return null;
    }
}
