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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class AstNodeFacadeTest {

    @Test
    public void testAstNodeBuilderAndGetters() {
        AstNode child = new AstNode.Builder(AstNode.NODE_TYPE_UNKNOWN).build();
        AstNode parent =
                new AstNode.Builder(AstNode.NODE_TYPE_UNKNOWN)
                        .addChild(child)
                        .setParameter("key", "val")
                        .build();

        assertEquals(AstNode.NODE_TYPE_UNKNOWN, parent.getNodeType());
        assertEquals("val", parent.getStringParameter("key"));
        assertEquals(1, parent.getChildren().size());
        assertEquals(1, parent.getChildren().size()); // Call twice to hit the cache
        assertEquals(AstNode.NODE_TYPE_UNKNOWN, parent.getChildren().get(0).getNodeType());
    }

    @Test
    public void testPersistableBundleDeepEqualsAndHashCode() {
        android.os.PersistableBundle a = new android.os.PersistableBundle();
        a.putString("k1", "v1");
        a.putInt("k2", 42);
        android.os.PersistableBundle nestedA = new android.os.PersistableBundle();
        nestedA.putBoolean("nested_k", true);
        a.putPersistableBundle("k3", nestedA);

        android.os.PersistableBundle b = new android.os.PersistableBundle();
        b.putString("k1", "v1");
        b.putInt("k2", 42);
        android.os.PersistableBundle nestedB = new android.os.PersistableBundle();
        nestedB.putBoolean("nested_k", true);
        b.putPersistableBundle("k3", nestedB);

        AstNode nodeA = new AstNode.Builder(AstNode.NODE_TYPE_CONST).setParamsInternal(a).build();
        AstNode nodeB = new AstNode.Builder(AstNode.NODE_TYPE_CONST).setParamsInternal(b).build();

        assertTrue(nodeA.equals(nodeB));
        assertEquals(nodeA.hashCode(), nodeB.hashCode());

        b.putInt("k2", 43);
        AstNode nodeBModified =
                new AstNode.Builder(AstNode.NODE_TYPE_CONST).setParamsInternal(b).build();
        assertFalse(nodeA.equals(nodeBModified));
    }
}
