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
import static org.junit.Assert.assertTrue;

import android.os.PersistableBundle;
import android.os.profiling.anomaly.RuleDataSource;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RequiresFlagsEnabled(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
@RunWith(AndroidJUnit4.class)
public class RuleDataSourceTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @ApiTest(
            apis = {
                "android.os.profiling.anomaly.RuleDataSource.Builder#build",
                "android.os.profiling.anomaly.RuleDataSource.Builder#setTrigger",
                "android.os.profiling.anomaly.RuleDataSource.Builder#setConfigParams",
                "android.os.profiling.anomaly.RuleDataSource#getAlias",
                "android.os.profiling.anomaly.RuleDataSource#getCollectorName",
                "android.os.profiling.anomaly.RuleDataSource#isTrigger",
                "android.os.profiling.anomaly.RuleDataSource#getConfigParams"
            })
    public void testRuleDataSourceBuilder() {
        PersistableBundle config = new PersistableBundle();
        config.putString("test_key", "test_value");

        RuleDataSource source =
                new RuleDataSource.Builder(
                                /* alias= */ "my_alias", /* collectorName= */ "my_collector")
                        .setTrigger(/* isTrigger= */ true)
                        .setConfigParams(config)
                        .build();

        assertEquals("my_alias", source.getAlias());
        assertEquals("my_collector", source.getCollectorName());
        assertTrue(source.isTrigger());
        assertEquals("test_value", source.getConfigParams().getString("test_key"));
    }
}
