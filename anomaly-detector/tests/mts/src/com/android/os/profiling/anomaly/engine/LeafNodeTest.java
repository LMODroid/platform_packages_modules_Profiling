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

import static com.android.os.profiling.anomaly.engine.AstTestUtils.booleanNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.constNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.nullNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.signalTimestampNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.signalValueNode;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_IS_NULL;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_REGEX_MATCH;

import static com.google.common.truth.Truth.assertThat;

import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.profiling.anomaly.AstNode;
import android.os.profiling.anomaly.AstNodeInternal;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.collector.SignalCollectorData;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.Map;

@RunWith(AndroidJUnit4.class)
public class LeafNodeTest {
    private final EvaluationContext mCtx =
            new EvaluationContext() {
                @Override
                public Object interpolate(String template) {
                    if ("{test}".equals(template)) return "interpolated_value";
                    return null;
                }

                @Override
                public void putIntoBundle(Bundle b, String k, Object v) {
                    if (v instanceof String) {
                        b.putString(k, (String) v);
                    }
                }

                @Override
                public Bundle getSignalPayload(String sourceAlias, Bundle queryParams) {
                    if ("src".equals(sourceAlias)) {
                        Bundle bundle = new Bundle();
                        bundle.putInt("field", 42);
                        bundle.putString("field2", "string_value");

                        Bundle nested = new Bundle();
                        nested.putString("child", "nested_value");
                        bundle.putBundle("parent", nested);

                        if (queryParams != null
                                && "interpolated_value".equals(queryParams.getString("q"))) {
                            bundle.putInt("field3", 100);
                        }

                        return bundle;
                    }
                    return null;
                }

                @Override
                public Long getTriggerTimestamp() {
                    return 12345L;
                }

                @Override
                public SignalCollectorData getTriggerData() {
                    return null;
                }
            };

    @Test
    public void evaluate_constantNode() {
        EvaluationNode node = EvaluationNodeFactory.create(constNode(5));
        assertThat(node).isInstanceOf(ConstNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(5);

        EvaluationNode node2 = EvaluationNodeFactory.create(constNode("string"));
        assertThat(node2).isInstanceOf(ConstNode.class);
        assertThat(node2.evaluate(mCtx)).isEqualTo("string");
    }

    @Test
    public void evaluate_isNullNode() {
        AstNodeInternal astNull =
                new AstNode.Builder(NODE_TYPE_IS_NULL).addChildren(List.of(nullNode())).build();
        EvaluationNode nodeNull = EvaluationNodeFactory.create(astNull);
        assertThat(nodeNull).isInstanceOf(IsNullNode.class);
        assertThat(nodeNull.evaluate(mCtx)).isEqualTo(true);

        AstNodeInternal astNotNull =
                new AstNode.Builder(NODE_TYPE_IS_NULL).addChildren(List.of(constNode(5))).build();
        EvaluationNode nodeNotNull = EvaluationNodeFactory.create(astNotNull);
        assertThat(nodeNotNull).isInstanceOf(IsNullNode.class);
        assertThat(nodeNotNull.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_booleanNode() {
        EvaluationNode node = EvaluationNodeFactory.create(booleanNode(true));
        assertThat(node).isInstanceOf(BooleanNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_signalValueNode() {
        EvaluationNode node = EvaluationNodeFactory.create(signalValueNode("src", "field"));
        assertThat(node.evaluate(mCtx)).isEqualTo(42);

        EvaluationNode node2 = EvaluationNodeFactory.create(signalValueNode("src", "field2"));
        assertThat(node2.evaluate(mCtx)).isEqualTo("string_value");
    }

    @Test
    public void evaluate_signalValueNode_withQueryParams() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        signalValueNode("src", "field3", Map.of("q", "{test}")));
        assertThat(node.evaluate(mCtx)).isEqualTo(100);
    }

    @Test
    public void evaluate_signalValueNode_nestedField() {
        EvaluationNode node = EvaluationNodeFactory.create(signalValueNode("src", "parent.child"));
        assertThat(node.evaluate(mCtx)).isEqualTo("nested_value");

        EvaluationNode nodeInvalidPath =
                EvaluationNodeFactory.create(signalValueNode("src", "parent.nonexistent"));
        assertThat(nodeInvalidPath.evaluate(mCtx)).isNull();

        EvaluationNode nodeNotBundle =
                EvaluationNodeFactory.create(signalValueNode("src", "field.child"));
        assertThat(nodeNotBundle.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_signalTimestampNode() {
        EvaluationNode node = EvaluationNodeFactory.create(signalTimestampNode());
        assertThat(node.evaluate(mCtx)).isEqualTo(12345L);
    }

    @Test
    public void evaluate_regexMatchNode() {
        PersistableBundle regexParams = new PersistableBundle();
        regexParams.putString("pattern", ".*Activity.*");

        AstNodeInternal astTrue =
                new AstNode.Builder(NODE_TYPE_REGEX_MATCH)
                        .setParams(regexParams)
                        .addChildren(List.of(constNode("android.app.Activity")))
                        .build();
        EvaluationNode nodeTrue = EvaluationNodeFactory.create(astTrue);
        assertThat(nodeTrue.evaluate(mCtx)).isEqualTo(true);

        AstNodeInternal astFalse =
                new AstNode.Builder(NODE_TYPE_REGEX_MATCH)
                        .setParams(regexParams)
                        .addChildren(List.of(constNode("android.app.Service")))
                        .build();
        EvaluationNode nodeFalse = EvaluationNodeFactory.create(astFalse);
        assertThat(nodeFalse.evaluate(mCtx)).isEqualTo(false);

        PersistableBundle anyPatternParams = new PersistableBundle();
        anyPatternParams.putString("pattern", ".*");

        AstNodeInternal astNull =
                new AstNode.Builder(NODE_TYPE_REGEX_MATCH)
                        .setParams(anyPatternParams)
                        .addChildren(List.of(nullNode()))
                        .build();
        EvaluationNode nodeNull = EvaluationNodeFactory.create(astNull);
        assertThat(nodeNull.evaluate(mCtx)).isNull();

        AstNodeInternal astNotString =
                new AstNode.Builder(NODE_TYPE_REGEX_MATCH)
                        .setParams(anyPatternParams)
                        .addChildren(List.of(constNode(123)))
                        .build();
        EvaluationNode nodeNotString = EvaluationNodeFactory.create(astNotString);
        assertThat(nodeNotString.evaluate(mCtx)).isNull();
    }
}
