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

import java.util.Objects;

/** Evaluation node that checks if a scalar value exists within a collection. */
@Hide
public class InNode extends EvaluationNode {
    private final EvaluationNode mScalarNode;
    private final EvaluationNode mCollectionNode;

    @VisibleForTesting
    InNode(@NonNull EvaluationNode scalarNode, @NonNull EvaluationNode collectionNode) {
        mScalarNode = Objects.requireNonNull(scalarNode);
        mCollectionNode = Objects.requireNonNull(collectionNode);
    }

    static InNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 2);
        return new InNode(
                EvaluationNodeFactory.createChild(astNode, 0),
                EvaluationNodeFactory.createChild(astNode, 1));
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        Object scalar = mScalarNode.evaluate(ctx);
        Object collection = mCollectionNode.evaluate(ctx);

        if (scalar == null || collection == null) {
            return null;
        }

        Iterable<?> iterable = CollectionUtils.toIterable(collection);
        if (iterable == null) {
            return null;
        }

        for (Object item : iterable) {
            if (CollectionUtils.safeEquals(scalar, item)) {
                return true;
            }
        }
        return false;
    }
}
