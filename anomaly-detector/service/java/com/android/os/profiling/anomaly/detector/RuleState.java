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
import android.os.profiling.anomaly.RuleDataSourceInternal;
import android.os.profiling.anomaly.RuleInternal;

import com.android.os.profiling.anomaly.collector.FlexibleConfig;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.SubscriptionId;
import com.android.os.profiling.anomaly.engine.EvaluationNode;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/** Stores internal subscriptions and state for an active flexible anomaly detection rule. */
@Hide
record RuleState(
        @NonNull RuleInternal rule,
        @NonNull EvaluationNode evaluationRoot,
        @NonNull Map<String, RuleDataSourceInternal> dataSources,
        @NonNull Map<String, SubscriptionId> subscriptionIds,
        @NonNull Map<String, SignalCollector<FlexibleConfig, FlexibleData>> collectors,
        @NonNull AtomicBoolean active) {

    RuleState {
        Objects.requireNonNull(rule, "rule cannot be null");
        Objects.requireNonNull(evaluationRoot, "evaluationRoot cannot be null");
        Objects.requireNonNull(dataSources, "dataSources cannot be null");
        Objects.requireNonNull(subscriptionIds, "subscriptionIds cannot be null");
        Objects.requireNonNull(collectors, "collectors cannot be null");
        Objects.requireNonNull(active, "active cannot be null");
        dataSources = Map.copyOf(dataSources);
        subscriptionIds = Map.copyOf(subscriptionIds);
        collectors = Map.copyOf(collectors);
    }

    RuleState(
            @NonNull RuleInternal rule,
            @NonNull EvaluationNode evaluationRoot,
            @NonNull Map<String, RuleDataSourceInternal> dataSources,
            @NonNull Map<String, SubscriptionId> subscriptionIds,
            @NonNull Map<String, SignalCollector<FlexibleConfig, FlexibleData>> collectors) {
        this(
                rule,
                evaluationRoot,
                dataSources,
                subscriptionIds,
                collectors,
                new AtomicBoolean(true));
    }

    RuleState(@NonNull RuleInternal rule, @NonNull EvaluationNode evaluationRoot) {
        this(rule, evaluationRoot, Map.of(), Map.of(), Map.of(), new AtomicBoolean(true));
    }

    public boolean isActive() {
        return active.get();
    }

    public void deactivate() {
        active.set(false);
    }
}
