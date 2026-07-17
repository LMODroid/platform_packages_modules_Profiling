/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.os.profiling.anomaly.internal;

import android.annotation.Hide;
import android.os.profiling.anomaly.RuleInternal;
import android.os.profiling.anomaly.RuleInternal.AnomalyActionTypeInternal;
import android.os.profiling.anomaly.beta.flags.Flags;
import android.util.SparseArray;

import com.android.os.profiling.anomaly.config.ProfilingConcurrencyConfig;
import com.android.os.profiling.anomaly.core.AnomalyHandler;
import com.android.os.profiling.anomaly.core.AnomalyHandlerRegistry;
import com.android.os.profiling.anomaly.handler.CrashAnomalyHandler;
import com.android.os.profiling.anomaly.handler.KillAnomalyHandler;
import com.android.os.profiling.anomaly.handler.LogAnomalyHandler;
import com.android.os.profiling.anomaly.handler.ProfileAnomalyHandler;
import com.android.os.profiling.anomaly.ratelimiter.ProfilingRateLimiter;
import com.android.os.profiling.anomaly.wrapper.SystemServiceFetcher;

/**
 * A registry for mapping action types to their handlers.
 */
@Hide
public final class AnomalyHandlerRegistryImpl implements AnomalyHandlerRegistry {
    private final SparseArray<AnomalyHandler> mHandlers = new SparseArray<>();

    public AnomalyHandlerRegistryImpl(
            SystemServiceFetcher systemServiceFetcher,
            ProfilingRateLimiter profilingRateLimiter,
            ProfilingConcurrencyConfig profilingConcurrencyConfig) {
        register(RuleInternal.ACTION_TYPE_LOG, new LogAnomalyHandler());
        register(
                RuleInternal.ACTION_TYPE_COLLECT_PROFILE,
                new ProfileAnomalyHandler(
                        systemServiceFetcher, profilingRateLimiter, profilingConcurrencyConfig));
        // The registration of {@link RuleInternal#ACTION_TYPE_CRASH} and
        // {@link RuleInternal#ACTION_TYPE_KILL} handlers is guarded by the mainline module flag
        // {@link Flags#anomalyDetectorRuleEngine()}.
        // However, the actual execution of the anomaly treatments within
        // {@link CrashAnomalyHandler} and {@link KillAnomalyHandler} is additionally guarded by
        // the platform flag {@link android.app.Flags#anomalyTreatmentsPlatform()}.
        // This split guarding is intentional to handle potential mainline/platform staging issues.
        // If {@link Flags#anomalyDetectorRuleEngine()} is true but
        // {@link android.app.Flags#anomalyTreatmentsPlatform()} is false, the handlers will be
        // instantiated and invoked, but they will exit immediately after logging a warning,
        // without performing any actions.
        if (Flags.anomalyDetectorRuleEngine()) {
            register(
                    RuleInternal.ACTION_TYPE_CRASH,
                    new CrashAnomalyHandler(systemServiceFetcher));
            register(
                    RuleInternal.ACTION_TYPE_KILL,
                    new KillAnomalyHandler(systemServiceFetcher));
        }
    }

    /** Registers a handler for a given action type. */
    private void register(@AnomalyActionTypeInternal int action, AnomalyHandler handler) {
        mHandlers.put(action, handler);
    }

    /** Returns the handler for a given action type. */
    @Override
    public AnomalyHandler getHandler(@AnomalyActionTypeInternal int action) {
        return mHandlers.get(action);
    }
}
