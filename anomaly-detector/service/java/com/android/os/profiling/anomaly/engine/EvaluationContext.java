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

package com.android.os.profiling.anomaly.engine;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.os.Bundle;

import com.android.os.profiling.anomaly.collector.SignalCollectorData;

/** Minimal evaluation context for AST evaluation. */
@Hide
public interface EvaluationContext {
    /**
     * Interpolates a template string containing placeholders enclosed in braces (e.g.,
     * {@code "UID {trigger.uid} triggered anomaly"}).
     *
     * <p>If the template is a single placeholder (e.g., {@code "{trigger.uid}"}), the raw
     * resolved object is returned. If the template contains mixed text and placeholders,
     * they are all resolved and concatenated into a string.
     *
     * @param template The template expression.
     * @return The resolved value (raw object for single placeholder, String for mixed templates),
     *         the original template if it is a literal string without braces,
     *         or {@code null} if the template contains malformed braces, or if any placeholder
     *         fails to resolve.
     */
    @Nullable
    Object interpolate(@NonNull String template);

    /**
     * Resolves a path expression to its value from the context.
     *
     * @param path The path expression to resolve (e.g., "trigger_alias.uid",
     *     "trigger_alias.payload.process_name").
     * @return The resolved value, or {@code null} if the path cannot be resolved.
     */
    @Nullable
    default Object resolvePath(@NonNull String path) {
        return null;
    }

    /**
     * Puts a value into a Bundle handling supported primitive scalar types.
     *
     * <p><b>Note:</b> Only primitive scalar types ({@link Integer}, {@link Long}, {@link Float},
     * {@link Double}, {@link Short}, {@link Byte}, {@link Character}, {@link Boolean}, and {@link
     * String}) are supported. Complex types (arrays, {@link Bundle}, custom objects) or {@code
     * null} values are skipped without mutating the target bundle.
     *
     * @param b The target bundle.
     * @param k The key.
     * @param v The value to put.
     */
    void putIntoBundle(@NonNull Bundle b, @NonNull String k, @Nullable Object v);

    /**
     * Gets the payload bundle from a signal source.
     *
     * @param sourceAlias The alias of the source.
     * @param queryParams The dynamic query parameters.
     * @return The payload Bundle or null if not found.
     */
    @Nullable
    Bundle getSignalPayload(@NonNull String sourceAlias, @Nullable Bundle queryParams);

    /**
     * Gets the trigger data that initiated this evaluation cycle.
     *
     * @return The trigger data or null.
     */
    @Nullable
    SignalCollectorData getTriggerData();

    /**
     * Gets the trigger timestamp in milliseconds for this evaluation cycle.
     *
     * @return The trigger timestamp or null.
     */
    @Nullable
    default Long getTriggerTimestamp() {
        return null;
    }
}
