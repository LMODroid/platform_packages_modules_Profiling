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

package com.android.os.profiling.anomaly.detector;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.ProfilingManager;
import android.os.profiling.anomaly.Rule;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.attribute.ProfilingParamsAttribute;
import com.android.os.profiling.anomaly.attribute.RateLimitSignatureAttribute;
import com.android.os.profiling.anomaly.attribute.SummaryAttribute;
import com.android.os.profiling.anomaly.attribute.UidAttribute;
import com.android.os.profiling.anomaly.collector.FlexibleConfig;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.statsd.StatsdAtomCollector;
import com.android.os.profiling.anomaly.core.AnomalyReport;
import com.android.os.profiling.anomaly.engine.EvaluationContext;
import com.android.os.profiling.anomaly.engine.EvaluationNode;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Unit tests for {@link FlexibleReportGenerator}. */
@RunWith(AndroidJUnit4.class)
public final class FlexibleReportGeneratorTest {

    private static final long TEST_RULE_ID = 12345L;
    private static final String TEST_RULE_NAME = "TestFlexibleRule";
    private static final int TEST_UID = 10042;
    private static final long TEST_TIMESTAMP = 5000L;
    private static final byte[] DUMMY_CONFIG =
            "{\"sources\":[],\"logic\":{\"node_type\":1}}".getBytes(StandardCharsets.UTF_8);

    private EvaluationNode mMockEvaluationRoot;
    private EvaluationContext mMockContext;
    private FlexibleData mTriggerData;

    @Before
    public void setUp() {
        mMockEvaluationRoot = mock(EvaluationNode.class);
        mMockContext = mock(EvaluationContext.class);
        mTriggerData = new FlexibleData(TEST_TIMESTAMP, TEST_UID, new Bundle());
    }

    private Rule createRule(List<Integer> actions) {
        Rule.Builder builder =
                new Rule.Builder()
                        .setRuleId(TEST_RULE_ID)
                        .setName(TEST_RULE_NAME)
                        .setConditionType(Rule.CONDITION_TYPE_FLEXIBLE_RULE)
                        .setConfig(DUMMY_CONFIG);
        if (actions != null) {
            for (int action : actions) {
                builder.addAnomalyAction(action);
            }
        }
        return builder.build();
    }

    private RuleState createRuleState(Rule rule, PersistableBundle reportingConfig) {
        return createRuleState(rule, reportingConfig, Map.of());
    }

    private RuleState createRuleState(
            Rule rule,
            PersistableBundle reportingConfig,
            Map<String, SignalCollector<FlexibleConfig, FlexibleData>> collectors) {
        return new RuleState(
                rule,
                mMockEvaluationRoot,
                Map.of(),
                Map.of(),
                collectors,
                reportingConfig);
    }

