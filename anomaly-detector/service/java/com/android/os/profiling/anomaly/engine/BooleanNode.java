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

import com.android.os.profiling.anomaly.core.AstNode;

/** Leaf node that represents a boolean value. */
@Hide
public final class BooleanNode extends EvaluationNode {
    private static final BooleanNode TRUE = new BooleanNode(true);
    private static final BooleanNode FALSE = new BooleanNode(false);

    private final boolean mValue;

    private BooleanNode(boolean value) {
        mValue = value;
    }

    static BooleanNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 0);
        PersistableBundle params = astNode.getParamsInternal();
        if (params == null || !params.containsKey(AstNode.PARAM_KEY_VALUE)) {
            throw new IllegalArgumentException("BOOLEAN node requires 'value' parameter");
        }
        return params.getBoolean(AstNode.PARAM_KEY_VALUE) ? TRUE : FALSE;
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        return mValue;
    }
}
