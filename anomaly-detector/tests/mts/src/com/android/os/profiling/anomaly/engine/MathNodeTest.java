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
                public Long getSignalTimestamp(String sourceAlias, Bundle queryParams) {
                    return null;
                }

                @Override
                public SignalCollectorData getTriggerData() {
                    return null;
                }
            };

    @Test
    public void evaluate_addNode_returnsSum() {
        EvaluationNode left = new ConstNode(5.5);
        EvaluationNode right = new ConstNode(4.5);
        MathNode addNode = new MathNode(MathNode.OP_ADD, left, right);
        assertThat(addNode.evaluate(mCtx)).isEqualTo(10.0);
    }

    @Test
    public void evaluate_subtractNode_returnsDifference() {
        EvaluationNode left = new ConstNode(10);
        EvaluationNode right = new ConstNode(4.5);
        MathNode subtractNode = new MathNode(MathNode.OP_SUB, left, right);
        assertThat(subtractNode.evaluate(mCtx)).isEqualTo(5.5);
    }

    @Test
    public void evaluate_multiplyNode_returnsProduct() {
        EvaluationNode left = new ConstNode(2);
        EvaluationNode right = new ConstNode(4.5);
        MathNode multiplyNode = new MathNode(MathNode.OP_MUL, left, right);
        assertThat(multiplyNode.evaluate(mCtx)).isEqualTo(9.0);
    }

    @Test
    public void evaluate_divideNode_returnsQuotient() {
        EvaluationNode left = new ConstNode(9);
        EvaluationNode right = new ConstNode(2);
        MathNode divideNode = new MathNode(MathNode.OP_DIV, left, right);
        assertThat(divideNode.evaluate(mCtx)).isEqualTo(4.5);
    }

    @Test
    public void evaluate_nullPropagation() {
        EvaluationNode left = new ConstNode(5);
        EvaluationNode right = new NullNode();
        MathNode addNode = new MathNode(MathNode.OP_ADD, left, right);
        assertThat(addNode.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_typeMismatch_returnsNull() {
        EvaluationNode left = new ConstNode(5);
        EvaluationNode right = new BooleanNode(true);
        MathNode addNode = new MathNode(MathNode.OP_ADD, left, right);
        assertThat(addNode.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_typeCoercion() {
        EvaluationNode left =
                new EvaluationNode() {
                    @Override
                    public Object evaluate(EvaluationContext ctx) {
                        return 5L; // Returns a Long
                    }
                };
        EvaluationNode right =
                new EvaluationNode() {
                    @Override
                    public Object evaluate(EvaluationContext ctx) {
                        return 2; // Returns an Integer
                    }
                };
        MathNode addNode = new MathNode(MathNode.OP_ADD, left, right);
        // Both are coerced to double
        assertThat(addNode.evaluate(mCtx)).isEqualTo(7.0);
    }
}
