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

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.os.profiling.anomaly.collector.FlexibleData;

/** Test implementation of EvaluationContext. */
public final class TestEvaluationContext implements EvaluationContext {
    private final FlexibleData mTriggerData;

    public TestEvaluationContext(FlexibleData triggerData) {
        mTriggerData = triggerData;
    }

    /** doc */
    @Nullable
    public Object interpolate(@NonNull String template) {
        return null;
    }

    /** doc */
    public void putIntoBundle(@NonNull Bundle b, @NonNull String k, @Nullable Object v) {}

    /** doc */
    @Nullable
    public Bundle getSignalPayload(@NonNull String sourceAlias, @Nullable Bundle queryParams) {
        return null;
    }

    /** doc */
    @Nullable
    public FlexibleData getTriggerData() {
        return mTriggerData;
    }
}
