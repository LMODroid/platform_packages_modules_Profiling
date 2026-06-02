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

import android.os.profiling.anomaly.RuleEnablement;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;

@RequiresFlagsEnabled(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
@RunWith(AndroidJUnit4.class)
public class RuleEnablementTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @ApiTest(
            apis = {
                "android.os.profiling.anomaly.RuleEnablement#getRuleId",
                "android.os.profiling.anomaly.RuleEnablement#getTtl"
            })
    public void testRuleEnablement() {
        RuleEnablement enablement =
                new RuleEnablement(/* ruleId= */ 12345L, /* ttl= */ Duration.ofSeconds(5));

        assertEquals(12345L, enablement.getRuleId());
        assertEquals(5000L, enablement.getTtl().toMillis());
    }
}
