/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.os.profiling.anomaly;

import static java.nio.charset.StandardCharsets.UTF_8;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.os.Bundle;
import android.os.profiling.anomaly.Rule;
import android.os.profiling.anomaly.RuleParcel;
import android.os.profiling.anomaly.beta.flags.Flags;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.modules.utils.build.SdkLevel;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.SignalCollectorConfig;
import com.android.os.profiling.anomaly.collector.SignalCollectorData;
import com.android.os.profiling.anomaly.collector.statsd.StatsdAtomCollector;
import com.android.os.profiling.anomaly.collector.statsd.StatsdAtomConfig;
import com.android.os.profiling.anomaly.core.AstNode;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Collections;

/**
 * Tests for {@link AnomalyDetectorService}.
 *
 * <p>Verifies the behavior of the signal collector registration within the {@link
 * AnomalyDetectorService}, including the handling of invalid arguments and duplicate registrations.
 * This test class instantiates the service directly and requires platform-level visibility to
 * access its local manager.
 */
@RunWith(AndroidJUnit4.class)
public final class AnomalyDetectorServiceTests {
    @org.junit.Rule public MockitoRule mMockitoRule = MockitoJUnit.rule();

    @org.junit.Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Mock private SignalCollector<TestConfig, TestData> mTestCollector;
    @Mock private SignalCollector<TestConfig, TestData> mAnotherTestCollector;

    private static final String DATA_SOURCE_STATSD = "statsd_source";
    private static final String RULE_NAME_SERVICE_ATOM = "service_atom_rule";
    private static final String NODE_TYPE_ROOT = "ROOT";

    private Context mContext;
    private AnomalyDetectorService mService;
    private AnomalyDetectorManagerLocal mLocalManager;

    // Stub classes for strong typing in tests
    private static class TestConfig implements SignalCollectorConfig {}

    private static class TestData implements SignalCollectorData {}

    private static class AnotherConfig implements SignalCollectorConfig {}

    private static class AnotherData implements SignalCollectorData {}

    @Before
    public void setUp() {
        assumeTrue(SdkLevel.isAtLeastC());
        mContext = ApplicationProvider.getApplicationContext();
        mService = new AnomalyDetectorService(mContext);
        mLocalManager = mService.mLocalManager;
    }

    @Test
    public void registerSignalCollector_duplicate_throwsException() {
        registerCollector(TestConfig.class, TestData.class, mTestCollector);
        // Try to register another collector with the same config type, which should fail.
        assertThrows(
                IllegalArgumentException.class,
                () -> registerCollector(TestConfig.class, TestData.class, mAnotherTestCollector));
    }

