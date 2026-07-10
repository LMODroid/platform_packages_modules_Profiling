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

/** Abstract base class for all nodes in the evaluation tree. */
@Hide
public abstract class EvaluationNode {

    /**
     * Evaluates the node in the given context.
     *
     * @param ctx The evaluation context.
     * @return The result of the evaluation, or {@code null} if it cannot be evaluated.
     */
    @Nullable
    public abstract Object evaluate(@NonNull EvaluationContext ctx);

    /**
     * Helper method to resolve dynamic query parameters using the evaluation context.
     *
     * @param ctx The evaluation context.
     * @param queryParamTemplates A map of query parameter templates.
     * @return A Bundle containing the resolved query parameters, or null if templates are empty.
     */
    @Nullable
    protected Bundle resolveQueryParams(
            @NonNull EvaluationContext ctx, @Nullable Map<String, String> queryParamTemplates) {
        if (queryParamTemplates == null || queryParamTemplates.isEmpty()) {
            return null;
        }
        Bundle queryParams = new Bundle();
        for (Map.Entry<String, String> entry : queryParamTemplates.entrySet()) {
            Object resolvedValue = ctx.interpolate(entry.getValue());
            ctx.putIntoBundle(queryParams, entry.getKey(), resolvedValue);
        }
        return queryParams;
    }
}
