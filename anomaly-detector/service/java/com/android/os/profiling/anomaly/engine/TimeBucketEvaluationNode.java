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

/** Base evaluation node for aggregations utilizing a TimeBucketArray. */
@Hide
public abstract class TimeBucketEvaluationNode extends StatefulEvaluationNode<TimeBucketArray> {
    @Nullable protected final EvaluationNode mChildNode;
    protected final long mDurationMs;
    protected final long mBucketSizeMs;

    public TimeBucketEvaluationNode(
            @Nullable EvaluationNode childNode, long durationMs, long bucketSizeMs) {
        super(StatefulEvaluationNode.MAX_SCALAR_STATE_ENTRIES);
        mChildNode = childNode;
        mDurationMs = durationMs;
        mBucketSizeMs = bucketSizeMs;
    }

    @NonNull
    @Override
    protected TimeBucketArray createState() {
        return new TimeBucketArray(mDurationMs, mBucketSizeMs);
    }

    @Nullable
    @Override
    protected Object preEvaluateChild(@NonNull EvaluationContext ctx) {
        return mChildNode != null ? mChildNode.evaluate(ctx) : null;
    }
}
