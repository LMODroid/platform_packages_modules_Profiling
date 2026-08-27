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

import com.android.internal.annotations.VisibleForTesting;
import com.android.os.profiling.anomaly.core.AstNode;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Evaluation node that checks if a string matches a regular expression pattern. */
@Hide
public class RegexMatchNode extends EvaluationNode {
    private final EvaluationNode mStringNode;
    private final Pattern mPattern;

    @VisibleForTesting
    RegexMatchNode(@NonNull EvaluationNode stringNode, @NonNull String pattern) {
        mStringNode = Objects.requireNonNull(stringNode);
        mPattern = Pattern.compile(Objects.requireNonNull(pattern));
    }

    static RegexMatchNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 1);
        String pattern =
                EvaluationNodeFactory.getParamString(
                        astNode, AstNode.PARAM_KEY_PATTERN);
        if (pattern == null) {
            throw new IllegalArgumentException("REGEX_MATCH node requires 'pattern' parameter");
        }
        try {
            return new RegexMatchNode(EvaluationNodeFactory.createChild(astNode, 0), pattern);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("Invalid regex pattern: " + pattern, e);
        }
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        Object val = mStringNode.evaluate(ctx);
        if (val == null) {
            return null;
        }
        if (val instanceof byte[] byteVal) {
            return mPattern.matcher(new String(byteVal, StandardCharsets.UTF_8)).matches();
        }
        if (val instanceof CharSequence seqVal) {
            return mPattern.matcher(seqVal).matches();
        }
        return null; // Type mismatch
    }
}
