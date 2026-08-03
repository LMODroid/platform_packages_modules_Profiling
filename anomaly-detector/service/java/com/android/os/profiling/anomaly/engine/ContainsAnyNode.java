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

/** Evaluation node that returns whether the intersection between two collections is non-empty. */
@Hide
public class ContainsAnyNode extends EvaluationNode {
    private final EvaluationNode mColl1;
    private final EvaluationNode mColl2;

    private ContainsAnyNode(@NonNull EvaluationNode coll1, @NonNull EvaluationNode coll2) {
        mColl1 = Objects.requireNonNull(coll1);
        mColl2 = Objects.requireNonNull(coll2);
    }

    static ContainsAnyNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 2);
        return new ContainsAnyNode(
                EvaluationNodeFactory.createChild(astNode, 0),
                EvaluationNodeFactory.createChild(astNode, 1));
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        Object obj1 = mColl1.evaluate(ctx);
        Object obj2 = mColl2.evaluate(ctx);

        if (obj1 == null || obj2 == null) {
            return null;
        }

        List<?> list1 = CollectionUtils.asList(obj1);
        List<?> list2 = CollectionUtils.asList(obj2);

        if (list1 == null || list2 == null) {
            return null;
        }

        for (Object a : list1) {
            for (Object b : list2) {
                if (CollectionUtils.safeEquals(a, b)) {
                    return true;
                }
            }
        }
        return false;
    }
}
