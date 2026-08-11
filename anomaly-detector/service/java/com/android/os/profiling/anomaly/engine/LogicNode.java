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
import android.annotation.IntDef;
import android.annotation.NonNull;
import android.annotation.Nullable;

import com.android.internal.annotations.VisibleForTesting;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;

/**
 * Evaluation node for logic operations (AND, OR, NOT).
 *
 * <p>This node implements Kleene's Three-Valued Logic (3VL) to handle null values (representing
 * missing or invalid data) consistently:
 *
 * <ul>
 *   <li><b>AND</b>:
 *       <ul>
 *         <li>Returns {@code false} if any child evaluates to {@code false} (short-circuit).
 *         <li>Returns {@code null} if no child is {@code false} but at least one child is {@code
 *             null}.
 *         <li>Returns {@code true} only if all children evaluate to {@code true} (or if empty).
 *       </ul>
 *   <li><b>OR</b>:
 *       <ul>
 *         <li>Returns {@code true} if any child evaluates to {@code true} (short-circuit).
 *         <li>Returns {@code null} if no child is {@code true} but at least one child is {@code
 *             null}.
 *         <li>Returns {@code false} only if all children evaluate to {@code false} (or if empty).
 *       </ul>
 *   <li><b>NOT</b>:
 *       <ul>
 *         <li>Returns {@code false} if the child is {@code true}.
 *         <li>Returns {@code true} if the child is {@code false}.
 *         <li>Returns {@code null} if the child is {@code null}.
 *       </ul>
 * </ul>
 */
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

    @VisibleForTesting
    LogicNode(@Op int op, @NonNull List<EvaluationNode> children) {
        mOp = op;
        mChildren = List.copyOf(children);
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
            // If no short-circuit on false, return null if any child is null, else true.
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
            // If no short-circuit on true, return null if any child is null, else false.
            return hasNull ? null : false;
        }

        throw new IllegalStateException("Unexpected Op: " + mOp);
    }
}
