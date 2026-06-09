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

import java.util.Map;
import java.util.Objects;

/** Leaf node that extracts the timestamp from a signal source. */
@Hide
public class SignalTimestampNode extends EvaluationNode {
    private final String mSourceAlias;
    private final Map<String, String> mQueryParamTemplates;

    public SignalTimestampNode(
            @NonNull String sourceAlias, @Nullable Map<String, String> queryParamTemplates) {
        mSourceAlias = Objects.requireNonNull(sourceAlias);
        mQueryParamTemplates = queryParamTemplates != null ? Map.copyOf(queryParamTemplates) : null;
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        Bundle queryParams = resolveQueryParams(ctx, mQueryParamTemplates);

        return ctx.getSignalTimestamp(mSourceAlias, queryParams);
    }
}