    @Test
    public void generate_basicAttributes_includesUidAndDefaultSummary() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_LOG));
        RuleState state = createRuleState(rule, null);

        AnomalyReport report = FlexibleReportGenerator.generate(state, mTriggerData, mMockContext);

        assertThat(report).isNotNull();
        assertThat(report.get(UidAttribute.class)).isNotNull();
        assertThat(report.get(UidAttribute.class).uid()).isEqualTo(TEST_UID);

        assertThat(report.get(SummaryAttribute.class)).isNotNull();
        assertThat(report.get(SummaryAttribute.class).summary())
                .isEqualTo(
                        "Flexible rule anomaly detected for rule '"
                                + TEST_RULE_NAME
                                + "' (ID: "
                                + TEST_RULE_ID
                                + ")");

        assertThat(report.get(RateLimitSignatureAttribute.class)).isNull();
        assertThat(report.get(ProfilingParamsAttribute.class)).isNull();
    }

    @Test
    public void generate_withSummaryTemplate_interpolatesSummary() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_LOG));
        PersistableBundle reportingConfig = new PersistableBundle();
        reportingConfig.putString(
                Rule.REPORT_KEY_SUMMARY_TEMPLATE,
                "Process {proc} exceeded threshold");
        RuleState state = createRuleState(rule, reportingConfig);

        when(mMockContext.interpolate("Process {proc} exceeded threshold"))
                .thenReturn("Process com.android.test exceeded threshold");

        AnomalyReport report = FlexibleReportGenerator.generate(state, mTriggerData, mMockContext);

        assertThat(report.get(SummaryAttribute.class)).isNotNull();
        assertThat(report.get(SummaryAttribute.class).summary())
                .isEqualTo("Process com.android.test exceeded threshold");
    }

    @Test
    public void generate_withBlankSummaryTemplate_fallsBackToDefaultSummary() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_LOG));
        PersistableBundle reportingConfig = new PersistableBundle();
        reportingConfig.putString(Rule.REPORT_KEY_SUMMARY_TEMPLATE, "   ");
        RuleState state = createRuleState(rule, reportingConfig);

        when(mMockContext.interpolate("   ")).thenReturn("   ");

        AnomalyReport report = FlexibleReportGenerator.generate(state, mTriggerData, mMockContext);

        assertThat(report.get(SummaryAttribute.class).summary())
                .contains("Flexible rule anomaly detected for rule '" + TEST_RULE_NAME + "'");
    }

    @Test
    public void generate_withSignatureFields_addsRateLimitSignatureAttribute() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_LOG));
        PersistableBundle reportingConfig = new PersistableBundle();
        reportingConfig.putStringArray(
                Rule.REPORT_KEY_SIGNATURE_FIELDS,
                new String[] {"source.f1", "source.f2", "source.null_field"});
        RuleState state = createRuleState(rule, reportingConfig);

        when(mMockContext.resolvePath("source.f1")).thenReturn(TEST_UID);
        when(mMockContext.resolvePath("source.f2")).thenReturn("com.android.test");
        when(mMockContext.resolvePath("source.null_field")).thenReturn(null);

        AnomalyReport report = FlexibleReportGenerator.generate(state, mTriggerData, mMockContext);

        RateLimitSignatureAttribute sigAttr = report.get(RateLimitSignatureAttribute.class);
        assertThat(sigAttr).isNotNull();
        assertThat(sigAttr.signature())
                .containsExactly(
                        "source.f1",
                        String.valueOf(TEST_UID),
                        "source.f2",
                        "com.android.test");
    }

    @Test
    public void generate_withByteArraySignatureField_decodesAsUtf8String() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_LOG));
        PersistableBundle reportingConfig = new PersistableBundle();
        reportingConfig.putStringArray(
                Rule.REPORT_KEY_SIGNATURE_FIELDS, new String[] {"source.f5"});
        RuleState state = createRuleState(rule, reportingConfig);

        when(mMockContext.resolvePath("source.f5"))
                .thenReturn("android.graphics.Bitmap".getBytes(StandardCharsets.UTF_8));

        AnomalyReport report = FlexibleReportGenerator.generate(state, mTriggerData, mMockContext);

        RateLimitSignatureAttribute sigAttr = report.get(RateLimitSignatureAttribute.class);
        assertThat(sigAttr).isNotNull();
        assertThat(sigAttr.signature()).containsExactly("source.f5", "android.graphics.Bitmap");
    }

    @Test
    public void generate_withEmptySignatureFields_noRateLimitSignatureAttribute() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_LOG));
        PersistableBundle reportingConfig = new PersistableBundle();
        reportingConfig.putStringArray(Rule.REPORT_KEY_SIGNATURE_FIELDS, new String[0]);
        RuleState state = createRuleState(rule, reportingConfig);

        AnomalyReport report = FlexibleReportGenerator.generate(state, mTriggerData, mMockContext);

        assertThat(report.get(RateLimitSignatureAttribute.class)).isNull();
    }

    @Test
    public void generate_collectProfile_noReportingConfig_fallsBackToDefaults() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_COLLECT_PROFILE));
        RuleState state = createRuleState(rule, null);

        AnomalyReport report = FlexibleReportGenerator.generate(state, mTriggerData, mMockContext);

        ProfilingParamsAttribute params = report.get(ProfilingParamsAttribute.class);
        assertThat(params).isNotNull();
        assertThat(params.maxSessionDurationMs()).isEqualTo(Rule.DEFAULT_PROFILING_DURATION_MS);
        assertThat(params.profilingType()).isEqualTo(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE);
        assertThat(params.sessionParams().isEmpty()).isTrue();
        assertThat(params.fromStatsdCollector()).isFalse();
    }

    @Test
    public void generate_collectProfile_withStatsdCollector_setsFromStatsdCollectorTrue() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_COLLECT_PROFILE));

        StatsdAtomCollector statsdCollector = mock(StatsdAtomCollector.class);
        RuleState state = createRuleState(rule, null, Map.of("alias_statsd", statsdCollector));

        AnomalyReport report = FlexibleReportGenerator.generate(state, mTriggerData, mMockContext);

        ProfilingParamsAttribute params = report.get(ProfilingParamsAttribute.class);
        assertThat(params).isNotNull();
        assertThat(params.fromStatsdCollector()).isTrue();
    }

    @Test
    public void generate_collectProfile_withNonStatsdCollector_setsFromStatsdCollectorFalse() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_COLLECT_PROFILE));

        @SuppressWarnings("unchecked")
        SignalCollector<FlexibleConfig, FlexibleData> nonStatsdCollector =
                mock(SignalCollector.class);
        RuleState state =
                createRuleState(rule, null, Map.of("alias_test", nonStatsdCollector));

        AnomalyReport report = FlexibleReportGenerator.generate(state, mTriggerData, mMockContext);

        ProfilingParamsAttribute params = report.get(ProfilingParamsAttribute.class);
        assertThat(params).isNotNull();
        assertThat(params.fromStatsdCollector()).isFalse();
    }

    @Test
    public void generate_collectProfile_populatesDurationFromConfig() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_COLLECT_PROFILE));

        PersistableBundle config = new PersistableBundle();
        config.putLong(Rule.REPORT_KEY_PROFILING_DURATION_MILLIS, 30_000L);
        AnomalyReport report =
                FlexibleReportGenerator.generate(
                        createRuleState(rule, config), mTriggerData, mMockContext);
        assertThat(report.get(ProfilingParamsAttribute.class).maxSessionDurationMs())
                .isEqualTo(30_000L);
    }

    @Test
    public void generate_collectProfile_populatesProfilingTypeFromConfig() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_COLLECT_PROFILE));

        PersistableBundle config = new PersistableBundle();
        config.putInt(
                Rule.REPORT_KEY_PROFILING_TYPE, ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP);
        assertThat(
                FlexibleReportGenerator.generate(
                                createRuleState(rule, config), mTriggerData, mMockContext)
                        .get(ProfilingParamsAttribute.class)
                        .profilingType())
                .isEqualTo(ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP);
    }

    @Test
    public void generate_collectProfile_populatesSessionParams() {
        Rule rule = createRule(List.of(Rule.ACTION_TYPE_COLLECT_PROFILE));

        PersistableBundle paramsBundle = new PersistableBundle();
        paramsBundle.putBoolean(ProfilingManager.KEY_COLLECT_STACK_SAMPLING, true);
        paramsBundle.putBoolean(ProfilingManager.KEY_SAMPLE_BINDER_ONLY, false);
        paramsBundle.putInt(ProfilingManager.KEY_FREQUENCY_HZ, 100);
        paramsBundle.putLong(ProfilingManager.KEY_DURATION_MS, 5000L);
        paramsBundle.putLong(ProfilingManager.KEY_SAMPLING_INTERVAL_BYTES, 4096L);
        paramsBundle.putBoolean(ProfilingManager.KEY_TRACK_JAVA_ALLOCATIONS, true);
        paramsBundle.putInt(ProfilingManager.KEY_SIZE_KB, 1024);
        paramsBundle.putInt(ProfilingManager.KEY_BUFFER_FILL_POLICY, 2);
        paramsBundle.putString("custom_string_key", "custom_val");
        paramsBundle.putDouble("custom_double_key", 3.14);

        PersistableBundle reportingConfig = new PersistableBundle();
        reportingConfig.putPersistableBundle(Rule.REPORT_KEY_PROFILING_PARAMS, paramsBundle);

        AnomalyReport report =
                FlexibleReportGenerator.generate(
                        createRuleState(rule, reportingConfig), mTriggerData, mMockContext);

        ProfilingParamsAttribute profilingParamsAttr = report.get(ProfilingParamsAttribute.class);
        assertThat(profilingParamsAttr).isNotNull();

        Bundle sessionParams = profilingParamsAttr.sessionParams();
        assertThat(sessionParams.getBoolean(ProfilingManager.KEY_COLLECT_STACK_SAMPLING))
                .isTrue();
        assertThat(sessionParams.getBoolean(ProfilingManager.KEY_SAMPLE_BINDER_ONLY))
                .isFalse();
        assertThat(sessionParams.getInt(ProfilingManager.KEY_FREQUENCY_HZ)).isEqualTo(100);
        assertThat(sessionParams.getLong(ProfilingManager.KEY_DURATION_MS)).isEqualTo(5000L);
        assertThat(sessionParams.getLong(ProfilingManager.KEY_SAMPLING_INTERVAL_BYTES))
                .isEqualTo(4096L);
        assertThat(sessionParams.getBoolean(ProfilingManager.KEY_TRACK_JAVA_ALLOCATIONS))
                .isTrue();
        assertThat(sessionParams.getInt(ProfilingManager.KEY_SIZE_KB)).isEqualTo(1024);
        assertThat(sessionParams.getInt(ProfilingManager.KEY_BUFFER_FILL_POLICY)).isEqualTo(2);
        assertThat(sessionParams.getString("custom_string_key")).isEqualTo("custom_val");
        assertThat(sessionParams.getDouble("custom_double_key")).isEqualTo(3.14);
    }
}
