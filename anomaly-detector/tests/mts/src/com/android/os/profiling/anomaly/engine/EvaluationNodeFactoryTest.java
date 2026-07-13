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

import static com.android.os.profiling.anomaly.engine.AstTestUtils.astNode;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_SIGNAL_TIMESTAMP;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_SIGNAL_VALUE;

import static com.google.common.truth.Truth.assertThat;

import android.os.profiling.anomaly.AstNodeInternal;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class EvaluationNodeFactoryTest {

    @Test
    public void create_unknownNodeType_returnsNullNode() {
        AstNodeInternal invalid = astNode("UNKNOWN_TYPE");
        EvaluationNode result = EvaluationNodeFactory.create(invalid);
        assertThat(result).isInstanceOf(NullNode.class);
    }

    @Test
    public void create_invalidChildCount_returnsNullNode() {
        AstNodeInternal invalidSignal = astNode(NODE_TYPE_SIGNAL_TIMESTAMP, astNode("DUMMY"));
        EvaluationNode result = EvaluationNodeFactory.create(invalidSignal);
        assertThat(result).isInstanceOf(NullNode.class);
    }

    @Test
    public void create_missingRequiredParams_returnsNullNode() {
        AstNodeInternal invalidSignal = astNode(NODE_TYPE_SIGNAL_VALUE);
        EvaluationNode result = EvaluationNodeFactory.create(invalidSignal);
        assertThat(result).isInstanceOf(NullNode.class);
    }
}
