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
     * Interpolates a placeholder expression using the available context variables.
     *
     * <p><b>Note:</b> Only single placeholder expressions enclosed in braces (e.g., {@code
     * "{trigger_alias.uid}"}) are evaluated. Plain literal strings (without {@code {}} braces) or
     * complex text templates are not supported and return {@code null}.
     *
     * @param template The template placeholder expression (e.g. {@code "{trigger_alias.uid}"}).
     * @return The resolved object value, or {@code null} if the template is a literal string or
     *     resolution fails.
     */
    @Nullable
    Object interpolate(@NonNull String template);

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
