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

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class RuleEnablementTest {

    @Test
    public void testRuleEnablementGetters() {
        RuleEnablement enablement = new RuleEnablement(12345L, Duration.ofSeconds(5));

        assertEquals(12345L, enablement.getRuleId());
        assertEquals(5000L, enablement.getTtl().toMillis());
    }

    @Test
    public void testRuleEnablement_parceling() {
        RuleEnablement original = new RuleEnablement(12345L, Duration.ofSeconds(5));
        android.os.Parcel parcel = android.os.Parcel.obtain();
        original.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        RuleEnablement createdFromParcel = RuleEnablement.CREATOR.createFromParcel(parcel);
        assertEquals(original.getRuleId(), createdFromParcel.getRuleId());
        assertEquals(original.getTtl(), createdFromParcel.getTtl());
        parcel.recycle();
    }
}
