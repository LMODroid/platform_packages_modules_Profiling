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

import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.PARAM_KEY_QUERY_PARAMS;

import static com.android.dx.mockito.inline.extended.ExtendedMockito.verify;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.os.PersistableBundle;
import android.os.profiling.anomaly.Rule;
import android.util.StatsEvent;
import android.util.StatsEventTestUtils;
import android.util.StatsLog;

import androidx.test.runner.AndroidJUnit4;

import com.android.modules.utils.testing.ExtendedMockitoRule;
import com.android.os.AtomsProto;
import com.android.os.profiling.anomaly.attribute.RateLimitSignatureAttribute;
import com.android.os.profiling.anomaly.attribute.SummaryAttribute;
import com.android.os.profiling.anomaly.attribute.UidAttribute;
import com.android.os.profiling.anomaly.collector.FlexibleConfig;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.SubscriptionId;
import com.android.os.profiling.anomaly.core.AnomalyDetector;
import com.android.os.profiling.anomaly.core.AnomalyReport;
import com.android.os.profiling.anomaly.core.AnomalyStatsAtomsLog;
import com.android.os.profiling.anomaly.core.AstNode;
import com.android.os.profiling.anomaly.core.RuleDataSource;
import com.android.os.profiling.anomaly.core.SignalCollectorRegistry;
import com.android.os.profiling.anomaly.core.SignalTypeId;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Unit tests for {@link FlexibleRuleDetector}. */
@RunWith(AndroidJUnit4.class)
public final class FlexibleRuleDetectorTest {

    private static final String TRIGGER_COLLECTOR_NAME = "test_trigger_collector";
    private static final String PULL_COLLECTOR_NAME = "test_pull_collector";
    private static final String TRIGGER_ALIAS = "trigger_src";
    private static final String PULL_ALIAS = "pull_src";
    private static final long TEST_RULE_ID = 12345L;
    private static final String TEST_RULE_NAME = "TestFlexibleRule";
    private static final int TEST_UID = 10042;

    @org.junit.Rule
    public ExtendedMockitoRule mExtendedMockitoRule =
            new ExtendedMockitoRule.Builder(this).mockStatic(StatsLog.class).build();

    @Mock private SignalCollectorRegistry mMockRegistry;
    @Mock private SignalCollector<FlexibleConfig, FlexibleData> mMockTriggerCollector;
    @Mock private SignalCollector<FlexibleConfig, FlexibleData> mMockPullCollector;
    @Mock private AnomalyDetector.OnAnomalyDetectedListener mMockListener;

    @Captor private ArgumentCaptor<AnomalyReport> mReportCaptor;
    @Captor private ArgumentCaptor<OutcomeReceiver<FlexibleData, Throwable>> mReceiverCaptor;
    @Captor private ArgumentCaptor<Bundle> mQueryParamsCaptor;
    @Captor private ArgumentCaptor<StatsEvent> mStatsEventCaptor;

