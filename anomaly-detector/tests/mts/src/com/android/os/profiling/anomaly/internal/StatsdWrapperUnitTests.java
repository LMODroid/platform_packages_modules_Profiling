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

import android.os.profiling.anomaly.beta.flags.Flags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.util.SparseArray;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RunWith(AndroidJUnit4.class)
public final class StatsdWrapperUnitTests {
    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    // Base64 payload from logs
    private static final String BASE64_PAYLOAD =
            "CoEB4jl+COoHEhxjb20uZ29vZ2xlLmFuZHJvaWQuYmx1ZXRvb3RoGPwMIMT6//8PKNjNBjCE5gE43McBQOCtA0"
                + "olbGliY29yZS51dGlsLk5hdGl2ZUFsbG9jYXRpb25SZWdpc3RyeVDLAli08AFgiwFojOoFcP+SMnj"
                + "/y9gBgAGAgIBgEJPYpMbEBwoZUhcKBQjoBxIAEAEaByphbGFybSogASjnBxC//ZWC2gcKLFIqCgUI"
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

    private StatsdWrapper.SubscriptionInfo mConfig;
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
        StatsdWrapper.resetForTesting();
        StatsdWrapper.setSkipNativeForTesting(true);
        mCallback = new TestCallback();

        Map<String, Map<Integer, String>> schemas = new HashMap<>();
        Map<Integer, String> subMsg10 = new HashMap<>();
        subMsg10.put(1, "AttributionNode");
        schemas.put("Atom10", subMsg10);

        Map<Integer, Set<StatsdWrapper.StatsdCallback>> callbacks = new HashMap<>();
        callbacks.computeIfAbsent(10, k -> new HashSet<>()).add(mCallback);
        callbacks.computeIfAbsent(924, k -> new HashSet<>()).add(mCallback);
        mConfig = new StatsdWrapper.SubscriptionInfo(schemas, callbacks);

        StatsdWrapper.updateSubscription(mConfig);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void onSubscriptionDataParsing() {
        byte[] payload = Base64.getDecoder().decode(BASE64_PAYLOAD);
        StatsdWrapper.onSubscriptionDataStatic(mConfig.getSubscriptionId(), 1, payload, 0);

        List<SparseArray<Object>> entries = mCallback.mEvaluatedEntries;
        boolean foundA10 = false;
        boolean foundA924 = false;

        for (SparseArray<Object> entry : entries) {
            if (entry.indexOfKey(10) >= 0) {
                SparseArray<Object> atomData = (SparseArray<Object>) entry.get(10);
                if (atomData.indexOfKey(2) >= 0 || atomData.indexOfKey(3) >= 0) {
                    foundA10 = true;
                }
            }
            if (entry.indexOfKey(924) >= 0) {
                SparseArray<Object> atomData = (SparseArray<Object>) entry.get(924);
                if (atomData.indexOfKey(1) >= 0 || atomData.indexOfKey(2) >= 0) {
                    foundA924 = true;
                }
            }
        }

        assertThat(foundA10).isTrue();
        assertThat(foundA924).isTrue();
    }

    @Test
    public void addAtom_and_removeHandler() {
        TestCallback callback = new TestCallback();
        Map<Integer, Set<StatsdWrapper.StatsdCallback>> callbacks = new HashMap<>();
        callbacks.computeIfAbsent(100, k -> new HashSet<>()).add(callback);
        StatsdWrapper.SubscriptionInfo config = new StatsdWrapper.SubscriptionInfo(callbacks);
        StatsdWrapper.updateSubscription(config);

        StatsdWrapper.updateSubscription(null);

        StatsdWrapper.onSubscriptionDataStatic(
                config.getSubscriptionId(), 1, Base64.getDecoder().decode(BASE64_PAYLOAD), 0);
        assertThat(callback.mEvaluatedEntries).isEmpty();
    }

    @Test
    public void updateSubscription_emptyTags_doesNotCrash() {
        StatsdWrapper.updateSubscription(null);
    }

    @Test
    public void flushCachedDataAndSubscriptions_doesNotCrash() {
        StatsdWrapper.flushCachedDataAndSubscriptions();
    }

    @Test
    public void onSubscriptionData_emptyPayload_returnsEarly() {
        TestCallback callback = new TestCallback();
        Map<Integer, Set<StatsdWrapper.StatsdCallback>> callbacks = new HashMap<>();
        callbacks.computeIfAbsent(10, k -> new HashSet<>()).add(callback);
        StatsdWrapper.SubscriptionInfo config = new StatsdWrapper.SubscriptionInfo(callbacks);
        StatsdWrapper.updateSubscription(config);

        StatsdWrapper.onSubscriptionDataStatic(config.getSubscriptionId(), 1, new byte[0], 0);
        StatsdWrapper.onSubscriptionDataStatic(config.getSubscriptionId(), 1, null, 0);

        assertThat(callback.mEvaluatedEntries).isEmpty();
    }

