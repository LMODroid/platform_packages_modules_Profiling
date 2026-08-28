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

import java.nio.charset.StandardCharsets;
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
                    // Numbers
                    {RelationalNode.OP_GT, 5, 4, true},
                    {RelationalNode.OP_GT, 4, 5, false},
                    {RelationalNode.OP_LT, 4, 5, true},
                    {RelationalNode.OP_GTE, 5, 5, true},
                    {RelationalNode.OP_LTE, 5, 5, true},
                    {RelationalNode.OP_EQ, 5L, 5, true}, // Long vs Int EQ
                    {RelationalNode.OP_EQ, 5.0, 5, true}, // Double vs Int EQ
                    {RelationalNode.OP_NEQ, 5, 4, true},

                    // Strings
                    {RelationalNode.OP_EQ, "hello", "hello", true},
                    {RelationalNode.OP_EQ, "hello", "world", false},
                    {RelationalNode.OP_NEQ, "hello", "world", true},
                    {RelationalNode.OP_NEQ, "hello", "hello", false},
                    {RelationalNode.OP_GT, "b", "a", true},
                    {RelationalNode.OP_LT, "a", "b", true},
                    {RelationalNode.OP_GTE, "b", "b", true},
                    {RelationalNode.OP_LTE, "a", "b", true},

                    // byte[] vs String / byte[]
                    {
                        RelationalNode.OP_EQ,
                        "android.graphics.Bitmap".getBytes(StandardCharsets.UTF_8),
                        "android.graphics.Bitmap",
                        true
                    },
                    {
                        RelationalNode.OP_EQ,
                        "android.graphics.Bitmap",
                        "android.graphics.Bitmap".getBytes(StandardCharsets.UTF_8),
                        true
                    },
                    {RelationalNode.OP_EQ, "foo".getBytes(StandardCharsets.UTF_8), "bar", false},
                    {RelationalNode.OP_NEQ, "foo".getBytes(StandardCharsets.UTF_8), "bar", true},
                    {RelationalNode.OP_GT, "foo".getBytes(StandardCharsets.UTF_8), "bar", true},
                    {RelationalNode.OP_LT, "bar".getBytes(StandardCharsets.UTF_8), "foo", true},
                    {
                        RelationalNode.OP_EQ,
                        "foo".getBytes(StandardCharsets.UTF_8),
                        "foo".getBytes(StandardCharsets.UTF_8),
                        true
                    },

                    // Booleans cross-type & Transitive Equality (true == 1.0 == "true")
                    {RelationalNode.OP_EQ, true, true, true},
                    {RelationalNode.OP_EQ, false, false, true},
                    {RelationalNode.OP_EQ, true, false, false},
                    {RelationalNode.OP_NEQ, true, false, true},
                    {RelationalNode.OP_EQ, true, 1L, true},
                    {RelationalNode.OP_EQ, false, 0, true},
                    {RelationalNode.OP_EQ, 1, true, true},
                    {RelationalNode.OP_EQ, 0L, false, true},
                    {RelationalNode.OP_EQ, true, 0, false},
                    {RelationalNode.OP_EQ, true, 1.0, true},
                    {RelationalNode.OP_EQ, false, 0.0, true},
                    {RelationalNode.OP_EQ, true, 1.5, false},
                    {RelationalNode.OP_EQ, 1.5, true, false},
                    {RelationalNode.OP_EQ, false, 0.5, false},
                    {RelationalNode.OP_EQ, 0.5, false, false},
                    {RelationalNode.OP_EQ, true, "true", true},
                    {RelationalNode.OP_EQ, false, "FALSE", true},
                    {RelationalNode.OP_EQ, "true", true, true},
                    {RelationalNode.OP_EQ, true, "true".getBytes(StandardCharsets.UTF_8), true},
                    {RelationalNode.OP_EQ, "false".getBytes(StandardCharsets.UTF_8), false, true},
                    // Transitivity: 1.0 == true == "true"
                    {RelationalNode.OP_EQ, 1.0, "true", true},
                    {RelationalNode.OP_EQ, "true", 1.0, true},
                    {RelationalNode.OP_EQ, 0, "false", true},
                    {RelationalNode.OP_EQ, "false", 0.0, true},
                    {
                        RelationalNode.OP_EQ,
                        1.0,
                        "true".getBytes(StandardCharsets.UTF_8),
                        true
                    },
                    {RelationalNode.OP_EQ, "false".getBytes(StandardCharsets.UTF_8), 0, true},
                    {
                        RelationalNode.OP_EQ,
                        "true".getBytes(StandardCharsets.UTF_8),
                        "TRUE",
                        true
                    },

                    // Null / type mismatch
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
        EvaluationNode leftNode = nodeFor(mLeft);
        EvaluationNode rightNode = nodeFor(mRight);
        RelationalNode node = new RelationalNode(mOp, leftNode, rightNode);
        assertThat(node.evaluate(mCtx)).isEqualTo(mExpected);
    }

    private static EvaluationNode nodeFor(Object val) {
        if (val instanceof byte[] bytes) {
            return new EvaluationNode() {
                @Override
                public Object evaluate(EvaluationContext ctx) {
                    return bytes;
                }
            };
        }
        return EvaluationNodeFactory.create(literalNode(val));
    }
}
