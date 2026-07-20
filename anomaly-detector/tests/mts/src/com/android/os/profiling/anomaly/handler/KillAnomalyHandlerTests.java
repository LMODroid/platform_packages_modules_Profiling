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

package com.android.os.profiling.anomaly.handler;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.ApplicationExitInfo;
import android.os.Process;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.attribute.SummaryAttribute;
import com.android.os.profiling.anomaly.attribute.UidAttribute;
import com.android.os.profiling.anomaly.core.AnomalyReport;
import com.android.os.profiling.anomaly.wrapper.SystemServiceFetcher;
import com.android.server.am.ActivityManagerLocal;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

/** Tests for {@link KillAnomalyHandler}. */
@RunWith(AndroidJUnit4.class)
public final class KillAnomalyHandlerTests {
    @Rule public MockitoRule mMockitoRule = MockitoJUnit.rule();
    @Rule public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    @Mock private SystemServiceFetcher mMockSystemServiceFetcher;
    @Mock private ActivityManagerLocal mMockActivityManagerLocal;
    @Mock private AnomalyReport mMockReport;

    private KillAnomalyHandler mHandler;

    private static final int TEST_UID = 10001;

    private static final String TEST_SUMMARY = "Critical binder spam";

    @Before
    public void setUp() {
        when(mMockSystemServiceFetcher.getActivityManagerLocal())
                .thenReturn(mMockActivityManagerLocal);

        mHandler = new KillAnomalyHandler(mMockSystemServiceFetcher);
    }

    @Test
    @RequiresFlagsEnabled(android.app.Flags.FLAG_ANOMALY_TREATMENTS_PLATFORM)
    public void execute_callsKillApplication() {
        UidAttribute uidAttribute = new UidAttribute(TEST_UID);
        SummaryAttribute summaryAttribute = new SummaryAttribute(TEST_SUMMARY);

        when(mMockReport.get(UidAttribute.class)).thenReturn(uidAttribute);
        when(mMockReport.get(SummaryAttribute.class)).thenReturn(summaryAttribute);

        mHandler.execute(mMockReport);

        verify(mMockActivityManagerLocal).killApplication(
                eq(TEST_UID),
                eq(/* pid = */ 0),
                eq(TEST_SUMMARY),
                eq(ApplicationExitInfo.REASON_ANOMALY));
    }

    @Test
    @RequiresFlagsEnabled(android.app.Flags.FLAG_ANOMALY_TREATMENTS_PLATFORM)
    public void execute_withoutUidAttribute_doesNotCallKillApplication() {
        when(mMockReport.get(UidAttribute.class)).thenReturn(null);

        mHandler.execute(mMockReport);

        verify(mMockActivityManagerLocal, never())
                .killApplication(anyInt(), anyInt(), any(), anyInt());
    }

    @Test
    @RequiresFlagsEnabled(android.app.Flags.FLAG_ANOMALY_TREATMENTS_PLATFORM)
    public void execute_activityManagerLocalIsNull_doesNotCallKillApplication() {
        UidAttribute uidAttribute = new UidAttribute(TEST_UID);
        when(mMockReport.get(UidAttribute.class)).thenReturn(uidAttribute);
        when(mMockSystemServiceFetcher.getActivityManagerLocal()).thenReturn(null);

        mHandler.execute(mMockReport);

        verify(mMockActivityManagerLocal, never())
                .killApplication(anyInt(), anyInt(), any(), anyInt());
    }

    @Test
    @RequiresFlagsDisabled(android.app.Flags.FLAG_ANOMALY_TREATMENTS_PLATFORM)
    public void execute_killApplicationPlatformFlagIsDisabled_doesNotCallKillApplication() {
        UidAttribute uidAttribute = new UidAttribute(TEST_UID);
        SummaryAttribute summaryAttribute = new SummaryAttribute(TEST_SUMMARY);

        when(mMockReport.get(UidAttribute.class)).thenReturn(uidAttribute);
        when(mMockReport.get(SummaryAttribute.class)).thenReturn(summaryAttribute);

        mHandler.execute(mMockReport);

        verify(mMockActivityManagerLocal, never())
                .killApplication(anyInt(), anyInt(), any(), anyInt());
    }

    @Test
    @RequiresFlagsEnabled(android.app.Flags.FLAG_ANOMALY_TREATMENTS_PLATFORM)
    public void execute_nullSummaryAttribute_usesDefaultMessage() {
        UidAttribute uidAttribute = new UidAttribute(TEST_UID);

        when(mMockReport.get(UidAttribute.class)).thenReturn(uidAttribute);
        when(mMockReport.get(SummaryAttribute.class)).thenReturn(null);

        mHandler.execute(mMockReport);

        verify(mMockActivityManagerLocal).killApplication(
                eq(TEST_UID),
                eq(/* pid = */ 0),
                eq("Critical resource abuse detected for UID " + TEST_UID),
                eq(ApplicationExitInfo.REASON_ANOMALY));
    }

    @Test
    @RequiresFlagsEnabled(android.app.Flags.FLAG_ANOMALY_TREATMENTS_PLATFORM)
    public void execute_emptySummaryAttribute_usesDefaultMessage() {
        UidAttribute uidAttribute = new UidAttribute(TEST_UID);
        SummaryAttribute summaryAttribute = new SummaryAttribute("");

        when(mMockReport.get(UidAttribute.class)).thenReturn(uidAttribute);
        when(mMockReport.get(SummaryAttribute.class)).thenReturn(summaryAttribute);

        mHandler.execute(mMockReport);

        verify(mMockActivityManagerLocal).killApplication(
                eq(TEST_UID),
                eq(/* pid = */ 0),
                eq("Critical resource abuse detected for UID " + TEST_UID),
                eq(ApplicationExitInfo.REASON_ANOMALY));
    }

    @Test
    @RequiresFlagsEnabled(android.app.Flags.FLAG_ANOMALY_TREATMENTS_PLATFORM)
    public void execute_withSystemUid_doesNotCallKillApplication() {
        UidAttribute uidAttribute = new UidAttribute(Process.SYSTEM_UID);

        when(mMockReport.get(UidAttribute.class)).thenReturn(uidAttribute);

        mHandler.execute(mMockReport);

        verify(mMockActivityManagerLocal, never())
                .killApplication(anyInt(), anyInt(), any(), anyInt());
    }
}
