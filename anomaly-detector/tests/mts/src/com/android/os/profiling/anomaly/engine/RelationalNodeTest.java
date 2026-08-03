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

import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_EQ;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_GT;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_GTE;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_LT;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_LTE;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_NEQ;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.astNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.constNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.nullNode;

import static com.google.common.truth.Truth.assertThat;

import android.os.Bundle;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.collector.SignalCollectorData;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class RelationalNodeTest {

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
                public SignalCollectorData getTriggerData() {
                    return null;
                }
            };

    @Test
    public void evaluate_greaterThan_true() {
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_GT, constNode(5), constNode(4)));
        assertThat(node).isInstanceOf(RelationalNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_greaterThan_false() {
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_GT, constNode(4), constNode(5)));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_lessThan_true() {
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_LT, constNode(4), constNode(5)));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_greaterThanOrEquals_true() {
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_GTE, constNode(5), constNode(5)));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_lessThanOrEquals_true() {
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_LTE, constNode(5), constNode(5)));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_equals_mixedNumericTypes_returnsTrue() {
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_EQ, constNode(5L), constNode(5)));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_notEquals_numbers_true() {
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_NEQ, constNode(5), constNode(4)));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_equals_strings_equal_returnsTrue() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_EQ, constNode("hello"), constNode("hello")));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_equals_strings_unequal_returnsFalse() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_EQ, constNode("hello"), constNode("world")));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_notEquals_strings_equal_returnsFalse() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_NEQ, constNode("hello"), constNode("hello")));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_notEquals_strings_unequal_returnsTrue() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_NEQ, constNode("hello"), constNode("world")));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_nullChild_returnsNull() {
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_GT, constNode(5), nullNode()));
        assertThat(node).isInstanceOf(RelationalNode.class);
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_typeMismatch_returnsNull() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_GT, constNode(5), constNode("string")));
        assertThat(node).isInstanceOf(RelationalNode.class);
        assertThat(node.evaluate(mCtx)).isNull();
    }
}
