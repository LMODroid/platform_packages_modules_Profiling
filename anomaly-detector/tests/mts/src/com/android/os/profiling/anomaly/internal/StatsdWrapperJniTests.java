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

import static com.google.common.truth.Truth.assertThat;

import android.os.Bundle;
import android.os.profiling.anomaly.beta.flags.Flags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.util.SparseArray;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RunWith(AndroidJUnit4.class)
public final class StatsdWrapperJniTests {

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private static final String BASE64_PAYLOAD =
            "CoEB4jl+COoHEhxjb20uZ29vZ2xlLmFuZHJvaWQuYmx1ZXRvb3RoGPwMIMT6//8PKNjNBjCE5gE43McBQOCtA0"
                + "olbGliY29yZS51dGlsLk5hdGl2ZUFsbG9jYXRpb25SZWdpc3RyeVDLAli08AFgiwFojOoFcP+SMnj"
                + "/y9gBgAGAgIBgEJPYpMbEBwoZUhcKBQjoBxIAEAEaByphbGFybSogASjnBxC/wZWC2gcKLFIqCgUI"
                + "oU8SAAoRCOgHEgxKb2JTY2hlZHVsZXIQARoHKmFsYXJtKiABKOcHENqqnYLaBwoZUhcKBQjoBxIAEA"
                + "EaByphbGFybSogACjnBxDj08GC2gcKLFIqCgUIoU8SAAoRCOgHEgxKb2JTY2hlZHVsZXIQARoHKmFs"
                + "YXJtKiAAKOcHEPmkwoLaBwqFAeI5gQEIsQgSIGNvbS5hbmRyb2lkLm5ldHdvcmtzdGFjay5wcm9jZX"
                + "NzGPkLIOD5//8PKOymBjDg2QE4qK0BQIiHA0olbGliY29yZS51dGlsLk5hdGl2ZUFsbG9jYXRpb25S"
                + "ZWdpc3RyeVDMAliW8QFgZWiw4QRwj8gteL+gvgGAAYCAgGAQ0LrQxO4HChlSFwoFCOgHEgAQARoHKm"
                + "FsYXJtKiABKOcHENyyw7X0BwosUioKBQihTxIAChEI6AcSDEpvYlNjaGVkdWxlchABGgcqYWxhcm0q"
                + "IAEo5wcQ1+bGtfQHChlSFwoFCOgHEgAQARoHKmFsYXJtKiAAKOcHELbI57X0BwosUioKBQihTxIACh"
                + "EI6AcSDEpvYlNjaGVkdWxlchABGgcqYWxhcm0qIAAo5wcQuYHqtfQHCpkB4jmVAQjpBxIRY29tLmFu"
                + "ZHJvaWQucGhvbmUYwQwg4Pn//w8o4KoHMMiAAjiIrQFA0K0DSiVsaWJjb3JlLnV0aWwuTmF0aXZlQW"
                + "xsb2NhdGlvblJlZ2lzdHJ5ShdhbmRyb2lkLmdyYXBoaWNzLkJpdG1hcFDOAlABWNryAVhiYLEDYAFo"
                + "0OEPaIA5cOWITHiVo8ACgAGAgIBgEPuzwq+FCA==";

    private TestCallback mCallback;

    private static final class TestCallback implements StatsdWrapper.StatsdCallback {
        final List<SparseArray<Object>> mEvaluatedEntries = new ArrayList<>();

        @Override
        public void onAtom(int id, SparseArray<Object> entry) {
            mEvaluatedEntries.add(entry);
        }
    }

    @Before
    public void setUp() {

        mSetFlagsRule.enableFlags(Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE);

        // Instruct StatsdWrapper to load the packaged JNI test helper directly!
        StatsdWrapper.resetForTesting();
        StatsdWrapper.setJniLibraryNameForTesting("anomaly_detector_service_jni_test");
        StatsdWrapper.loadNativeForTesting();

        StatsdWrapper.setSkipNativeForTesting(true);
        mCallback = new TestCallback();
    }

