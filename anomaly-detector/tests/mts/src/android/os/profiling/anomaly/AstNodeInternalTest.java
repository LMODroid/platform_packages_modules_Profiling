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
import static org.junit.Assert.assertNotEquals;

import android.os.PersistableBundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class AstNodeInternalTest {

    @Test
    public void testAstNodeInternal_equalsAndHashCode() {
        PersistableBundle params1 = new PersistableBundle();
        params1.putString("key", "value");

        AstNodeInternal child1 =
                new AstNodeInternal("CHILD", /* children= */ null, /* params= */ null);

        AstNodeInternal node1 = new AstNodeInternal("NODE", List.of(child1), params1);

        PersistableBundle params2 = new PersistableBundle();
        params2.putString("key", "value");
        AstNodeInternal child2 =
                new AstNodeInternal("CHILD", /* children= */ null, /* params= */ null);

        AstNodeInternal node2 = new AstNodeInternal("NODE", List.of(child2), params2);

        AstNodeInternal diffNode = new AstNodeInternal("DIFF_NODE", List.of(child1), params1);

        assertEquals(node1, node2);
        assertEquals(node1.hashCode(), node2.hashCode());
        assertNotEquals(node1, diffNode);
        assertNotEquals(node1.hashCode(), diffNode.hashCode());
        assertNotEquals(node1, null);
    }
}
