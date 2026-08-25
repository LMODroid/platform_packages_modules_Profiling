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

/**
 * Leaf AST node that extracts the trigger event timestamp.
 *
 * <p>Anomaly evaluation cycles are initiated by a push trigger event at timestamp t0. Timestamps
 * evaluated in rules or condition expressions are strictly anchored to this trigger event.
 * Secondary pull collectors do not expose independent timestamps to AST evaluation to maintain
 * temporal consistency across asynchronous data sources.
 */
@Hide
public class SignalTimestampNode extends EvaluationNode {

    private static final SignalTimestampNode INSTANCE = new SignalTimestampNode();

    private SignalTimestampNode() {}

    static SignalTimestampNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 0);
        return INSTANCE;
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        return ctx.getTriggerTimestamp();
    }
}
