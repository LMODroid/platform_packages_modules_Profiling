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

import android.os.PersistableBundle;
import android.os.profiling.anomaly.AstNodeInternal;

import com.android.internal.annotations.VisibleForTesting;

/**
 * Leaf AST node that wraps a constant evaluation value.
 *
 * <p>ConstNode represents literal constant values (such as numbers, strings, or booleans) passed as
 * rule parameters in an {@link AstNodeInternal} bundle.
 */
// TODO(b/532168342): Rename ConstNode to LiteralNode.
@Hide
public class ConstNode extends EvaluationNode {
    private final Object mValue;

    @VisibleForTesting
    ConstNode(@Nullable Object value) {
        mValue = value;
    }

    @SuppressWarnings("deprecation")
    static ConstNode from(@NonNull AstNodeInternal astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 0);
        PersistableBundle params = astNode.getParams();
        if (params == null || !params.containsKey(EvaluationNodeFactory.PARAM_KEY_VALUE)) {
            throw new IllegalArgumentException("CONST node requires 'value' parameter");
        }
        return new ConstNode(params.get(EvaluationNodeFactory.PARAM_KEY_VALUE));
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        return mValue;
    }
}
