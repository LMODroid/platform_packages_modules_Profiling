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
                public Long getSignalTimestamp(String sourceAlias, Bundle queryParams) {
                    return null;
                }

                @Override
                public SignalCollectorData getTriggerData() {
                    return null;
                }
            };

    @Test
    public void evaluate_greaterThan() {
        RelationalNode node =
                new RelationalNode(RelationalNode.OP_GT, new ConstNode(5), new ConstNode(4));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);

        RelationalNode node2 =
                new RelationalNode(RelationalNode.OP_GT, new ConstNode(4), new ConstNode(5));
        assertThat(node2.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_lessThan() {
        RelationalNode node =
                new RelationalNode(RelationalNode.OP_LT, new ConstNode(4), new ConstNode(5));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_greaterThanOrEquals() {
        RelationalNode node =
                new RelationalNode(RelationalNode.OP_GTE, new ConstNode(5), new ConstNode(5));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_lessThanOrEquals() {
        RelationalNode node =
                new RelationalNode(RelationalNode.OP_LTE, new ConstNode(5), new ConstNode(5));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_equals_numbers() {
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
                        return 5; // Returns an Integer
                    }
                };
        RelationalNode node = new RelationalNode(RelationalNode.OP_EQ, left, right);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_notEquals_numbers() {
        RelationalNode node =
                new RelationalNode(RelationalNode.OP_NEQ, new ConstNode(5), new ConstNode(4));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_equals_strings() {
        RelationalNode node =
                new RelationalNode(
                        RelationalNode.OP_EQ, new ConstNode("hello"), new ConstNode("hello"));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);

        RelationalNode node2 =
                new RelationalNode(
                        RelationalNode.OP_EQ, new ConstNode("hello"), new ConstNode("world"));
        assertThat(node2.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_notEquals_strings() {
        RelationalNode node =
                new RelationalNode(
                        RelationalNode.OP_NEQ, new ConstNode("hello"), new ConstNode("hello"));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);

        RelationalNode node2 =
                new RelationalNode(
                        RelationalNode.OP_NEQ, new ConstNode("hello"), new ConstNode("world"));
        assertThat(node2.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_nullPropagation() {
        RelationalNode node =
                new RelationalNode(RelationalNode.OP_GT, new ConstNode(5), new NullNode());
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_typeMismatch_nonEquality_returnsNull() {
        RelationalNode node =
                new RelationalNode(RelationalNode.OP_GT, new ConstNode(5), new ConstNode("string"));
        assertThat(node.evaluate(mCtx)).isNull();
    }
}