    @After
    public void tearDown() {
        StatsdWrapper.resetForTesting();
    }

    @Test
    public void injectTestData_endToEndJni() {
        Assume.assumeTrue(StatsdWrapper.isJniLoadedForTesting());

        Map<String, Map<Integer, String>> schemas = new HashMap<>();
        Map<Integer, String> subMsg10 = new HashMap<>();
        subMsg10.put(1, "AttributionNode");
        schemas.put("Atom10", subMsg10);

        Map<Integer, Set<StatsdWrapper.StatsdCallback>> callbacks = new HashMap<>();
        callbacks.computeIfAbsent(10, k -> new HashSet<>()).add(mCallback);
        callbacks.computeIfAbsent(924, k -> new HashSet<>()).add(mCallback);
        StatsdWrapper.SubscriptionInfo config =
                new StatsdWrapper.SubscriptionInfo(schemas, callbacks);

        StatsdWrapper.updateSubscription(config);

        byte[] payload = Base64.getDecoder().decode(BASE64_PAYLOAD);
        StatsdWrapper.injectTestDataForTesting(payload, config.getSubscriptionId(), 1, 0);

        assertThat(mCallback.mEvaluatedEntries).isNotEmpty();

        StatsdWrapper.updateSubscription(null);
    }

    @Test
    public void injectTestData_performanceStressTest() {
        Assume.assumeTrue(StatsdWrapper.isJniLoadedForTesting());

        Map<String, Map<Integer, String>> schemas = new HashMap<>();
        Map<Integer, String> subMsg10 = new HashMap<>();
        subMsg10.put(1, "AttributionNode");
        schemas.put("Atom10", subMsg10);

        Map<Integer, Set<StatsdWrapper.StatsdCallback>> callbacks = new HashMap<>();
        callbacks.computeIfAbsent(10, k -> new HashSet<>()).add(mCallback);
        callbacks.computeIfAbsent(924, k -> new HashSet<>()).add(mCallback);
        StatsdWrapper.SubscriptionInfo config =
                new StatsdWrapper.SubscriptionInfo(schemas, callbacks);

        StatsdWrapper.updateSubscription(config);

        byte[] payload = Base64.getDecoder().decode(BASE64_PAYLOAD);

        int iterations = 1000;

        System.gc();
        Runtime runtime = Runtime.getRuntime();
        long memoryBefore = runtime.totalMemory() - runtime.freeMemory();

        long startTime = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            StatsdWrapper.injectTestDataForTesting(payload, config.getSubscriptionId(), 1, 0);
        }
        long endTime = System.nanoTime();

        System.gc();
        long memoryAfter = runtime.totalMemory() - runtime.freeMemory();

        long durationMs = (endTime - startTime) / 1_000_000;
        long avgTimeUs = ((endTime - startTime) / 1000) / iterations;
        long memoryDiffKb = (memoryAfter - memoryBefore) / 1024;

        System.out.println("StatsdWrapper JNI Performance & Memory Stress Test:");
        System.out.println("  Iterations: " + iterations);
        System.out.println("  Total Time: " + durationMs + " ms");
        System.out.println("  Average Time per iteration: " + avgTimeUs + " us");
        System.out.println("  Memory Delta: " + memoryDiffKb + " KB");

        // Report metrics to Tradefed/Instrumentation status bundles
        Bundle status = new Bundle();
        status.putLong("stress_test_total_duration_ms", durationMs);
        status.putLong("stress_test_avg_duration_us", avgTimeUs);
        status.putLong("stress_test_memory_delta_kb", memoryDiffKb);
        InstrumentationRegistry.getInstrumentation().sendStatus(0, status);

        // Verify that iterations matches exactly 11 atoms per injection
        assertThat(mCallback.mEvaluatedEntries).hasSize(iterations * 11);

        // Assert 2x baseline regression guard (baseline: ~420ms, threshold: 1200ms)
        assertThat(durationMs).isLessThan(1200L);

        StatsdWrapper.updateSubscription(null);
    }
}
