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
import static org.junit.Assert.assertNotNull;

import android.os.PersistableBundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class RuleDataSourceTest {

    @Test
    public void testBuilderAndGetters() {
        PersistableBundle params = new PersistableBundle();
        params.putString("key", "value");

        RuleDataSource source =
                new RuleDataSource.Builder("alias1", "collector1").setConfigParams(params).build();

        assertEquals("alias1", source.getAlias());
        assertNotNull(source.getConfigParams());
        assertEquals("value", source.getConfigParams().getString("key"));
    }

    @Test
    public void testEqualsAndHashCode() {
        PersistableBundle params1 = new PersistableBundle();
        params1.putString("key", "value");

        RuleDataSource source1 =
                new RuleDataSource.Builder("alias1", "collector1").setConfigParams(params1).build();

        PersistableBundle params2 = new PersistableBundle();
        params2.putString("key", "value");

        RuleDataSource source2 =
                new RuleDataSource.Builder("alias1", "collector1").setConfigParams(params2).build();

        RuleDataSource source3 =
                new RuleDataSource.Builder("alias2", "collector1").setConfigParams(params1).build();

        assertEquals(source1, source2);
        assertEquals(source1.hashCode(), source2.hashCode());

        assertNotEquals(source1, source3);
        assertNotEquals(source1.hashCode(), source3.hashCode());
    }
}