    private FlexibleRuleDetector mDetector;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        when(mMockRegistry.getSignalCollector(TRIGGER_COLLECTOR_NAME))
                .thenReturn(mMockTriggerCollector);
        when(mMockRegistry.getSignalCollector(PULL_COLLECTOR_NAME)).thenReturn(mMockPullCollector);

        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any()))
                .thenReturn(SubscriptionId.generateNew());
        when(mMockPullCollector.subscribe(any(FlexibleConfig.class)))
                .thenReturn(SubscriptionId.generateNew());

        mDetector = new FlexibleRuleDetector(mMockRegistry);
        mDetector.setOnAnomalyDetectedListener(mMockListener);
    }

    @Test
    public void factory_metadataAndInstantiation() {
        AnomalyDetector detector = FlexibleRuleDetector.FACTORY.create(mMockRegistry);
        assertThat(detector).isInstanceOf(FlexibleRuleDetector.class);
        assertThat(FlexibleRuleDetector.FACTORY.getConditionType())
                .isEqualTo(Rule.CONDITION_TYPE_FLEXIBLE_RULE);
        assertThat(FlexibleRuleDetector.FACTORY.getRequiredSignalCollectorTypes()).isEmpty();
    }

    @Test
    public void setRules_validRuleWithTriggerCollector_activatesRuleAndSubscribesTrigger() {
        Rule rule = createDefaultTriggerRule();

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void setRules_validRuleWithTriggerAndPullCollector_subscribesBoth() {
        RuleDataSource triggerSource = createTriggerSource(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME);
        RuleDataSource pullSource = createPullSource(PULL_ALIAS, PULL_COLLECTOR_NAME);
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        List.of(triggerSource, pullSource),
                        conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector).subscribe(any(FlexibleConfig.class), any());
        verify(mMockPullCollector).subscribe(any(FlexibleConfig.class));
    }

    @Test
    public void setRules_triggerCollectorNotRegistered_rejectsActivation() {
        String unregisteredTrigger = "unregistered_trigger";
        when(mMockRegistry.getSignalCollector(unregisteredTrigger)).thenReturn(null);

        Rule rule =
                createTriggerRule(
                        TEST_RULE_ID, TEST_RULE_NAME, TRIGGER_ALIAS, unregisteredTrigger);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void setRules_pullCollectorNotRegistered_activatesPartialRule() {
        String unregisteredPull = "unregistered_pull";
        RuleDataSource triggerSource = createTriggerSource(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME);
        RuleDataSource pullSource = createPullSource(PULL_ALIAS, unregisteredPull);
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        List.of(triggerSource, pullSource),
                        conditionTree);

        when(mMockRegistry.getSignalCollector(unregisteredPull)).thenReturn(null);

        mDetector.setRules(Set.of(rule));

        // Trigger collector is still subscribed for partial rule activation
        verify(mMockTriggerCollector).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void setRules_nullOrEmptyRulesSet_unsubscribesActiveRules() {
        Rule rule = createDefaultTriggerRule();
        SubscriptionId subId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId);

        mDetector.setRules(Set.of(rule));
        mDetector.setRules(Collections.emptySet());

        verify(mMockTriggerCollector).unsubscribe(subId);
    }

    @Test
    public void setRules_nullRulesSet_unsubscribesActiveRules() {
        Rule rule = createDefaultTriggerRule();
        SubscriptionId subId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId);

        mDetector.setRules(Set.of(rule));
        mDetector.setRules(null);

        verify(mMockTriggerCollector).unsubscribe(subId);
    }

    @Test
    public void tryActivateRule_duplicateAlias_rejectsActivation() {
        RuleDataSource src1 = createTriggerSource(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME);
        RuleDataSource src2 = createPullSource(TRIGGER_ALIAS, PULL_COLLECTOR_NAME);

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "val");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, List.of(src1, src2), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void tryActivateRule_missingTriggerCollector_rejectsActivation() {
        String unregisteredCollectorName = "unregistered_trigger_collector";
        when(mMockRegistry.getSignalCollector(unregisteredCollectorName)).thenReturn(null);

        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, unregisteredCollectorName)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, List.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void tryActivateRule_noTriggerSource_rejectsActivation() {
        RuleDataSource pullOnlySource = createPullSource(TRIGGER_ALIAS, PULL_COLLECTOR_NAME);
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, List.of(pullOnlySource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockPullCollector, never()).subscribe(any(FlexibleConfig.class));
    }



    @Test
    public void tryActivateRule_emptyDataSources_rejectsActivation() {
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "val");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Collections.emptySet(), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void tryActivateRule_subscribeThrowsException_unsubscribesCreatedSubscriptions() {
        RuleDataSource triggerSource = createTriggerSource(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME);
        RuleDataSource pullSource = createPullSource(PULL_ALIAS, PULL_COLLECTOR_NAME);

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        List.of(triggerSource, pullSource),
                        conditionTree);

        SubscriptionId triggerSubId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any()))
                .thenReturn(triggerSubId);
        when(mMockPullCollector.subscribe(any(FlexibleConfig.class)))
                .thenThrow(new RuntimeException("Pull collector subscribe failed"));

        mDetector.setRules(Set.of(rule));

        // Verify that the trigger subscription created before failure was unsubscribed
        verify(mMockTriggerCollector).unsubscribe(triggerSubId);
    }

    @Test
    public void triggerReceiver_onResult_nullData_handlesSafely() {
        Rule rule = createDefaultTriggerRule();

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        // Fire null result to trigger receiver
        receiver.onResult(null);
    }

    @Test
    public void triggerReceiver_onError_handlesSafely() {
        Rule rule = createDefaultTriggerRule();

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        // Fire error to trigger receiver
        receiver.onError(new RuntimeException("Trigger collection error"));
    }

    @Test
    public void setRules_reapplyingExistingRules_keepsExistingSubscriptions() {
        Rule rule = createDefaultTriggerRule();

        SubscriptionId subId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId);

        // First setRules call
        mDetector.setRules(Set.of(rule));

        // Re-apply same rule in second setRules call
        mDetector.setRules(Set.of(rule));

        // Subscribe is only invoked once, and existing subId is not unsubscribed
        verify(mMockTriggerCollector).subscribe(any(FlexibleConfig.class), any());
        verify(mMockTriggerCollector, never()).unsubscribe(subId);
    }

    @Test
    public void setRules_removingOldRule_unsubscribesOnlyRemovedRule() {
        long ruleId1 = 101L;
        long ruleId2 = 102L;

        Rule rule1 = createTriggerRule(ruleId1, "Rule1", TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME);
        Rule rule2 = createTriggerRule(ruleId2, "Rule2", "alias2", PULL_COLLECTOR_NAME);

        SubscriptionId subId1 = SubscriptionId.generateNew();
        SubscriptionId subId2 = SubscriptionId.generateNew();

        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId1);
        when(mMockPullCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId2);

        // Set both rules
        mDetector.setRules(Set.of(rule1, rule2));

        // Remove rule2 by passing only rule1
        mDetector.setRules(Set.of(rule1));

        // Rule2's subscription should be unsubscribed, but rule1's should remain active
        verify(mMockPullCollector).unsubscribe(subId2);
        verify(mMockTriggerCollector, never()).unsubscribe(subId1);
    }

    @Test
    public void setRules_collectorUnsubscribeThrowsException_swallowsException() {
        Rule rule = createDefaultTriggerRule();

        SubscriptionId subId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId);
        doThrow(new RuntimeException("Unsubscribe error"))
                .when(mMockTriggerCollector)
                .unsubscribe(subId);

        mDetector.setRules(Set.of(rule));
        mDetector.setRules(Collections.emptySet());

        verify(mMockTriggerCollector).unsubscribe(subId);
    }

    @Test
    public void onDataAvailable_singleTriggerCollector_evaluatesTrue_reportsAnomaly() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");

        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, List.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        // Fire trigger data with is_anomaly = true
        Bundle payload = new Bundle();
        payload.putBoolean("is_anomaly", true);
        FlexibleData data = new FlexibleData(1000L, TEST_UID, payload);

        receiver.onResult(data);

        verify(mMockListener).onAnomalyDetected(mReportCaptor.capture());
        AnomalyReport report = mReportCaptor.getValue();
        assertThat(report.getRule()).isEqualTo(rule);
        assertThat(report.get(UidAttribute.class).uid()).isEqualTo(TEST_UID);
        assertThat(report.get(SummaryAttribute.class).summary()).contains(TEST_RULE_NAME);
    }

    @Test
    public void onDataAvailable_withReportingConfig_reportsAnomalyWithConfiguredAttributes()
            throws Exception {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(
                                TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");

        PersistableBundle reportingConfig = new PersistableBundle();
        reportingConfig.putString(
                "summary_template", "Custom summary for {trigger_src.payload.val}");
        reportingConfig.putStringArray(
                "signature_fields", new String[] {"trigger_src.payload.val"});

        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        Set.of(triggerSource),
                        conditionTree,
                        reportingConfig);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        // Fire trigger data with is_anomaly = true, and val = "foo"
        Bundle payload = new Bundle();
        payload.putBoolean("is_anomaly", true);
        payload.putString("val", "foo");
        FlexibleData data = new FlexibleData(1000L, TEST_UID, payload);

        receiver.onResult(data);

        verify(mMockListener).onAnomalyDetected(mReportCaptor.capture());
        AnomalyReport report = mReportCaptor.getValue();
        assertThat(report.getRule()).isEqualTo(rule);
        assertThat(report.get(UidAttribute.class).uid()).isEqualTo(TEST_UID);
        // Summary should be interpolated
        assertThat(report.get(SummaryAttribute.class).summary())
                .isEqualTo("Custom summary for foo");
        // Signature should be attached
        RateLimitSignatureAttribute signatureAttr = report.get(RateLimitSignatureAttribute.class);
        assertThat(signatureAttr).isNotNull();
        Map<String, String> signature = signatureAttr.signature();
        assertThat(signature.get("trigger_src.payload.val")).isEqualTo("foo");
    }

    @Test
    public void onDataAvailable_whitespaceSummary_fallsBackToDefault()
            throws Exception {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(
                                TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");

        PersistableBundle reportingConfig = new PersistableBundle();
        reportingConfig.putString("summary_template", "   ");

        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        Set.of(triggerSource),
                        conditionTree,
                        reportingConfig);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        Bundle payload = new Bundle();
        payload.putBoolean("is_anomaly", true);
        FlexibleData data = new FlexibleData(1000L, TEST_UID, payload);

        receiver.onResult(data);

        verify(mMockListener).onAnomalyDetected(mReportCaptor.capture());
        AnomalyReport report = mReportCaptor.getValue();
        assertThat(report.getRule()).isEqualTo(rule);
        assertThat(report.get(SummaryAttribute.class).summary())
                .isEqualTo(
                        "Flexible rule anomaly detected for rule '"
                                + TEST_RULE_NAME
                                + "' (ID: "
                                + TEST_RULE_ID
                                + ")");
    }

    @Test
    public void onDataAvailable_interpolatedWhitespaceSummary_fallsBackToDefault()
            throws Exception {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(
                                TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");

        PersistableBundle reportingConfig = new PersistableBundle();
        reportingConfig.putString("summary_template", "{trigger_src.payload.val}");

        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        Set.of(triggerSource),
                        conditionTree,
                        reportingConfig);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        Bundle payload = new Bundle();
        payload.putBoolean("is_anomaly", true);
        payload.putString("val", "   ");
        FlexibleData data = new FlexibleData(1000L, TEST_UID, payload);

        receiver.onResult(data);

        verify(mMockListener).onAnomalyDetected(mReportCaptor.capture());
        AnomalyReport report = mReportCaptor.getValue();
        assertThat(report.getRule()).isEqualTo(rule);
        assertThat(report.get(SummaryAttribute.class).summary())
                .isEqualTo(
                        "Flexible rule anomaly detected for rule '"
                                + TEST_RULE_NAME
                                + "' (ID: "
                                + TEST_RULE_ID
                                + ")");
    }


    @Test
    public void onDataAvailable_singleTriggerCollector_evaluatesFalse_noReport() {
        Rule rule = createDefaultTriggerRule();

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        // Fire trigger data with is_anomaly = false
        Bundle payload = new Bundle();
        payload.putBoolean("is_anomaly", false);
        FlexibleData data = new FlexibleData(1000L, TEST_UID, payload);

        receiver.onResult(data);

        verify(mMockListener, never()).onAnomalyDetected(any());
    }

    @Test
    public void onDataAvailable_triggerAndPullCollectors_interpolatesQueryAndEvaluates() {
        RuleDataSource triggerSource = createTriggerSource(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME);
        RuleDataSource pullSource = createPullSource(PULL_ALIAS, PULL_COLLECTOR_NAME);

        PersistableBundle queryParams = new PersistableBundle();
        queryParams.putString("target_uid", "{" + TRIGGER_ALIAS + ".uid}");
        queryParams.putString("trigger_ts", "{" + TRIGGER_ALIAS + ".timestamp}");

        PersistableBundle signalValueParams = new PersistableBundle();
        signalValueParams.putString("source", PULL_ALIAS);
        signalValueParams.putString("field", "is_anomaly");
        signalValueParams.putPersistableBundle(PARAM_KEY_QUERY_PARAMS, queryParams);

        AstNode conditionTree =
                new AstNode.Builder(AstNode.NODE_TYPE_SIGNAL_VALUE)
                        .setParamsInternal(signalValueParams)
                        .build();

        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        List.of(triggerSource, pullSource),
                        conditionTree);

        SubscriptionId pullSubId = SubscriptionId.generateNew();
        when(mMockPullCollector.subscribe(any(FlexibleConfig.class))).thenReturn(pullSubId);

        // When polled with query target_uid=10042, return is_anomaly=true
        Bundle pulledPayload = new Bundle();
        pulledPayload.putBoolean("is_anomaly", true);
        when(mMockPullCollector.getData(eq(pullSubId), mQueryParamsCaptor.capture()))
                .thenReturn(new FlexibleData(2000L, TEST_UID, pulledPayload));

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        Bundle triggerPayload = new Bundle();
        FlexibleData triggerData = new FlexibleData(1000L, TEST_UID, triggerPayload);

        receiver.onResult(triggerData);

        verify(mMockListener).onAnomalyDetected(mReportCaptor.capture());
        assertThat(mQueryParamsCaptor.getValue().getInt("target_uid")).isEqualTo(TEST_UID);
        assertThat(mQueryParamsCaptor.getValue().getLong("trigger_ts")).isEqualTo(1000L);
    }

    @Test
    public void tryActivateRule_subscriptionFailure_rejectsActivation() {
        RuleDataSource src =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule = createFlexibleRule(TEST_RULE_ID, TEST_RULE_NAME, List.of(src), conditionTree);

        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any()))
                .thenThrow(new RuntimeException("Subscription failure"));

        mDetector.setRules(Set.of(rule));

        // Nothing to unsubscribe because it never successfully registered.
    }

    @Test
    public void tryActivateRule_triggerSubscribeThrowsException_unsubscribesCreatedSubscriptions() {
        RuleDataSource triggerSrc =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        RuleDataSource pullSrc =
                new RuleDataSource.Builder("another_src", PULL_COLLECTOR_NAME)
                        .setTrigger(false)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        List.of(pullSrc, triggerSrc),
                        conditionTree);

        SubscriptionId pullSubId = SubscriptionId.generateNew();
        when(mMockPullCollector.subscribe(any(FlexibleConfig.class))).thenReturn(pullSubId);

        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any()))
                .thenThrow(new RuntimeException("Subscription failure"));

        mDetector.setRules(Set.of(rule));

        verify(mMockPullCollector).unsubscribe(pullSubId);
    }

    @Test
    public void tryActivateRule_partialSubscribeFailure_unsubscribesCreatedSubscriptions() {
        RuleDataSource triggerSource = createTriggerSource(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME);
        RuleDataSource pullSource = createPullSource(PULL_ALIAS, PULL_COLLECTOR_NAME);

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        List.of(triggerSource, pullSource),
                        conditionTree);

        SubscriptionId triggerSubId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any()))
                .thenReturn(triggerSubId);
        when(mMockPullCollector.subscribe(any(FlexibleConfig.class))).thenReturn(null);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector).unsubscribe(triggerSubId);
    }

    @Test
    public void tryActivateRule_pullAliasCollidesWithTrigger_rejectsActivation() {
        RuleDataSource src1 = createTriggerSource(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME);
        RuleDataSource src2 = createPullSource(TRIGGER_ALIAS, PULL_COLLECTOR_NAME);

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "val");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, List.of(src1, src2), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void onDataAvailable_nestedPersistableBundle_evaluatesField() {
        RuleDataSource triggerSource = createTriggerSource(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME);
        AstNode conditionTree =
                buildBooleanSignalValueTree(TRIGGER_ALIAS, "nested.is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, List.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        // Fire trigger data with nested PersistableBundle
        PersistableBundle nestedPersistable = new PersistableBundle();
        nestedPersistable.putBoolean("is_anomaly", true);
        Bundle payload = new Bundle();
        payload.putBundle("nested", new Bundle(nestedPersistable));

        FlexibleData data = new FlexibleData(1000L, TEST_UID, payload);
        receiver.onResult(data);

        verify(mMockListener).onAnomalyDetected(mReportCaptor.capture());
    }

    @Test
    public void onSignalCollectorUnregistered_matchingCollector_unsubscribesCollector() {
        Rule rule = createDefaultTriggerRule();

        SubscriptionId subId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId);

        mDetector.setRules(Set.of(rule));
        mDetector.onSignalCollectorUnregistered(new SignalTypeId(TRIGGER_COLLECTOR_NAME));

        verify(mMockTriggerCollector).unsubscribe(subId);
    }

    @Test
    public void onSignalCollectorUnregistered_unmatchedCollector_doesNotUnsubscribeCollector() {
        Rule rule = createDefaultTriggerRule();

        SubscriptionId subId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId);

        mDetector.setRules(Set.of(rule));
        mDetector.onSignalCollectorUnregistered(new SignalTypeId("other_collector"));

        verify(mMockTriggerCollector, never()).unsubscribe(any());
    }

    @Test
    public void onSignalCollectorUnregistered_multiRuleIsolation_deactivatesOnlyAffectedRule() {
        String otherTriggerCollectorName = "other_trigger_collector";
        long otherRuleId = 54321L;
        String otherRuleName = "OtherFlexibleRule";

        SignalCollector<FlexibleConfig, FlexibleData> mockOtherTriggerCollector =
                mock(SignalCollector.class);
        when(mMockRegistry.getSignalCollector(otherTriggerCollectorName))
                .thenReturn(mockOtherTriggerCollector);

        Rule rule1 = createDefaultTriggerRule();
        Rule rule2 =
                createTriggerRule(
                        otherRuleId, otherRuleName, TRIGGER_ALIAS, otherTriggerCollectorName);

        SubscriptionId subId1 = SubscriptionId.generateNew();
        SubscriptionId subId2 = SubscriptionId.generateNew();

        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any()))
                .thenReturn(subId1);
        when(mockOtherTriggerCollector.subscribe(
                        any(FlexibleConfig.class), mReceiverCaptor.capture()))
                .thenReturn(subId2);

        mDetector.setRules(Set.of(rule1, rule2));

        // Unregister the collector used only by rule1
        mDetector.onSignalCollectorUnregistered(new SignalTypeId(TRIGGER_COLLECTOR_NAME));

        // Verify rule1 collector is unsubscribed, but rule2 collector is NOT unsubscribed
        verify(mMockTriggerCollector).unsubscribe(subId1);
        verify(mockOtherTriggerCollector, never()).unsubscribe(any());

        // Verify that triggering rule2 still detects an anomaly (it remains active in mActiveRules)
        Bundle payload = new Bundle();
        payload.putBoolean("is_anomaly", true);
        FlexibleData data = new FlexibleData(1000L, TEST_UID, payload);

        mReceiverCaptor.getValue().onResult(data);

        verify(mMockListener).onAnomalyDetected(mReportCaptor.capture());
        assertThat(mReportCaptor.getValue().getRule().getRuleId()).isEqualTo(otherRuleId);
    }

    private static RuleDataSource createTriggerSource(String alias, String collectorName) {
        return new RuleDataSource.Builder(alias, collectorName)
                .setTrigger(true)
                .setConfigParams(new PersistableBundle())
                .build();
    }

    private static RuleDataSource createPullSource(String alias, String collectorName) {
        return new RuleDataSource.Builder(alias, collectorName)
                .setTrigger(false)
                .setConfigParams(new PersistableBundle())
                .build();
    }

    private static Rule createDefaultTriggerRule() {
        return createTriggerRule(
                TEST_RULE_ID, TEST_RULE_NAME, TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME);
    }

    private static Rule createTriggerRule(
            long ruleId, String name, String alias, String collectorName) {
        RuleDataSource triggerSource = createTriggerSource(alias, collectorName);
        AstNode conditionTree = buildBooleanSignalValueTree(alias, "is_anomaly");
        return createFlexibleRule(ruleId, name, List.of(triggerSource), conditionTree);
    }

    private static AstNode buildBooleanSignalValueTree(String source, String field) {
        PersistableBundle signalParams = new PersistableBundle();
        signalParams.putString("source", source);
        signalParams.putString("field", field);
        return new AstNode.Builder(AstNode.NODE_TYPE_SIGNAL_VALUE)
                .setParamsInternal(signalParams)
                .build();
    }

    private static Rule createFlexibleRule(
            long ruleId,
            String name,
            Collection<RuleDataSource> dataSources,
            AstNode conditionTree) {
        return createFlexibleRule(ruleId, name, dataSources, conditionTree, null);
    }

    private static Rule createFlexibleRule(
            long ruleId,
            String name,
            Collection<RuleDataSource> dataSources,
            AstNode conditionTree,
            PersistableBundle reportingConfig) {
        try {
            JSONObject root = new JSONObject();
            JSONArray sourcesArray = new JSONArray();
            if (dataSources != null) {
                for (RuleDataSource source : dataSources) {
                    JSONObject obj = new JSONObject();
                    obj.put("alias", source.getAlias());
                    obj.put("collector", source.getCollectorName());
                    obj.put("is_trigger", source.isTrigger());

                    PersistableBundle params = source.getConfigParams();
                    if (params != null && !params.isEmpty()) {
                        obj.put("config", bundleToJson(params));
                    }
                    sourcesArray.put(obj);
                }
            }
            root.put("sources", sourcesArray);

            if (conditionTree != null) {
                root.put("logic", astToJson(conditionTree));
            }

            if (reportingConfig != null && !reportingConfig.isEmpty()) {
                root.put("reporting", bundleToJson(reportingConfig));
            }

            return new Rule.Builder()
                    .setRuleId(ruleId)
                    .setName(name)
                    .setConditionType(Rule.CONDITION_TYPE_FLEXIBLE_RULE)
                    .setConfig(root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8))
                    .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                    .build();
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
    }

    private static JSONObject astToJson(AstNode node) throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("node_type", node.getNodeType());
        PersistableBundle params = node.getParamsInternal();
        if (params != null && !params.isEmpty()) {
            obj.put("params", bundleToJson(params));
        }
        if (node.getChildren() != null && !node.getChildren().isEmpty()) {
            JSONArray children = new JSONArray();
            for (AstNode child : node.getChildren()) {
                children.put(astToJson(child));
            }
            obj.put("children", children);
        }
        return obj;
    }

    private static JSONObject bundleToJson(PersistableBundle bundle) throws JSONException {
        JSONObject obj = new JSONObject();
        for (String key : bundle.keySet()) {
            Object value = bundle.get(key);
            if (value instanceof PersistableBundle) {
                obj.put(key, bundleToJson((PersistableBundle) value));
            } else if (value instanceof String[]) {
                obj.put(key, new JSONArray(java.util.Arrays.asList((String[]) value)));
            } else {
                obj.put(key, value);
            }
        }
        return obj;
    }

    @Test
    public void tryActivateRule_invalidJsonConfig_isIgnored() {
        Rule rule =
                new Rule.Builder()
                        .setRuleId(TEST_RULE_ID)
                        .setName(TEST_RULE_NAME)
                        .setConditionType(Rule.CONDITION_TYPE_FLEXIBLE_RULE)
                        .setConfig("not_json".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                        .build();

        mDetector.setRules(java.util.Set.of(rule));
        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void tryActivateRule_invalidAstNode_isIgnored() {
        String json =
                "{"
                        + "\"sources\": [{"
                        + "  \"alias\": \"my_alias\","
                        + "  \"collector\": \"my_collector\","
                        + "  \"is_trigger\": true"
                        + "}],"
                        + "\"logic\": {"
                        + "  \"node_type\": 9999"
                        + "}"
                        + "}";

        Rule rule =
                new Rule.Builder()
                        .setRuleId(TEST_RULE_ID)
                        .setName(TEST_RULE_NAME)
                        .setConditionType(Rule.CONDITION_TYPE_FLEXIBLE_RULE)
                        .setConfig(json.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                        .build();

        mDetector.setRules(java.util.Set.of(rule));
        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    private void verifyLogAnomalyStatsReported(
            int uid, long ruleId, int processState, String processName) throws Exception {
        verifyLogAnomalyStatsReported(uid, ruleId, processState, processName, 1);
    }

    private void verifyLogAnomalyStatsReported(
            int uid, long ruleId, int processState, String processName, int times)
            throws Exception {
        verify(() -> StatsLog.write(mStatsEventCaptor.capture()), times(times));
        List<StatsEvent> actualEvents = mStatsEventCaptor.getAllValues();
        assertThat(actualEvents).hasSize(times);

        StatsEvent expectedEvent =
                buildAnomalyStatsReportedEvent(uid, ruleId, processState, processName);
        AtomsProto.Atom expectedAtom = StatsEventTestUtils.convertToAtom(expectedEvent);

        for (StatsEvent actualEvent : actualEvents) {
            AtomsProto.Atom actualAtom = StatsEventTestUtils.convertToAtom(actualEvent);
            assertThat(actualAtom).isEqualTo(expectedAtom);
        }
    }

    private static StatsEvent buildAnomalyStatsReportedEvent(
            int uid, long ruleId, int processState, String processName) {
        return StatsEvent.newBuilder()
                .setAtomId(AnomalyStatsAtomsLog.ANOMALY_STATS_REPORTED)
                .writeInt(uid)
                .writeLong(ruleId)
                .writeInt(processState)
                .writeString(processName)
                .build();
    }

    @Test
    public void onDataAvailable_evaluatesTrue_logsAnomalyStatsReportedWithDefaults()
            throws Exception {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, List.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        Bundle payload = new Bundle();
        payload.putBoolean("is_anomaly", true);
        FlexibleData data = new FlexibleData(1000L, TEST_UID, payload);

        receiver.onResult(data);

        verify(mMockListener).onAnomalyDetected(any());
        verifyLogAnomalyStatsReported(
                TEST_UID,
                TEST_RULE_ID,
                AnomalyStatsAtomsLog.ANOMALY_STATS_REPORTED__PROCESS_STATE__PROCESS_STATE_UNKNOWN,
                "");
    }

    @Test
    public void onDataAvailable_evaluatesTrue_logsAnomalyStatsReportedWithProcessStateAndName()
            throws Exception {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, List.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        Bundle payload = new Bundle();
        payload.putBoolean("is_anomaly", true);
        payload.putInt(FlexibleRuleDetector.KEY_PROCESS_STATE, 1002);
        payload.putString(FlexibleRuleDetector.KEY_PROCESS_NAME, "com.example.app:service");
        FlexibleData data = new FlexibleData(1000L, TEST_UID, payload);

        receiver.onResult(data);

        verify(mMockListener).onAnomalyDetected(any());
        verifyLogAnomalyStatsReported(TEST_UID, TEST_RULE_ID, 1002, "com.example.app:service");
    }

    @Test
    public void onDataAvailable_evaluatesFalse_doesNotLogAnomalyStatsReported() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, List.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        Bundle payload = new Bundle();
        payload.putBoolean("is_anomaly", false);
        FlexibleData data = new FlexibleData(1000L, TEST_UID, payload);

        receiver.onResult(data);

        verify(mMockListener, never()).onAnomalyDetected(any());
        verify(() -> StatsLog.write(any(StatsEvent.class)), never());
    }
}
