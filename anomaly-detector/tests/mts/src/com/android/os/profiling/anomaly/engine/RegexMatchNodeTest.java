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

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;

import java.nio.charset.StandardCharsets;
import java.util.regex.PatternSyntaxException;

@RunWith(AndroidJUnit4.class)
public class RegexMatchNodeTest {

    private final EvaluationContext mCtx = Mockito.mock(EvaluationContext.class);

    @Test
    public void evaluate_regexMatchNode() {
        RegexMatchNode nodeTrue =
                new RegexMatchNode(
                        EvaluationNodeFactory.create(literalNode("android.app.Activity")),
                        ".*Activity.*");
        assertThat(nodeTrue.evaluate(mCtx)).isEqualTo(true);

        RegexMatchNode nodeFalse =
                new RegexMatchNode(
                        EvaluationNodeFactory.create(literalNode("android.app.Service")),
                        ".*Activity.*");
        assertThat(nodeFalse.evaluate(mCtx)).isEqualTo(false);

        // byte[] matching
        EvaluationNode byteNode =
                new EvaluationNode() {
                    @Override
                    public Object evaluate(EvaluationContext ctx) {
                        return "android.graphics.Bitmap".getBytes(StandardCharsets.UTF_8);
                    }
                };
        RegexMatchNode byteNodeTrue = new RegexMatchNode(byteNode, ".*Bitmap.*");
        assertThat(byteNodeTrue.evaluate(mCtx)).isEqualTo(true);
        RegexMatchNode byteNodeFalse = new RegexMatchNode(byteNode, ".*Activity.*");
        assertThat(byteNodeFalse.evaluate(mCtx)).isEqualTo(false);

        // CharSequence (StringBuilder) matching
        EvaluationNode seqNode =
                new EvaluationNode() {
                    @Override
                    public Object evaluate(EvaluationContext ctx) {
                        return new StringBuilder("android.widget.TextView");
                    }
                };
        RegexMatchNode seqNodeTrue = new RegexMatchNode(seqNode, ".*TextView.*");
        assertThat(seqNodeTrue.evaluate(mCtx)).isEqualTo(true);

        RegexMatchNode nodeNull = new RegexMatchNode(NullNode.INSTANCE, ".*");
        assertThat(nodeNull.evaluate(mCtx)).isNull();

        RegexMatchNode nodeNotString =
                new RegexMatchNode(EvaluationNodeFactory.create(literalNode(123)), ".*");
        assertThat(nodeNotString.evaluate(mCtx)).isNull();
    }

    @Test(expected = PatternSyntaxException.class)
    public void evaluate_regexMatchNode_invalidPattern_throwsException() {
        new RegexMatchNode(EvaluationNodeFactory.create(literalNode("test")), "[abc");
    }
}
