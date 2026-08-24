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

import static com.google.common.truth.Truth.assertThat;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.core.AstNode;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class EvaluationNodeFactoryTest {

    @Test
    public void create_unknownNodeType_returnsNullNode() {
        AstNode invalid = astNode(1000); // Unknown node type
        EvaluationNode result = EvaluationNodeFactory.create(invalid);
        assertThat(result).isSameInstanceAs(NullNode.INSTANCE);
    }

    @Test
    public void create_invalidChildCount_returnsNullNode() {
        AstNode invalidSignal =
                astNode(AstNode.NODE_TYPE_SIGNAL_TIMESTAMP, astNode(AstNode.NODE_TYPE_UNKNOWN));
        EvaluationNode result = EvaluationNodeFactory.create(invalidSignal);
        assertThat(result).isSameInstanceAs(NullNode.INSTANCE);
    }

    @Test
    public void create_numberNode_missingParam_returnsNullNode() {
        AstNode invalid = new AstNode.Builder(AstNode.NODE_TYPE_NUMBER).build();
        EvaluationNode result = EvaluationNodeFactory.create(invalid);
        assertThat(result).isSameInstanceAs(NullNode.INSTANCE);
    }

    @Test
    public void create_stringNode_missingParam_returnsNullNode() {
        AstNode invalid = new AstNode.Builder(AstNode.NODE_TYPE_STRING).build();
        EvaluationNode result = EvaluationNodeFactory.create(invalid);
        assertThat(result).isSameInstanceAs(NullNode.INSTANCE);
    }

    @Test
    public void create_signalValueNode_missingParam_returnsNullNode() {
        AstNode invalidSignal = astNode(AstNode.NODE_TYPE_SIGNAL_VALUE);
        EvaluationNode result = EvaluationNodeFactory.create(invalidSignal);
        assertThat(result).isSameInstanceAs(NullNode.INSTANCE);
    }

    @Test
    public void create_systemConstantNode_missingParam_returnsNullNode() {
        AstNode invalid = new AstNode.Builder(AstNode.NODE_TYPE_SYSTEM_CONSTANT).build();
        EvaluationNode result = EvaluationNodeFactory.create(invalid);
        assertThat(result).isSameInstanceAs(NullNode.INSTANCE);
    }

    @Test
    public void create_booleanNode_missingParam_returnsNullNode() {
        AstNode invalid = new AstNode.Builder(AstNode.NODE_TYPE_BOOLEAN).build();
        EvaluationNode result = EvaluationNodeFactory.create(invalid);
        assertThat(result).isSameInstanceAs(NullNode.INSTANCE);
    }
}
