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
import android.os.Bundle;
import android.os.profiling.anomaly.AstNodeInternal;

import java.util.Map;
import java.util.Objects;

/** Leaf node that extracts a specific field value from a signal source. */
@Hide
public class SignalValueNode extends EvaluationNode {
    private final String mSourceAlias;
    private final String mFieldName;
    private final Map<String, String> mQueryParamTemplates;

    private SignalValueNode(
            @NonNull String sourceAlias,
            @NonNull String fieldName,
            @Nullable Map<String, String> queryParamTemplates) {
        mSourceAlias = Objects.requireNonNull(sourceAlias);
        mFieldName = Objects.requireNonNull(fieldName);
        mQueryParamTemplates = queryParamTemplates != null ? Map.copyOf(queryParamTemplates) : null;
    }

    static SignalValueNode from(@NonNull AstNodeInternal astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 0);
        String source =
                EvaluationNodeFactory.getParamString(
                        astNode, EvaluationNodeFactory.PARAM_KEY_SOURCE);
        String field =
                EvaluationNodeFactory.getParamString(
                        astNode, EvaluationNodeFactory.PARAM_KEY_FIELD);
        if (source == null || field == null) {
            throw new IllegalArgumentException(
                    "SIGNAL_VALUE node requires 'source' and 'field' parameters");
        }
        return new SignalValueNode(
                source, field, EvaluationNodeFactory.extractQueryParams(astNode));
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        Bundle queryParams = resolveQueryParams(ctx, mQueryParamTemplates);

        Bundle payload = ctx.getSignalPayload(mSourceAlias, queryParams);
        if (payload == null) {
            return null;
        }

        return extractNestedValue(payload, mFieldName);
    }

    /** Recursively extracts a value from a nested Bundle using dot notation (e.g., "foo.bar"). */
    @Nullable
    private Object extractNestedValue(@NonNull Bundle bundle, @NonNull String path) {
        int dotIndex = path.indexOf('.');
        if (dotIndex == -1) {
            // Leaf key
            /*
             * "deprecation" suppression: Bundle.get(String) is deprecated, but used here for
             * generic key-value extraction across different types because we don't know the type
             * apriori.
             */
            @SuppressWarnings("deprecation")
            Object val = bundle.get(path);
            return val;
        }

        String currentKey = path.substring(0, dotIndex);
        String remainingPath = path.substring(dotIndex + 1);

        /*
         * "deprecation" suppression: Bundle.get(String) is deprecated.
         */
        @SuppressWarnings("deprecation")
        Object child = bundle.get(currentKey);

        if (child instanceof Bundle nestedBundle) {
            return extractNestedValue(nestedBundle, remainingPath);
        }

        // Path cannot be traversed further
        return null;
    }
}
