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
import static com.android.os.profiling.anomaly.engine.AstTestUtils.booleanNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.constNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.nullNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.signalTimestampNode;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_ADD;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_DIV;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_MUL;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_SUB;

import static com.google.common.truth.Truth.assertThat;

import android.os.Bundle;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.collector.SignalCollectorData;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class MathNodeTest {

    private final EvaluationContext mCtx =
            new EvaluationContext() {
                @Override
                public Object interpolate(String template) {
                    return null;
                }

                @Override
                public void putIntoBundle(Bundle b, String k, Object v) {}

                @Override
                public Bundle getSignalPayload(String sourceAlias, Bundle queryParams) {
                    return null;
                }

                @Override
                public Long getTriggerTimestamp() {
                    return 5L;
                }

                @Override
                public SignalCollectorData getTriggerData() {
                    return null;
                }
            };

    @Test
    public void evaluate_addNode_returnsSum() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_ADD, constNode(5.5), constNode(4.5)));
        assertThat(node).isInstanceOf(MathNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(10.0);
    }

    @Test
    public void evaluate_subtractNode_returnsDifference() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_SUB, constNode(10.0), constNode(4.5)));
        assertThat(node).isInstanceOf(MathNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(5.5);
    }

    @Test
    public void evaluate_multiplyNode_returnsProduct() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_MUL, constNode(2.0), constNode(4.5)));
        assertThat(node).isInstanceOf(MathNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(9.0);
    }

    @Test
    public void evaluate_divideNode_returnsQuotient() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_DIV, constNode(9.0), constNode(2.0)));
        assertThat(node).isInstanceOf(MathNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(4.5);
    }

    @Test
    public void evaluate_nullPropagation_returnsNull() {
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_ADD, constNode(5.0), nullNode()));
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_typeMismatch_returnsNull() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_ADD, constNode(5.0), booleanNode(true)));
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_typeCoercion_mixedIntegerAndDouble_coercesToDouble() {
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_ADD, constNode(5), constNode(2.0)));
        assertThat(node.evaluate(mCtx)).isEqualTo(7.0);
    }

    @Test
    public void evaluate_typeCoercion_mixedLongAndInteger_coercesToDouble() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_ADD, signalTimestampNode(), constNode(2)));
        assertThat(node.evaluate(mCtx)).isEqualTo(7.0);
    }
}
