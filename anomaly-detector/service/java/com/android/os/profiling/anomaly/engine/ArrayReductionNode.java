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

import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_ARRAY_MAX;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_ARRAY_MIN;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_ARRAY_SUM;

import android.annotation.Hide;
import android.annotation.IntDef;
import android.annotation.NonNull;
import android.annotation.Nullable;

import com.android.internal.annotations.VisibleForTesting;
import com.android.os.profiling.anomaly.core.AstNode;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.Objects;

/** Evaluation node that reduces a collection of numbers to a single double scalar. */
@Hide
public final class ArrayReductionNode extends EvaluationNode {
    @Retention(RetentionPolicy.SOURCE)
    @IntDef({OP_MAX, OP_MIN, OP_SUM})
    public @interface Op {}

    public static final int OP_MAX = 1;
    public static final int OP_MIN = 2;
    public static final int OP_SUM = 3;

    private final @Op int mOp;
    private final EvaluationNode mCollectionNode;

    @VisibleForTesting
    ArrayReductionNode(@Op int op, @NonNull EvaluationNode collectionNode) {
        mOp = op;
        mCollectionNode = Objects.requireNonNull(collectionNode);
    }

    static ArrayReductionNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 1);
        int op = parseOp(astNode.getNodeType());
        return new ArrayReductionNode(op, EvaluationNodeFactory.createChild(astNode, 0));
    }

    private static int parseOp(int nodeType) {
        return switch (nodeType) {
            case NODE_TYPE_ARRAY_MAX -> OP_MAX;
            case NODE_TYPE_ARRAY_MIN -> OP_MIN;
            case NODE_TYPE_ARRAY_SUM -> OP_SUM;
            default ->
                    throw new IllegalArgumentException(
                            "Unknown ArrayReduction node type: " + nodeType);
        };
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        Object collection = mCollectionNode.evaluate(ctx);
        if (collection == null) {
            return null;
        }

        Iterable<?> iterable = CollectionUtils.toIterable(collection);
        if (iterable == null) {
            return null;
        }

        double result = 0;
        boolean first = true;

        for (Object obj : iterable) {
            if (obj instanceof Number num) {
                double val = num.doubleValue();
                if (first) {
                    result = val;
                    first = false;
                } else {
                    result = reduce(mOp, result, val);
                }
            }
        }

        return first ? null : result;
    }

    private static double reduce(@Op int op, double current, double next) {
        return switch (op) {
            case OP_MAX -> Math.max(current, next);
            case OP_MIN -> Math.min(current, next);
            case OP_SUM -> current + next;
            default -> throw new IllegalStateException("Unexpected Op: " + op);
        };
    }
}
