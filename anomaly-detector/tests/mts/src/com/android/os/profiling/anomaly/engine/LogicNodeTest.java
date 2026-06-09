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

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class LogicNodeTest {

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
    public void evaluate_and() {
        LogicNode node =
                new LogicNode(
                        LogicNode.OP_AND, List.of(new BooleanNode(true), new BooleanNode(true)));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);

        node =
                new LogicNode(
                        LogicNode.OP_AND, List.of(new BooleanNode(true), new BooleanNode(false)));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_and_shortCircuit() {
        EvaluationNode failingNode =
                new EvaluationNode() {
                    @Override
                    public Object evaluate(EvaluationContext ctx) {
                        throw new RuntimeException("Should not be evaluated");
                    }
                };
        LogicNode node =
                new LogicNode(LogicNode.OP_AND, List.of(new BooleanNode(false), failingNode));
        // Short circuits after false, does not evaluate failingNode
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_or() {
        LogicNode node =
                new LogicNode(
                        LogicNode.OP_OR, List.of(new BooleanNode(false), new BooleanNode(true)));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);

        node =
                new LogicNode(
                        LogicNode.OP_OR, List.of(new BooleanNode(false), new BooleanNode(false)));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_or_shortCircuit() {
        EvaluationNode failingNode =
                new EvaluationNode() {
                    @Override
                    public Object evaluate(EvaluationContext ctx) {
                        throw new RuntimeException("Should not be evaluated");
                    }
                };
        LogicNode node =
                new LogicNode(LogicNode.OP_OR, List.of(new BooleanNode(true), failingNode));
        // Short circuits after true, does not evaluate failingNode
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_not() {
        LogicNode node = new LogicNode(LogicNode.OP_NOT, List.of(new BooleanNode(true)));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);

        node = new LogicNode(LogicNode.OP_NOT, List.of(new BooleanNode(false)));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_nullPropagation() {
        LogicNode node = new LogicNode(LogicNode.OP_NOT, List.of(new NullNode()));
        assertThat(node.evaluate(mCtx)).isNull();

        node = new LogicNode(LogicNode.OP_AND, List.of(new NullNode(), new BooleanNode(true)));
        assertThat(node.evaluate(mCtx)).isNull();

        // AND short circuits if it finds false, even if there's a null
        node = new LogicNode(LogicNode.OP_AND, List.of(new NullNode(), new BooleanNode(false)));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);

        node = new LogicNode(LogicNode.OP_AND, List.of(new BooleanNode(false), new NullNode()));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);

        node = new LogicNode(LogicNode.OP_OR, List.of(new NullNode(), new BooleanNode(false)));
        assertThat(node.evaluate(mCtx)).isNull();

        // OR short circuits if it finds true, even if there's a null
        node = new LogicNode(LogicNode.OP_OR, List.of(new NullNode(), new BooleanNode(true)));
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }
}
