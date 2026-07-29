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

import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_AND;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_NOT;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_OR;

import android.annotation.Hide;
import android.annotation.IntDef;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.os.profiling.anomaly.AstNodeInternal;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Evaluation node for logic operations. */
@Hide
public class LogicNode extends EvaluationNode {
    @Retention(RetentionPolicy.SOURCE)
    @IntDef({OP_AND, OP_OR, OP_NOT})
    public @interface Op {}

    public static final int OP_AND = 1;
    public static final int OP_OR = 2;
    public static final int OP_NOT = 3;

    private final @Op int mOp;
    private final List<EvaluationNode> mChildren;

    private LogicNode(@Op int op, @NonNull List<EvaluationNode> children) {
        mOp = op;
        mChildren = List.copyOf(children);
    }

    static LogicNode from(@NonNull AstNodeInternal astNode) {
        int op = parseOp(astNode.getNodeType());
        if (op == OP_NOT) {
            EvaluationNodeFactory.validateChildCount(astNode, 1);
        }
        return new LogicNode(
                op, EvaluationNodeFactory.createChildList(astNode.getChildrenInternal()));
    }

    private static int parseOp(String nodeType) {
        String type = Objects.requireNonNull(nodeType, "nodeType cannot be null")
                .toUpperCase(Locale.ROOT);
        return switch (type) {
            case NODE_TYPE_NOT -> OP_NOT;
            case NODE_TYPE_AND -> OP_AND;
            case NODE_TYPE_OR -> OP_OR;
            default -> throw new IllegalArgumentException("Unknown logic node type: " + nodeType);
        };
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        if (mOp == OP_NOT) {
            Object val = mChildren.get(0).evaluate(ctx);
            if (val instanceof Boolean boolVal) {
                return !boolVal;
            }
            return null;
        }

        if (mOp == OP_AND) {
            if (mChildren.isEmpty()) return true;
            boolean hasNull = false;
            for (EvaluationNode child : mChildren) {
                Object val = child.evaluate(ctx);
                if (val instanceof Boolean boolVal) {
                    if (!boolVal) return false; // Short-circuit
                } else {
                    hasNull = true;
                }
            }
            return hasNull ? null : true;
        }

        if (mOp == OP_OR) {
            if (mChildren.isEmpty()) return false;
            boolean hasNull = false;
            for (EvaluationNode child : mChildren) {
                Object val = child.evaluate(ctx);
                if (val instanceof Boolean boolVal) {
                    if (boolVal) return true; // Short-circuit
                } else {
                    hasNull = true;
                }
            }
            return hasNull ? null : false;
        }

        throw new IllegalStateException("Unexpected Op: " + mOp);
    }
}
