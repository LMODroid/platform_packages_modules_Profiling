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

/** Evaluates a sliding window percentile. */
@Hide
public final class SlidingWindowPercentileNode
        extends StatefulEvaluationNode<HistogramBucketArray> {
    @Nullable private final EvaluationNode mChildNode;
    private final double mPercentile;
    private final long mDurationMs;
    private final long mBucketSizeMs;

    /** Instantiates a SlidingWindowPercentileNode from an AST node. */
    @NonNull
    public static SlidingWindowPercentileNode from(@NonNull AstNode node) {
        EvaluationNodeFactory.validateChildCount(node, 1);
        android.os.PersistableBundle bundle = node.getParamsInternal();
        return new SlidingWindowPercentileNode(
                EvaluationNodeFactory.createChild(node, 0),
                node.getDoubleParameter(EvaluationNodeFactory.PARAM_KEY_PERCENTILE, 0.0),
                node.getLongParameter(EvaluationNodeFactory.PARAM_KEY_DURATION_MS, 0L),
                EvaluationNodeFactory.getDefaultedBucketSizeMs(bundle));
    }

    public SlidingWindowPercentileNode(
            @Nullable EvaluationNode childNode,
            double percentile,
            long durationMs,
            long bucketSizeMs) {
        super(StatefulEvaluationNode.MAX_PERCENTILE_STATE_ENTRIES);
        mChildNode = childNode;
        mPercentile = percentile;
        mDurationMs = durationMs;
        mBucketSizeMs = bucketSizeMs;
    }

    @NonNull
    @Override
    protected HistogramBucketArray createState() {
        return new HistogramBucketArray(mDurationMs, mBucketSizeMs);
    }

    @Nullable
    @Override
    protected Object preEvaluateChild(@NonNull EvaluationContext ctx) {
        return mChildNode != null ? mChildNode.evaluate(ctx) : null;
    }

    @Nullable
    @Override
    protected Object evaluateState(
            @NonNull HistogramBucketArray state,
            @Nullable Object childResult,
            @NonNull EvaluationContext ctx,
            long timestampMillis) {
        if (mChildNode != null) {

            if (childResult == null
                    || (childResult instanceof Boolean && !((Boolean) childResult))) {
                return state.percentile(timestampMillis, mPercentile);
            }
            if (childResult instanceof Number) {
                state.add(timestampMillis, ((Number) childResult).doubleValue());
            }
        }
        return state.percentile(timestampMillis, mPercentile);
    }
}
