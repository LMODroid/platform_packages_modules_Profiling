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

/** Evaluation node that returns the number of elements in a collection as a Double. */
@Hide
public class SizeNode extends EvaluationNode {
    private final EvaluationNode mCollectionNode;

    private SizeNode(@NonNull EvaluationNode collectionNode) {
        mCollectionNode = Objects.requireNonNull(collectionNode);
    }

    static SizeNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 1);
        return new SizeNode(EvaluationNodeFactory.createChild(astNode, 0));
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        Object collection = mCollectionNode.evaluate(ctx);
        if (collection == null) {
            return null;
        }
        List<?> list = CollectionUtils.asList(collection);
        if (list == null) {
            return null;
        }
        return (double) list.size();
    }
}
