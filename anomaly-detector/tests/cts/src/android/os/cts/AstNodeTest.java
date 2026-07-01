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
                "android.os.profiling.anomaly.AstNode.Builder#build",
                "android.os.profiling.anomaly.AstNode.Builder#addChild",
                "android.os.profiling.anomaly.AstNode.Builder#addChildren",
                "android.os.profiling.anomaly.AstNode.Builder#setParams",
                "android.os.profiling.anomaly.AstNode#getNodeType",
                "android.os.profiling.anomaly.AstNode#getParams",
                "android.os.profiling.anomaly.AstNode#getChildren"
            })
    public void testAstNodeBuilder() {
        PersistableBundle params = new PersistableBundle();
        params.putString("key", "value");

        AstNode child = new AstNode.Builder(/* nodeType= */ "CHILD_NODE").build();

        AstNode parent =
                new AstNode.Builder(/* nodeType= */ "PARENT_NODE")
                        .addChild(child)
                        .setParams(params)
                        .build();

        assertEquals("PARENT_NODE", parent.getNodeType());
        assertEquals("value", parent.getParams().getString("key"));
        assertEquals(1, parent.getChildren().size());
        assertEquals("CHILD_NODE", parent.getChildren().get(0).getNodeType());
    }

    @Test
    @ApiTest(
            apis = {
                "android.os.profiling.anomaly.AstNode.Builder#addChildren",
            })
    public void testAstNodeBuilder_withChildrenCollection() {
        AstNode child1 = new AstNode.Builder(/* nodeType= */ "CHILD_1").build();
        AstNode child2 = new AstNode.Builder(/* nodeType= */ "CHILD_2").build();

        AstNode parent =
                new AstNode.Builder(/* nodeType= */ "PARENT_NODE")
                        .addChildren(List.of(child1, child2))
                        .build();

        assertEquals("PARENT_NODE", parent.getNodeType());
        assertEquals(2, parent.getChildren().size());
        assertEquals("CHILD_1", parent.getChildren().get(0).getNodeType());
        assertEquals("CHILD_2", parent.getChildren().get(1).getNodeType());
    }
}
