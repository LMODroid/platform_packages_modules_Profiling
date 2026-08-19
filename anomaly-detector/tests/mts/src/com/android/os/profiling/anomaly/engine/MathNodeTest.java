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

import static com.android.os.profiling.anomaly.engine.AstTestUtils.literalNode;

import static com.google.common.truth.Truth.assertThat;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.Collection;

@RunWith(Parameterized.class)
public class MathNodeTest {

    private final EvaluationContext mCtx = Mockito.mock(EvaluationContext.class);

    /** Provides test parameters. */
    @Parameters(name = "{index}: MathNode({0}, {1}, {2}) = {3}")
    public static Collection<Object[]> data() {
        return Arrays.asList(
                new Object[][] {
                    {MathNode.OP_ADD, 5.5, 4.5, 10.0},
                    {MathNode.OP_SUB, 10.0, 4.5, 5.5},
                    {MathNode.OP_MUL, 2.0, 4.5, 9.0},
                    {MathNode.OP_DIV, 9.0, 2.0, 4.5},
                    {MathNode.OP_DIV, 5.0, 0.0, Double.POSITIVE_INFINITY},
                    {MathNode.OP_DIV, -5.0, 0.0, Double.NEGATIVE_INFINITY},
                    {MathNode.OP_DIV, 0.0, 0.0, Double.NaN},
                    {MathNode.OP_ADD, 5.0, null, null},
                    {MathNode.OP_ADD, 5.0, true, null},
                    {MathNode.OP_ADD, 5L, 2, 7.0}, // type coercion
                });
    }

    private final int mOp;
    private final Object mLeft;
    private final Object mRight;
    private final Double mExpected;

    public MathNodeTest(int op, Object left, Object right, Double expected) {
        mOp = op;
        mLeft = left;
        mRight = right;
        mExpected = expected;
    }

    @Test
    public void evaluate() {
        EvaluationNode leftNode = EvaluationNodeFactory.create(literalNode(mLeft));
        EvaluationNode rightNode = EvaluationNodeFactory.create(literalNode(mRight));
        MathNode node = new MathNode(mOp, leftNode, rightNode);
        assertThat(node.evaluate(mCtx)).isEqualTo(mExpected);
    }
}
