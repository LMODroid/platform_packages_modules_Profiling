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

package android.os.cts;

import static android.os.profiling.anomaly.beta.flags.Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE;

import static org.junit.Assert.assertEquals;

import android.os.PersistableBundle;
import android.os.profiling.anomaly.AstNode;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RequiresFlagsEnabled(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
@RunWith(AndroidJUnit4.class)
public class AstNodeTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @ApiTest(
            apis = {
                "android.os.profiling.anomaly.AstNode.Builder#AstNode.Builder",
                "android.os.profiling.anomaly.AstNode.Builder#addChild",
                "android.os.profiling.anomaly.AstNode.Builder#setParameter",
                "android.os.profiling.anomaly.AstNode.Builder#build",
                "android.os.profiling.anomaly.AstNode#getNodeType",
                "android.os.profiling.anomaly.AstNode#getChildren",
                "android.os.profiling.anomaly.AstNode#getStringParameter",
                "android.os.profiling.anomaly.AstNode#getIntParameter",
                "android.os.profiling.anomaly.AstNode#getDoubleParameter",
                "android.os.profiling.anomaly.AstNode#getBooleanParameter",
                "android.os.profiling.anomaly.AstNode#getPersistableBundleParameter"
            })
    public void testAstNodeBuilder() {
        AstNode child = new AstNode.Builder(AstNode.NODE_TYPE_AND).build();

        PersistableBundle bundleParam = new PersistableBundle();
        bundleParam.putString("nested", "val");

        AstNode parent =
                new AstNode.Builder(AstNode.NODE_TYPE_AND)
                        .addChild(child)
                        .setParameter("key", "value")
                        .setParameter("int_key", 42)
                        .setParameter("double_key", 3.14)
                        .setParameter("bool_key", true)
                        .setParameter("bundle_key", bundleParam)
                        .build();

        assertEquals(AstNode.NODE_TYPE_AND, parent.getNodeType());
        assertEquals("value", parent.getStringParameter("key"));
        assertEquals(42, parent.getIntParameter("int_key", 0));
        assertEquals(3.14, parent.getDoubleParameter("double_key", 0.0), 0.001);
        assertEquals(true, parent.getBooleanParameter("bool_key", false));
        assertEquals("val", parent.getPersistableBundleParameter("bundle_key").getString("nested"));

        assertEquals(1, parent.getChildren().size());
        assertEquals(AstNode.NODE_TYPE_AND, parent.getChildren().get(0).getNodeType());
    }

    @ApiTest(
            apis = {
                "android.os.profiling.anomaly.AstNode.Builder#addChildren",
            })
    public void testAstNodeBuilder_withChildrenCollection() {
        AstNode child1 = new AstNode.Builder(AstNode.NODE_TYPE_AND).build();
        AstNode child2 = new AstNode.Builder(AstNode.NODE_TYPE_AND).build();

        AstNode parent =
                new AstNode.Builder(AstNode.NODE_TYPE_AND)
                        .addChildren(List.of(child1, child2))
                        .build();

        assertEquals(AstNode.NODE_TYPE_AND, parent.getNodeType());
        assertEquals(2, parent.getChildren().size());
        assertEquals(AstNode.NODE_TYPE_AND, parent.getChildren().get(0).getNodeType());
        assertEquals(AstNode.NODE_TYPE_AND, parent.getChildren().get(1).getNodeType());
    }
}
