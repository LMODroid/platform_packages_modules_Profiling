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

import com.android.os.profiling.anomaly.core.AstNode;

import java.util.List;
import java.util.Objects;

/** Evaluation node that evaluates if one collection is a subset of another. */
@Hide
public class ContainsAllNode extends EvaluationNode {
    private final EvaluationNode mSuperSetNode;
    private final EvaluationNode mSubSetNode;

    private ContainsAllNode(
            @NonNull EvaluationNode superSetNode, @NonNull EvaluationNode subSetNode) {
        mSuperSetNode = Objects.requireNonNull(superSetNode);
        mSubSetNode = Objects.requireNonNull(subSetNode);
    }

    static ContainsAllNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 2);
        return new ContainsAllNode(
                EvaluationNodeFactory.createChild(astNode, 0),
                EvaluationNodeFactory.createChild(astNode, 1));
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        Object superObj = mSuperSetNode.evaluate(ctx);
        Object subObj = mSubSetNode.evaluate(ctx);

        if (superObj == null || subObj == null) {
            return null;
        }

        List<?> superSet = CollectionUtils.asList(superObj);
        List<?> subSet = CollectionUtils.asList(subObj);

        if (superSet == null || subSet == null) {
            return null;
        }

        for (Object subItem : subSet) {
            boolean found = false;
            for (Object supItem : superSet) {
                if (CollectionUtils.safeEquals(subItem, supItem)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }
}
