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
import static com.android.os.profiling.anomaly.engine.AstTestUtils.numberNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.signalTimestampNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.signalValueNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.stringNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.systemConstantNode;

import static com.google.common.truth.Truth.assertThat;

import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.system.Os;
import android.system.OsConstants;
import android.util.DisplayMetrics;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.collector.FlexibleData;

import org.junit.Test;
import org.junit.runner.RunWith;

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
                public FlexibleData getTriggerData() {
                    return null;
                }
            };

    @Test
    public void evaluate_numberNode() {
        EvaluationNode node = EvaluationNodeFactory.create(numberNode(5));
        assertThat(node).isInstanceOf(NumberNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(5);

        EvaluationNode nodeLong = EvaluationNodeFactory.create(numberNode(5000000000L));
        assertThat(nodeLong).isInstanceOf(NumberNode.class);
        assertThat(nodeLong.evaluate(mCtx)).isEqualTo(5000000000L);

        EvaluationNode nodeDouble = EvaluationNodeFactory.create(numberNode(3.14));
        assertThat(nodeDouble).isInstanceOf(NumberNode.class);
        assertThat(nodeDouble.evaluate(mCtx)).isEqualTo(3.14);
    }

    @Test
    public void evaluate_stringNode() {
        EvaluationNode node = EvaluationNodeFactory.create(stringNode("string"));
        assertThat(node).isInstanceOf(StringNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo("string");
    }

    @Test
    public void evaluate_systemConstantNode_systemConstants() {
        EvaluationNode nodeMem =
                EvaluationNodeFactory.create(
                        systemConstantNode(SystemConstantNode.SYS_DEVICE_TOTAL_MEMORY_MB));
        assertThat(nodeMem).isInstanceOf(SystemConstantNode.class);
        long pages = Os.sysconf(OsConstants._SC_PHYS_PAGES);
        long pageSize = Os.sysconf(OsConstants._SC_PAGE_SIZE);
        Long expectedMem =
                (pages <= 0 || pageSize <= 0) ? null : (pages * pageSize) / (1024L * 1024L);
        assertThat(nodeMem.evaluate(mCtx)).isEqualTo(expectedMem);

        EvaluationNode nodePixels =
                EvaluationNodeFactory.create(
                        systemConstantNode(SystemConstantNode.SYS_DEVICE_SCREEN_TOTAL_PIXELS));
        assertThat(nodePixels).isInstanceOf(SystemConstantNode.class);
        DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
        long expectedPixels = (long) dm.widthPixels * dm.heightPixels;
        assertThat(nodePixels.evaluate(mCtx)).isEqualTo(expectedPixels);

        EvaluationNode nodeSdk =
                EvaluationNodeFactory.create(
                        systemConstantNode(SystemConstantNode.SYS_ANDROID_SDK_VERSION));
        assertThat(nodeSdk).isInstanceOf(SystemConstantNode.class);
        assertThat(nodeSdk.evaluate(mCtx)).isEqualTo(Build.VERSION.SDK_INT);

        EvaluationNode nodeUnknown =
                EvaluationNodeFactory.create(systemConstantNode("sys.unknown"));
        assertThat(nodeUnknown).isInstanceOf(SystemConstantNode.class);
        assertThat(nodeUnknown.evaluate(mCtx)).isNull();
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

        EvaluationNode nodeTrailingDot =
                EvaluationNodeFactory.create(signalValueNode("src", "parent."));
        assertThat(nodeTrailingDot.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_signalValueNode_missingPayload() {
        EvaluationNode node = EvaluationNodeFactory.create(signalValueNode("unknown_src", "field"));
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_signalTimestampNode() {
        EvaluationNode node = EvaluationNodeFactory.create(signalTimestampNode());
        assertThat(node.evaluate(mCtx)).isEqualTo(12345L);
    }
}
