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

import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_EQ;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_GT;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_GTE;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_LT;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_LTE;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_NEQ;

import android.annotation.Hide;
import android.annotation.IntDef;
import android.annotation.NonNull;
import android.annotation.Nullable;

import com.android.internal.annotations.VisibleForTesting;
import com.android.os.profiling.anomaly.core.AstNode;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Evaluation node for relational operations. */
@Hide
public final class RelationalNode extends EvaluationNode {
    @Retention(RetentionPolicy.SOURCE)
    @IntDef({OP_GT, OP_LT, OP_GTE, OP_LTE, OP_EQ, OP_NEQ})
    public @interface Op {}

    public static final int OP_GT = 1;
    public static final int OP_LT = 2;
    public static final int OP_GTE = 3;
    public static final int OP_LTE = 4;
    public static final int OP_EQ = 5;
    public static final int OP_NEQ = 6;

    private final @Op int mOp;
    private final EvaluationNode mLeft;
    private final EvaluationNode mRight;

    @VisibleForTesting
    RelationalNode(@Op int op, @NonNull EvaluationNode left, @NonNull EvaluationNode right) {
        mOp = op;
        mLeft = Objects.requireNonNull(left);
        mRight = Objects.requireNonNull(right);
    }

    static RelationalNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 2);
        @Op int op = parseOp(astNode.getNodeType());
        return new RelationalNode(
                op,
                EvaluationNodeFactory.createChild(astNode, 0),
                EvaluationNodeFactory.createChild(astNode, 1));
    }

    private static @Op int parseOp(int nodeType) {
        return switch (nodeType) {
            case NODE_TYPE_GT -> OP_GT;
            case NODE_TYPE_LT -> OP_LT;
            case NODE_TYPE_GTE -> OP_GTE;
            case NODE_TYPE_LTE -> OP_LTE;
            case NODE_TYPE_EQ -> OP_EQ;
            case NODE_TYPE_NEQ -> OP_NEQ;
            default ->
                    throw new IllegalArgumentException("Unknown relational node type: " + nodeType);
        };
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        Object lVal = mLeft.evaluate(ctx);
        if (lVal == null) return null;
        Object rVal = mRight.evaluate(ctx);
        if (rVal == null) return null;

        if (mOp == OP_EQ) {
            return CollectionUtils.safeEquals(lVal, rVal);
        } else if (mOp == OP_NEQ) {
            return !CollectionUtils.safeEquals(lVal, rVal);
        }

        if (lVal instanceof Number lNum && rVal instanceof Number rNum) {
            // Preserve 64-bit precision for integral comparisons to avoid truncation to double
            if ((lVal instanceof Integer
                            || lVal instanceof Long
                            || lVal instanceof Byte
                            || lVal instanceof Short)
                    && (rVal instanceof Integer
                            || rVal instanceof Long
                            || rVal instanceof Byte
                            || rVal instanceof Short)) {
                long l = lNum.longValue();
                long r = rNum.longValue();
                return switch (mOp) {
                    case OP_GT -> l > r;
                    case OP_LT -> l < r;
                    case OP_GTE -> l >= r;
                    case OP_LTE -> l <= r;
                    case OP_EQ, OP_NEQ -> throw new IllegalStateException("Handled earlier");
                    default -> throw new IllegalStateException("Unexpected Op: " + mOp);
                };
            }

            // Fallback to double comparison for floating point numbers
            double l = lNum.doubleValue();
            double r = rNum.doubleValue();
            return switch (mOp) {
                case OP_GT -> l > r;
                case OP_LT -> l < r;
                case OP_GTE -> l >= r;
                case OP_LTE -> l <= r;
                case OP_EQ, OP_NEQ -> throw new IllegalStateException("Handled earlier");
                default -> throw new IllegalStateException("Unexpected Op: " + mOp);
            };
        }

        // Support lexicographical comparison for strings, byte arrays, and CharSequence
        String lStr = toStringOrNull(lVal);
        String rStr = toStringOrNull(rVal);
        if (lStr != null && rStr != null) {
            int cmp = lStr.compareTo(rStr);
            return switch (mOp) {
                case OP_GT -> cmp > 0;
                case OP_LT -> cmp < 0;
                case OP_GTE -> cmp >= 0;
                case OP_LTE -> cmp <= 0;
                case OP_EQ, OP_NEQ -> throw new IllegalStateException("Handled earlier");
                default -> throw new IllegalStateException("Unexpected Op: " + mOp);
            };
        }

        return null;
    }

    @Nullable
    private static String toStringOrNull(@Nullable Object val) {
        if (val instanceof byte[] b) {
            return new String(b, StandardCharsets.UTF_8);
        } else if (val instanceof CharSequence cs) {
            return cs.toString();
        }
        return null;
    }
}
