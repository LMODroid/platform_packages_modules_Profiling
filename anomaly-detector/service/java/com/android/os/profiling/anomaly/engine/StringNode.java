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

import java.util.Objects;

/** Leaf node that represents a string value. */
@Hide
public final class StringNode extends EvaluationNode {
    private final String mValue;

    private StringNode(@NonNull String value) {
        mValue = Objects.requireNonNull(value, "value cannot be null");
    }

    @SuppressWarnings("deprecation")
    static StringNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 0);
        String value = astNode.getStringParameter(AstNode.PARAM_KEY_VALUE);
        if (value == null) {
            throw new IllegalArgumentException("STRING node requires 'value' parameter");
        }
        return new StringNode(value);
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        return mValue;
    }
}
