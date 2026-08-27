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

import android.annotation.FlaggedApi;
import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.SystemApi;
import android.os.Bundle;

/**
 * Configuration data structure passed to a flexible {@link SignalCollector} when subscribing.
 *
 * <p>This class represents the configuration parameters mentioned in a backend anomaly rule for a
 * specific data source. The rule engine translates the rule's source configuration into a {@link
 * FlexibleConfig} instance and forwards it to the collector during the subscription phase (see
 * {@link SignalCollector#subscribe}).
 *
 * <p>Unlike strongly-typed configuration classes, {@code FlexibleConfig} uses a generic {@link
 * Bundle} to encapsulate its parameters, allowing collectors to define their own configuration
 * schemas.
 */
@SystemApi(client = SYSTEM_SERVER)
@FlaggedApi(android.os.profiling.anomaly.beta.flags.Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
public final class FlexibleConfig implements SignalCollectorConfig {
    private final Bundle mParams;

    @Hide
    public FlexibleConfig(@NonNull Bundle params) {
        mParams = new Bundle(params);
    }

    /**
     * Returns the arbitrary configuration parameters specific to this collector.
     *
     * <p>These parameters originate from the backend anomaly rule definition and are passed through
     * the framework to the registered collector. The collector uses these parameters to configure
     * its internal state, thresholding, or data scoping (e.g., {@code {"limit": 100}} or {@code
     * {"scope": "uid"}}).
     *
     * <p>The schema of this bundle is strictly defined by the individual {@link SignalCollector}
     * implementation.
     *
     * <p>To ensure security and compatibility, implementations are strongly encouraged to limit the
     * contents of this bundle to types that are supported by {@link android.os.PersistableBundle}
     * (e.g., basic types, Strings, and arrays of these).
     *
     * <p>If any configuration parameters are deemed invalid or unsupported by the collector, the
     * collector must gracefully ignore them rather than throw exceptions. The parameters that were
     * successfully applied must be included in the returned data payload to ensure evaluation
     * correctness.
     *
     * @return A {@link Bundle} containing the collector-specific configuration.
     */
    @NonNull
    public Bundle getParams() {
        return new Bundle(mParams);
    }

    @Override
    public String toString() {
        return "FlexibleConfig{" + "params=" + mParams + '}';
    }
}
