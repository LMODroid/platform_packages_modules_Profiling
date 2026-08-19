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

import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_AND;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_NOT;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_OR;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.astNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.booleanNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.nullNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.signalValueNode;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.core.AstNode;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;

@RunWith(AndroidJUnit4.class)
public class LogicNodeTest {

    private final EvaluationContext mCtx = Mockito.mock(EvaluationContext.class);

    @Test
    public void evaluate_and_bothTrue_returnsTrue() {
        AstNode astNode = astNode(NODE_TYPE_AND, booleanNode(true), booleanNode(true));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node).isInstanceOf(LogicNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_and_oneFalse_returnsFalse() {
        AstNode astNode = astNode(NODE_TYPE_AND, booleanNode(true), booleanNode(false));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node).isInstanceOf(LogicNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_and_shortCircuit() {
        AstNode astNode =
                astNode(NODE_TYPE_AND, booleanNode(false), signalValueNode("failing", "field"));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_or_oneTrue_returnsTrue() {
        AstNode astNode = astNode(NODE_TYPE_OR, booleanNode(false), booleanNode(true));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node).isInstanceOf(LogicNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_or_bothFalse_returnsFalse() {
        AstNode astNode = astNode(NODE_TYPE_OR, booleanNode(false), booleanNode(false));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node).isInstanceOf(LogicNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_or_shortCircuit() {
        AstNode astNode =
                astNode(NODE_TYPE_OR, booleanNode(true), signalValueNode("failing", "field"));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_not_true_returnsFalse() {
        AstNode astNode = astNode(NODE_TYPE_NOT, booleanNode(true));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node).isInstanceOf(LogicNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_not_false_returnsTrue() {
        AstNode astNode = astNode(NODE_TYPE_NOT, booleanNode(false));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node).isInstanceOf(LogicNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_not_nullChild_returnsNull() {
        AstNode astNode = astNode(NODE_TYPE_NOT, nullNode());
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_and_nullAndTrue_returnsNull() {
        AstNode astNode = astNode(NODE_TYPE_AND, nullNode(), booleanNode(true));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_and_nullAndFalse_returnsFalse() {
        AstNode astNode = astNode(NODE_TYPE_AND, nullNode(), booleanNode(false));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_and_falseAndNull_returnsFalse() {
        AstNode astNode = astNode(NODE_TYPE_AND, booleanNode(false), nullNode());
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_or_nullAndTrue_returnsTrue() {
        AstNode astNode = astNode(NODE_TYPE_OR, nullNode(), booleanNode(true));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_or_nullAndFalse_returnsNull() {
        AstNode astNode = astNode(NODE_TYPE_OR, nullNode(), booleanNode(false));
        EvaluationNode node = EvaluationNodeFactory.create(astNode);
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void create_not_invalidChildCount_returnsNullNode() {
        AstNode zeroChildren = astNode(NODE_TYPE_NOT);
        assertThat(EvaluationNodeFactory.create(zeroChildren)).isInstanceOf(NullNode.class);

        AstNode twoChildren = astNode(NODE_TYPE_NOT, booleanNode(true), booleanNode(false));
        assertThat(EvaluationNodeFactory.create(twoChildren)).isInstanceOf(NullNode.class);
    }

    @Test
    public void from_not_invalidChildCount_throwsException() {
        AstNode zeroChildren = astNode(NODE_TYPE_NOT);
        assertThrows(
                IllegalArgumentException.class,
                () -> LogicNode.from(zeroChildren));

        AstNode twoChildren = astNode(NODE_TYPE_NOT, booleanNode(true), booleanNode(false));
        assertThrows(
                IllegalArgumentException.class,
                () -> LogicNode.from(twoChildren));
    }
}
