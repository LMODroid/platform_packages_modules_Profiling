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

package com.android.os.profiling.anomaly.internal;

import static android.os.profiling.anomaly.beta.flags.Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE;
import static android.os.profiling.anomaly.flags.Flags.FLAG_ANOMALY_DETECTOR_CORE_C;

import static com.google.common.truth.Truth.assertThat;

import android.app.UiAutomation;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * Integration tests verifying statsd anomaly detection rules and subscription cleanup via shell
 * commands.
 *
 * <p>NOTE: this test is currently NOT running in the automated suite due to jarjar, and will be
 * moved to a separate test suite in a separate change. It is still included because it provides
 * useful example and is used in follow-up CLs - and we don't have yet an integration test suite.
 *
 * <p>NOTE: Until {@code FLAG_ANOMALY_DETECTOR_RULE_ENGINE} is enabled by default in the platform,
 * running these tests on a device requires manually enabling the flag and rebooting before
 * execution:
 *
 * <pre>
 * adb shell su root aflags enable \
 *   android.os.profiling.anomaly.beta.flags.anomaly_detector_rule_engine
 * adb reboot
 * </pre>
 */
@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled({FLAG_ANOMALY_DETECTOR_CORE_C, FLAG_ANOMALY_DETECTOR_RULE_ENGINE})
public final class StatsdShellIntegrationTests {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final int TAG_WAKELOCK = 10;
    private static final int TAG_APP_BREADCRUMB = 47;
    private static final long SLEEP_STIMULUS_MILLIS = 500L;

    private UiAutomation mUiAutomation;

    @Before
    public void setUp() {
        mUiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        mUiAutomation.adoptShellPermissionIdentity();
    }

    @After
    public void tearDown() {
        // Ensure any leftover shell atoms are cleaned up
        try {
            readFromPfd(mUiAutomation.executeShellCommand("cmd anomaly_detector atoms"));
        } catch (Exception e) {
            // Ignore
        }
        if (mUiAutomation != null) {
            mUiAutomation.dropShellPermissionIdentity();
        }
    }

    private String readFromPfd(ParcelFileDescriptor pfd) throws IOException {
        try (InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(pfd);
                BufferedReader reader = new BufferedReader(new InputStreamReader(is))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append("\n");
            }
            return sb.toString();
        }
    }

    @Test
    public void statsdSubscriptionViaShell() throws Exception {
        ParcelFileDescriptor pfd =
                mUiAutomation.executeShellCommand("cmd anomaly_detector atoms " + TAG_WAKELOCK);

        BufferedReader reader =
                new BufferedReader(
                        new InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(pfd)));

        String line = reader.readLine();
        assertThat(line).contains("Subscribed to atoms: [" + TAG_WAKELOCK + "]");

        mUiAutomation.executeShellCommand("input keyevent 26");
        SystemClock.sleep(SLEEP_STIMULUS_MILLIS);
        mUiAutomation.executeShellCommand("input keyevent 26");

        String flushResult =
                readFromPfd(mUiAutomation.executeShellCommand("cmd anomaly_detector flush"));
        assertThat(flushResult).isEqualTo("");

        String eventLine;
        while ((eventLine = reader.readLine()) != null) {
            if (eventLine.contains("Atom received: ")) {
                break;
            }
        }
        assertThat(eventLine).contains("Atom received: ");

        reader.close();
    }

    @Test
    public void subscriptionCleanupViaShell() throws Exception {
        ParcelFileDescriptor pfd =
                mUiAutomation.executeShellCommand(
                        "cmd anomaly_detector atoms " + TAG_APP_BREADCRUMB);

        BufferedReader reader =
                new BufferedReader(
                        new InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(pfd)));

        String line = reader.readLine();
        assertThat(line).contains("Subscribed to atoms: [" + TAG_APP_BREADCRUMB + "]");
        reader.close();

        // Wait for cleanup to propagate (keep-alive ping should detect disconnect and exit)
        SystemClock.sleep(3000);

        // Check stats exactly once
        String stats =
                readFromPfd(
                        mUiAutomation.executeShellCommand("cmd anomaly_detector atoms --stats"));
        assertThat(stats).contains("No active statsd subscription.");
    }
}
