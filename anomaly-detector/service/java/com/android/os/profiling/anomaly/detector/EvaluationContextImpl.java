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
import com.android.os.profiling.anomaly.collector.SubscriptionId;
import com.android.os.profiling.anomaly.engine.EvaluationContext;
import com.android.os.profiling.anomaly.util.LogUtil;

import java.nio.charset.StandardCharsets;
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
    public FlexibleData getTriggerData() {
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
            FlexibleData data = collector.getData(subId, effectiveQueryParams);
            sLog.d("Pulled data for alias '" + sourceAlias + "': " + data);
            return data;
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
        } else if (v instanceof byte[] arr) {
            b.putByteArray(k, arr);
        } else {
            sLog.w(
                    "Skipping unsupported value type for bundle key '"
                            + k
                            + "': "
                            + v.getClass().getName());
        }
    }

    /**
     * Interpolates a template expression containing placeholder variables enclosed in braces
     * (e.g. {@code "UID {trigger_alias.uid} has excessive memory {trigger_alias.mem_kb} KB"}).
     *
     * <p>The interpolation operates in three modes:
     * <ul>
     *   <li><b>Single Placeholder:</b> If the template is exactly a single placeholder without
     *       surrounding padding (e.g. {@code "{trigger_alias.field}"}), the resolved object is
     *       returned directly (with {@code byte[]} decoded to {@link String}).
     *   <li><b>Literal String:</b> If the template contains no braces, the original string is
     *       returned as-is.
     *   <li><b>Mixed Template:</b> If the template contains surrounding text and one or more
     *       placeholders, all placeholders are resolved, decoded, and concatenated into a
     *       formatted {@link String}.
     * </ul>
     *
     * @param template The template expression to interpolate.
     * @return The interpolated string, raw object (for single placeholder), original template (for
     *     literals), or {@code null} if the template is malformed (unbalanced or invalid braces)
     *     or if any referenced path fails to resolve.
     */
    @Override
    @Nullable
    public Object interpolate(@NonNull String template) {
        // 1. Handling when the template is a single placeholder (must start and end
        // with braces, no outside padding)
        if (template.startsWith("{") && template.endsWith("}")) {
            Object resolved = validateAndResolvePath(template.substring(1, template.length() - 1));
            if (resolved != null) {
                return resolved;
            }
        }

        // 2. Return the original template when it is a literal string (no braces)
        if (template.indexOf('{') == -1) {
            if (template.indexOf('}') != -1) {
                return null; // Malformed: contains } but no {
            }
            return template;
        }

        // 3. Resolves mixed templates containing text and placeholders
        StringBuilder interpolatedStr = new StringBuilder();
        int currentPos = 0;
        int length = template.length();

        while (currentPos < length) {
            int start = template.indexOf('{', currentPos);
            int end = template.indexOf('}', currentPos);

            if (end != -1 && (start == -1 || end < start)) {
                return null;
            }

            if (start == -1) {
                break;
            }

            if (end == -1) {
                return null;
            }

            interpolatedStr.append(template, currentPos, start);
            String path = template.substring(start + 1, end);
            Object resolvedValue = validateAndResolvePath(path);

            if (resolvedValue == null) {
                return null;
            }
            interpolatedStr.append(resolvedValue);
            currentPos = end + 1;
        }

        interpolatedStr.append(template, currentPos, length);
        return interpolatedStr.toString();
    }

    /**
     * Validates and resolves a placeholder path expression during template interpolation, decoding
     * byte array payloads into UTF-8 strings.
     *
     * <p>This helper validates that the path is syntactically well-formed (no nested braces, not
     * empty, no trailing dot) and resolves it against the active signal sources via {@link
     * #resolvePath(String)}. If the resolved value is a {@code byte[]}, it is decoded into a {@link
     * String} using UTF-8 to ensure proper text representation in template outputs.
     *
     * @param path The placeholder path to validate and resolve (e.g. "trigger_alias.field_name").
     * @return The resolved object value (with {@code byte[]} decoded to {@link String}), or {@code
     *     null} if the path is invalid or unresolvable.
     */
    @Nullable
    private Object validateAndResolvePath(@NonNull String path) {
        String trimmed = path.trim();
        if (trimmed.indexOf('{') != -1 || trimmed.indexOf('}') != -1) {
            return null;
        }
        if (trimmed.isEmpty() || trimmed.endsWith(".")) {
            return null;
        }
        Object resolved = resolvePath(trimmed);
        // Decode byte arrays into UTF-8 strings so that template interpolation renders
        // the underlying text value instead of the array object's memory address (e.g. "[B@...").
        // For example: if we are resolving a path that is a byte array, we want to render the
        // string value of the byte array instead of the byte array object itself.
        if (resolved instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return resolved;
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
    @Override
    @Nullable
    public Object resolvePath(@NonNull String path) {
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
