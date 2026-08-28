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

import com.android.os.profiling.anomaly.core.AstNode;

/** Evaluates a sliding window aggregation: SlidingWindowSum. */
@Hide
public final class SlidingWindowSumNode extends TimeBucketEvaluationNode {

    /** Instantiates a SlidingWindowSumNode from an AST node. */
    @NonNull
    public static SlidingWindowSumNode from(@NonNull AstNode node) {
        EvaluationNodeFactory.validateChildCount(node, 1);
        android.os.PersistableBundle bundle = node.getParamsInternal();
        return new SlidingWindowSumNode(
                EvaluationNodeFactory.createChild(node, 0),
                node.getLongParameter(EvaluationNodeFactory.PARAM_KEY_DURATION_MS, 0L),
                EvaluationNodeFactory.getDefaultedBucketSizeMs(bundle));
    }

    public SlidingWindowSumNode(
            @Nullable EvaluationNode childNode, long durationMs, long bucketSizeMs) {
        super(childNode, durationMs, bucketSizeMs);
    }

    @Nullable
    @Override
    protected Object evaluateState(
            @NonNull TimeBucketArray state,
            @Nullable Object childResult,
            @NonNull EvaluationContext ctx,
            long timestampMillis) {
        if (mChildNode != null) {

            if (childResult == null
                    || (childResult instanceof Boolean && !((Boolean) childResult))) {
                return state.sum(timestampMillis);
            }
            if (childResult instanceof Number) {
                state.add(timestampMillis, ((Number) childResult).doubleValue());
            }
        }
        return state.sum(timestampMillis);
    }
}
