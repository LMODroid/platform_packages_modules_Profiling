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
import android.util.LruCache;

import com.android.os.profiling.anomaly.collector.FlexibleData;

/**
 * Abstract base class for evaluation nodes that require state retention across multiple
 * evaluations.
 *
 * @param <T> the type of the state retained per UID.
 */
@Hide
public abstract class StatefulEvaluationNode<T> extends EvaluationNode {
    /** Maximum number of states to retain for scalar aggregation evaluation nodes. */
    public static final int MAX_SCALAR_STATE_ENTRIES = 10000;

    /** Maximum number of states to retain for memory-intensive percentile histogram nodes. */
    public static final int MAX_PERCENTILE_STATE_ENTRIES = 500;

    private final LruCache<Integer, T> mStateByUid;

    protected StatefulEvaluationNode(int maxUidEntries) {
        mStateByUid = new LruCache<>(maxUidEntries);
    }

    @Nullable
    @Override
    public Object evaluate(@NonNull EvaluationContext ctx) {
        FlexibleData flexibleData = ctx.getTriggerData();
        if (flexibleData == null) {
            return null;
        }
        int uid = flexibleData.getUid();
        long timestampMillis = flexibleData.getTimestampMillis();

        Object childResult = preEvaluateChild(ctx);

        T state;
        synchronized (mStateByUid) {
            state = mStateByUid.get(uid);
            if (state == null) {
                state = createState();
                mStateByUid.put(uid, state);
            }
        }

        synchronized (state) {
            return evaluateState(state, childResult, ctx, timestampMillis);
        }
    }

    @NonNull
    protected abstract T createState();

    @Nullable
    protected Object preEvaluateChild(@NonNull EvaluationContext ctx) {
        return null;
    }

    @Nullable
    protected abstract Object evaluateState(
            @NonNull T state,
            @Nullable Object childResult,
            @NonNull EvaluationContext ctx,
            long timestampMillis);
}