    @Test
    public void addMessage_doesNotCrash() {
        ProtoExtractor extractor = new ProtoExtractor();
        Map<Integer, String> subMessages = new HashMap<>();
        subMessages.put(1, "SubMsg");
        extractor.addMessage("RootMsg", subMessages);
    }

    @Test
    public void onSubscriptionDataStatic_noActiveDetector_doesNotCrash() {
        StatsdWrapper.onSubscriptionDataStatic(999, 1, new byte[0], 0);
    }

    @Test
    public void init_statsdDisabled_skipsNativeInit() {
        StatsdWrapper.resetForTesting();
        mSetFlagsRule.disableFlags(Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE);
        StatsdWrapper.updateSubscription(mConfig);
        assertThat(StatsdWrapper.sLoaded).isFalse();
    }

    @Test
    public void dump_returnsCounters() {
        byte[] payload = Base64.getDecoder().decode(BASE64_PAYLOAD);
        StatsdWrapper.onSubscriptionDataStatic(mConfig.getSubscriptionId(), 1, payload, 0);

        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        StatsdWrapper.dump(pw);
        String dump = sw.toString();

        assertThat(dump).contains("Statsd active subscription:");
        assertThat(dump).contains("Packets received: 1");
        assertThat(dump).contains("Bytes received: ");
        assertThat(dump).contains("Callbacks invoked: ");
    }

    @Test
    public void onSubscriptionData_malformedPayload_doesNotCrash() {
        byte[] malformed = new byte[] {0x08, 0x01, 0x12, 0x02, 0x00}; // Invalid proto
        StatsdWrapper.onSubscriptionDataStatic(mConfig.getSubscriptionId(), 1, malformed, 0);
    }

    @Test
    public void updateSubscription_flagDisabled_removesSubscription() {
        assertThat(StatsdWrapper.getActiveConfigForTesting()).isNotNull();
        mSetFlagsRule.disableFlags(Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE);
        StatsdWrapper.updateSubscription(mConfig);
        assertThat(StatsdWrapper.getActiveConfigForTesting()).isNull();
    }

    @Test
    public void updateSubscription_newConfig_removesPreviousSubscription() {
        // First subscription
        TestCallback callback1 = new TestCallback();
        Map<Integer, Set<StatsdWrapper.StatsdCallback>> callbacks1 = new HashMap<>();
        callbacks1.computeIfAbsent(10, k -> new HashSet<>()).add(callback1);
        StatsdWrapper.SubscriptionInfo config1 = new StatsdWrapper.SubscriptionInfo(callbacks1);
        StatsdWrapper.updateSubscription(config1);
        int subId1 = config1.getSubscriptionId();
        assertThat(StatsdWrapper.getActiveConfigForTesting()).isEqualTo(config1);

        // Second subscription
        TestCallback callback2 = new TestCallback();
        Map<Integer, Set<StatsdWrapper.StatsdCallback>> callbacks2 = new HashMap<>();
        callbacks2.computeIfAbsent(20, k -> new HashSet<>()).add(callback2);
        StatsdWrapper.SubscriptionInfo config2 = new StatsdWrapper.SubscriptionInfo(callbacks2);
        StatsdWrapper.updateSubscription(config2);
        int subId2 = config2.getSubscriptionId();

        // Verify second is active, and it is different from first
        assertThat(StatsdWrapper.getActiveConfigForTesting()).isEqualTo(config2);
        assertThat(subId1).isNotEqualTo(subId2);

        // Verify that data sent to first subscription ID is NOT delivered anymore
        byte[] payload = Base64.getDecoder().decode(BASE64_PAYLOAD); // contains atom 10
        StatsdWrapper.onSubscriptionDataStatic(subId1, 1, payload, 0);
        assertThat(callback1.mEvaluatedEntries).isEmpty();
    }

    @Test
    public void onSubscriptionData_invalidLimit_doesNotCrash() {
        // Construct a payload where a length-delimited field claims to have a length
        // that exceeds the payload size.
        byte[] invalidLimit =
                new byte[] {
                    0x0a, 0x10, // Tag 1 (length delimited), claimed length 16 (0x10)
                    0x08, 0x01 // Tag 1 (varint), value 1. Only 2 bytes of data follow.
                };
        StatsdWrapper.onSubscriptionDataStatic(mConfig.getSubscriptionId(), 1, invalidLimit, 0);
    }

    /** Cleans up static state after tests. */
    @After
    public void tearDown() {
        StatsdWrapper.resetForTesting();
    }
}
