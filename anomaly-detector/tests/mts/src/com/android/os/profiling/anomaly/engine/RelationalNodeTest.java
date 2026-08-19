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
public class RelationalNodeTest {

    private final EvaluationContext mCtx = Mockito.mock(EvaluationContext.class);

    /** Provides test parameters. */
    @Parameters(name = "{index}: evaluate({1} {0} {2}) = {3}")
    public static Collection<Object[]> data() {
        return Arrays.asList(
                new Object[][] {
                    {RelationalNode.OP_GT, 5, 4, true},
                    {RelationalNode.OP_GT, 4, 5, false},
                    {RelationalNode.OP_LT, 4, 5, true},
                    {RelationalNode.OP_GTE, 5, 5, true},
                    {RelationalNode.OP_LTE, 5, 5, true},
                    {RelationalNode.OP_EQ, 5L, 5, true}, // Long vs Int EQ
                    {RelationalNode.OP_NEQ, 5, 4, true},
                    {RelationalNode.OP_EQ, "hello", "hello", true},
                    {RelationalNode.OP_EQ, "hello", "world", false},
                    {RelationalNode.OP_NEQ, "hello", "world", true},
                    {RelationalNode.OP_NEQ, "hello", "hello", false},
                    {RelationalNode.OP_GT, 5, null, null}, // null propagation
                    {RelationalNode.OP_GT, 5, "string", null}, // type mismatch
                });
    }

    private final int mOp;
    private final Object mLeft;
    private final Object mRight;
    private final Boolean mExpected;

    public RelationalNodeTest(int op, Object left, Object right, Boolean expected) {
        mOp = op;
        mLeft = left;
        mRight = right;
        mExpected = expected;
    }

    @Test
    public void evaluate() {
        EvaluationNode leftNode = EvaluationNodeFactory.create(literalNode(mLeft));
        EvaluationNode rightNode = EvaluationNodeFactory.create(literalNode(mRight));
        RelationalNode node = new RelationalNode(mOp, leftNode, rightNode);
        assertThat(node.evaluate(mCtx)).isEqualTo(mExpected);
    }
}