    @Test
    public void registerSignalCollector_nullArgs_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> registerCollector(/* configType= */ null, TestData.class, mTestCollector));
        assertThrows(
                NullPointerException.class,
                () -> registerCollector(TestConfig.class, /* dataType= */ null, mTestCollector));
        assertThrows(
                NullPointerException.class,
                () -> registerCollector(TestConfig.class, TestData.class, /* collector= */ null));
    }

    @Test
    public void unregisterSignalCollector_removesCollector() {
        registerCollector(TestConfig.class, TestData.class, mTestCollector);
        // Unregister the collector.
        mLocalManager.unregisterSignalCollector(TestConfig.class, TestData.class);
        // Try to register again, it should not throw.
        registerCollector(TestConfig.class, TestData.class, mAnotherTestCollector);
    }

    @Test
    public void unregisterSignalCollector_withDifferentDataType_doesNotRemoveCollector() {
        registerCollector(TestConfig.class, TestData.class, mTestCollector);

        // Attempt to unregister with a different data type. This should not affect the
        // originally registered collector.
        mLocalManager.unregisterSignalCollector(TestConfig.class, AnotherData.class);

        // Verify that the original collector is still registered by trying to register a new
        // collector with the same types, which should fail.
        assertThrows(
                "A collector with the same config and data type should still be registered.",
                IllegalArgumentException.class,
                () -> registerCollector(TestConfig.class, TestData.class, mAnotherTestCollector));
    }

    @Test
    public void unregisterSignalCollector_withDifferentConfigType_doesNotRemoveCollector() {
        registerCollector(TestConfig.class, TestData.class, mTestCollector);

        // Attempt to unregister with a different config type. This should not affect the
        // originally registered collector.
        mLocalManager.unregisterSignalCollector(AnotherConfig.class, TestData.class);

        // Verify that the original collector is still registered by trying to register a new
        // collector with the same types, which should fail.
        assertThrows(
                "A collector with the same config and data type should still be registered.",
                IllegalArgumentException.class,
                () -> registerCollector(TestConfig.class, TestData.class, mAnotherTestCollector));
    }

    @Test
    public void unregisterSignalCollector_notFound_doesNotThrow() {
        // Unregistering a non-existent collector should not throw an exception.
        mLocalManager.unregisterSignalCollector(TestConfig.class, TestData.class);
    }

    @Test
    public void unregisterSignalCollector_nullArgs_throwsException() {
        assertThrows(
                NullPointerException.class,
                () ->
                        mLocalManager.unregisterSignalCollector(
                                /* configType= */ null, TestData.class));
        assertThrows(
                NullPointerException.class,
                () ->
                        mLocalManager.unregisterSignalCollector(
                                TestConfig.class, /* dataType= */ null));
    }

    private Bundle createBinderSpamBundle() {
        Bundle bundle = new Bundle();
        bundle.putString(
                Rule.BUNDLE_KEY_CONDITION_BINDER_SPAM_INTERFACE_NAME,
                "android.app.IActivityManager");
        bundle.putString(Rule.BUNDLE_KEY_CONDITION_BINDER_SPAM_METHOD_NAME, "startService");
        bundle.putInt(Rule.BUNDLE_KEY_CONDITION_BINDER_SPAM_CALL_LIMIT, 100);
        bundle.putLong(Rule.BUNDLE_KEY_CONDITION_BINDER_SPAM_BINDER_CALL_INTERVAL_MILLIS, 60000L);
        return bundle;
    }

    @Test
    public void dumpsys_succeeds() {
        Bundle bundle = createBinderSpamBundle();
        bundle.putString(
                Rule.BUNDLE_KEY_CONDITION_BINDER_SPAM_INTERFACE_NAME,
                "android.app.IActivityManager");
        Rule rule =
                new Rule.Builder()
                        .setName("test_dumpsys")
                        .setConditionType(Rule.CONDITION_TYPE_BINDER_SPAM)
                        .setRuleCondition(bundle)
                        .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                        .build();
        mService.getController().setRules(Collections.singleton(rule));
        final StringWriter stringWriter = new StringWriter();
        final PrintWriter pw = new PrintWriter(stringWriter);

        assertEquals(1, mService.getController().getRules().size());

        // The dump method checks DUMP permissions - which the test dosn't have.
        mService.mBinderService.dump(pw, new String[0]);
        pw.flush();
        final String dumpOutput = stringWriter.toString();

        assertFalse(dumpOutput.isEmpty());
        assertTrue(dumpOutput.contains("test_dumpsys"));
        assertTrue(dumpOutput.contains("android.app.IActivityManager"));
    }

    @Test
    public void dumpsys_flexibleRule_succeeds() {
        Rule rule =
                new Rule.Builder()
                        .setName("test_flex_dumpsys")
                        .setRuleId(12345L)
                        .setConditionType(Rule.CONDITION_TYPE_FLEXIBLE_RULE)
                        .setConfig("{\"test_key\":\"test_val\"}".getBytes(UTF_8))
                        .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                        .build();
        mService.getController().setRules(Collections.singleton(rule));
        final StringWriter stringWriter = new StringWriter();
        final PrintWriter pw = new PrintWriter(stringWriter);

        assertEquals(1, mService.getController().getRules().size());

        mService.mBinderService.dump(pw, new String[0]);
        pw.flush();
        final String dumpOutput = stringWriter.toString();

        assertFalse(dumpOutput.isEmpty());
        assertTrue(dumpOutput.contains("test_flex_dumpsys"));
        assertTrue(dumpOutput.contains("ruleId=12345"));
        assertTrue(dumpOutput.contains("{\"test_key\":\"test_val\"}"));
    }

    @Test
    public void setRules_flexibleRule_succeeds() {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity();
        try {
            JSONObject root = new JSONObject();
            root.put("sources", new JSONArray());
            JSONObject ast = new JSONObject();
            ast.put("node_type", AstNode.NODE_TYPE_AND);
            root.put("logic", ast);

            RuleParcel ruleParcel = new RuleParcel();
            ruleParcel.name = "flex_rule";
            ruleParcel.conditionType = Rule.CONDITION_TYPE_FLEXIBLE_RULE;
            ruleParcel.config = root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            ruleParcel.anomalyActions = new int[] {Rule.ACTION_TYPE_LOG};

            mService.mBinderService.setRules(Collections.singletonList(ruleParcel));
            assertTrue(mService.getController().getRules().size() == 1);
            Rule storedRule = mService.getController().getRules().iterator().next();
            assertTrue(Rule.CONDITION_TYPE_FLEXIBLE_RULE.equals(storedRule.getConditionType()));
            assertTrue(storedRule.getConfig() != null);
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    public void setRules_flexibleRuleWithStatsdDataSource_succeeds() {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity();
        try {
            JSONObject root = new JSONObject();
            JSONArray sources = new JSONArray();
            JSONObject ds = new JSONObject();
            ds.put("alias", DATA_SOURCE_STATSD);
            ds.put("collector", StatsdAtomCollector.COLLECTOR_NAME);
            ds.put("is_trigger", true);

            JSONObject params = new JSONObject();
            params.put(StatsdAtomConfig.KEY_ATOM_IDS, new JSONArray().put(10001));
            ds.put("config", params);
            sources.put(ds);

            root.put("sources", sources);

            JSONObject ast = new JSONObject();
            ast.put("node_type", AstNode.NODE_TYPE_AND);
            root.put("logic", ast);

            RuleParcel ruleParcel = new RuleParcel();
            ruleParcel.name = RULE_NAME_SERVICE_ATOM;
            ruleParcel.conditionType = Rule.CONDITION_TYPE_FLEXIBLE_RULE;
            ruleParcel.config = root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            ruleParcel.anomalyActions = new int[] {Rule.ACTION_TYPE_LOG};

            mService.mBinderService.setRules(Collections.singletonList(ruleParcel));
            assertTrue(mService.getController().getRules().size() == 1);

            Rule storedRule = mService.getController().getRules().iterator().next();
            assertTrue(Rule.CONDITION_TYPE_FLEXIBLE_RULE.equals(storedRule.getConditionType()));
            assertTrue(storedRule.getConfig() != null);
            com.android.os.profiling.anomaly.detector.FlexibleRuleParser.ParsedRuleConfig parsed =
                    com.android.os.profiling.anomaly.detector.FlexibleRuleParser.parseConfig(
                            storedRule.getConfig());
            assertTrue(parsed.dataSources.size() == 1);
            com.android.os.profiling.anomaly.core.RuleDataSource storedDs =
                    parsed.dataSources.iterator().next();
            assertTrue(
                    com.android.os.profiling.anomaly.collector.statsd.StatsdAtomCollector
                            .COLLECTOR_NAME
                            .equals(storedDs.getCollectorName()));
            assertTrue(
                    storedDs.getConfigParams()
                                    .getIntArray(
                                            com.android.os.profiling.anomaly.collector.statsd
                                                    .StatsdAtomConfig.KEY_ATOM_IDS)[0]
                            == 10001);
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    /**
     * Helper method to register a collector using the local manager interface, which is exposed for
     * testing. This mimics how other system services would register collectors.
     */
    private <T extends SignalCollectorConfig, U extends SignalCollectorData> void registerCollector(
            Class<T> configType, Class<U> dataType, SignalCollector<T, U> collector) {
        mLocalManager.registerSignalCollector(configType, dataType, collector);
    }

    @Test
    @EnableFlags(Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public void testFlexibleRuleDetectorFactory_flagEnabled_registered() {
        assertNotNull(
                mService.getController()
                        .getAnomalyDetectorRegistry()
                        .getFactory(Rule.CONDITION_TYPE_FLEXIBLE_RULE));
    }

    @Test
    @DisableFlags(Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public void testFlexibleRuleDetectorFactory_flagDisabled_notRegistered() {
        assertNull(
                mService.getController()
                        .getAnomalyDetectorRegistry()
                        .getFactory(Rule.CONDITION_TYPE_FLEXIBLE_RULE));
    }
}
