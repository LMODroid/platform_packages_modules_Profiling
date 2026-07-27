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
import static org.junit.Assert.assertTrue;

import android.os.PersistableBundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class RuleDataSourceTest {

    @Test
    public void testRuleDataSourceBuilderAndGetters() {
        PersistableBundle config = new PersistableBundle();
        config.putString("test_key", "test_val");

        RuleDataSource source =
                new RuleDataSource.Builder("alias", "collector")
                        .setTrigger(true)
                        .setConfigParams(config)
                        .build();

        assertEquals("alias", source.getAlias());
        assertEquals("collector", source.getCollectorName());
        assertTrue(source.isTrigger());
        assertEquals("test_val", source.getConfigParams().getString("test_key"));
    }

    @Test
    public void testRuleDataSource_equalsAndHashCode() {
        PersistableBundle config1 = new PersistableBundle();
        config1.putString("key", "value");

        RuleDataSource source1 =
                new RuleDataSource.Builder("alias", "collector")
                        .setTrigger(true)
                        .setConfigParams(config1)
                        .build();

        PersistableBundle config2 = new PersistableBundle();
        config2.putString("key", "value");

        RuleDataSource source2 =
                new RuleDataSource.Builder("alias", "collector")
                        .setTrigger(true)
                        .setConfigParams(config2)
                        .build();

        RuleDataSource diffSource =
                new RuleDataSource.Builder("diff", "collector")
                        .setTrigger(true)
                        .setConfigParams(config1)
                        .build();

        assertEquals(source1, source2);
        assertEquals(source1.hashCode(), source2.hashCode());
        assertNotEquals(source1, diffSource);
        assertNotEquals(source1.hashCode(), diffSource.hashCode());
        assertNotEquals(source1, null);
    }

    @Test
    public void testRuleDataSource_parceling() {
        android.os.PersistableBundle config = new android.os.PersistableBundle();
        config.putString("test_key", "test_val");

        RuleDataSource original =
                new RuleDataSource.Builder("alias", "collector")
                        .setTrigger(true)
                        .setConfigParams(config)
                        .build();

        android.os.Parcel parcel = android.os.Parcel.obtain();
        original.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        RuleDataSource createdFromParcel = RuleDataSource.CREATOR.createFromParcel(parcel);

        assertEquals(original, createdFromParcel);
        parcel.recycle();
    }
}
