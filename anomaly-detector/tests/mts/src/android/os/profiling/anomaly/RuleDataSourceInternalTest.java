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

@SmallTest
@RunWith(AndroidJUnit4.class)
public class RuleDataSourceInternalTest {

    @Test
    public void testRuleDataSourceInternal_equalsAndHashCode() {
        PersistableBundle config1 = new PersistableBundle();
        config1.putString("key", "value");

        RuleDataSourceInternal source1 =
                new RuleDataSourceInternal("alias", "collector", true, config1);

        PersistableBundle config2 = new PersistableBundle();
        config2.putString("key", "value");

        RuleDataSourceInternal source2 =
                new RuleDataSourceInternal("alias", "collector", true, config2);

        RuleDataSourceInternal diffSource =
                new RuleDataSourceInternal("diff", "collector", true, config1);

        assertEquals(source1, source2);
        assertEquals(source1.hashCode(), source2.hashCode());
        assertNotEquals(source1, diffSource);
        assertNotEquals(source1.hashCode(), diffSource.hashCode());
        assertNotEquals(source1, null);
    }
}
