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

package com.android.os.profiling.anomaly.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.os.PersistableBundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class AstNodeTest {

    @Test
    public void testBuilderAndGetters() {
        PersistableBundle params = new PersistableBundle();
        params.putString("key1", "val1");

        AstNode child1 =
                new AstNode.Builder(AstNode.NODE_TYPE_BOOLEAN).setParameter("bVal", true).build();

        AstNode parent =
                new AstNode.Builder(AstNode.NODE_TYPE_AND)
                        .setParameter("k", "v")
                        .addChild(child1)
                        .build();

        assertEquals(AstNode.NODE_TYPE_AND, parent.getNodeType());
        assertEquals(1, parent.getChildren().size());
        assertEquals(child1, parent.getChildren().get(0));
        assertEquals("v", parent.getStringParameter("k"));
    }

    @Test
    public void testEqualsAndHashCode() {
        AstNode child1 =
                new AstNode.Builder(AstNode.NODE_TYPE_BOOLEAN).setParameter("bVal", true).build();

        AstNode child2 =
                new AstNode.Builder(AstNode.NODE_TYPE_BOOLEAN).setParameter("bVal", true).build();

        AstNode child3 =
                new AstNode.Builder(AstNode.NODE_TYPE_BOOLEAN).setParameter("bVal", false).build();

        assertEquals(child1, child2);
        assertEquals(child1.hashCode(), child2.hashCode());

        assertNotEquals(child1, child3);
        assertNotEquals(child1.hashCode(), child3.hashCode());
    }

    @Test
    public void setParameter_addsLongParameter() {
        AstNode node =
                new AstNode.Builder(AstNode.NODE_TYPE_RATE_OF_CHANGE)
                        .setParameter("duration", 1000L)
                        .build();
        assertEquals(1000L, node.getParamsInternal().getLong("duration"));
    }
}
