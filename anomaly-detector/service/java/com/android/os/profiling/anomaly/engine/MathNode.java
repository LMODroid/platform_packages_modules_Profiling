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

import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_ADD;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_DIV;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_MUL;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_SUB;

import android.annotation.Hide;
import android.annotation.IntDef;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.os.profiling.anomaly.AstNodeInternal;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.Objects;

/** Evaluation node for mathematical operations. */
@Hide
public class MathNode extends EvaluationNode {
    @Retention(RetentionPolicy.SOURCE)
    @IntDef({OP_ADD, OP_SUB, OP_MUL, OP_DIV})
    public @interface Op {}

    public static final int OP_ADD = 1;
    public static final int OP_SUB = 2;
    public static final int OP_MUL = 3;
    public static final int OP_DIV = 4;

    private final @Op int mOp;
    private final EvaluationNode mLeft;
    private final EvaluationNode mRight;

    private MathNode(@Op int op, @NonNull EvaluationNode left, @NonNull EvaluationNode right) {
        mOp = op;
        mLeft = Objects.requireNonNull(left);
        mRight = Objects.requireNonNull(right);
    }

    static MathNode from(@NonNull AstNodeInternal astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 2);
        int op = parseOp(astNode.getNodeType());
        return new MathNode(
                op,
                EvaluationNodeFactory.createChild(astNode, 0),
                EvaluationNodeFactory.createChild(astNode, 1));
    }

    private static int parseOp(String nodeType) {
        String type = Objects.requireNonNull(nodeType, "nodeType cannot be null");
        return switch (type) {
            case NODE_TYPE_ADD -> OP_ADD;
            case NODE_TYPE_SUB -> OP_SUB;
            case NODE_TYPE_MUL -> OP_MUL;
            case NODE_TYPE_DIV -> OP_DIV;
            default -> throw new IllegalArgumentException("Unknown math node type: " + nodeType);
        };
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        Object lVal = mLeft.evaluate(ctx);
        if (lVal == null) return null;
        Object rVal = mRight.evaluate(ctx);
        if (rVal == null) return null;

        if (lVal instanceof Number lNum && rVal instanceof Number rNum) {
            double l = lNum.doubleValue();
            double r = rNum.doubleValue();
            return switch (mOp) {
                case OP_ADD -> l + r;
                case OP_SUB -> l - r;
                case OP_MUL -> l * r;
                case OP_DIV -> l / r; // Return Infinity/NaN for div by 0 (IEEE 754)
                default -> throw new IllegalStateException("Unexpected Op: " + mOp);
            };
        }
        return null;
    }
}
