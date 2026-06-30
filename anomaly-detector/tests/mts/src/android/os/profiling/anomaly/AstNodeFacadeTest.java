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

package android.os.profiling.anomaly;

import static org.junit.Assert.assertEquals;

import android.os.PersistableBundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class AstNodeFacadeTest {

    @Test
    public void testAstNodeBuilderAndGetters() {
        PersistableBundle params = new PersistableBundle();
        params.putString("key", "val");

        AstNode child = new AstNode.Builder("CHILD").build();
        AstNode parent = new AstNode.Builder("PARENT").addChild(child).setParams(params).build();

        assertEquals("PARENT", parent.getNodeType());
        assertEquals("val", parent.getParams().getString("key"));
        assertEquals(1, parent.getChildren().size());
        assertEquals(1, parent.getChildren().size()); // Call twice to hit the cache
        assertEquals("CHILD", parent.getChildren().get(0).getNodeType());
    }
}
