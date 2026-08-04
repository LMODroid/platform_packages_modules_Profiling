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

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.os.PersistableBundle;
import android.os.profiling.anomaly.Rule;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.attribute.SummaryAttribute;
import com.android.os.profiling.anomaly.attribute.UidAttribute;
import com.android.os.profiling.anomaly.collector.FlexibleConfig;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.SubscriptionId;
import com.android.os.profiling.anomaly.core.AnomalyDetector;
import com.android.os.profiling.anomaly.core.AnomalyReport;
import com.android.os.profiling.anomaly.core.AstNode;
import com.android.os.profiling.anomaly.core.RuleDataSource;
import com.android.os.profiling.anomaly.core.SignalCollectorRegistry;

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

import java.util.Collections;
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

    @Mock private SignalCollectorRegistry mMockRegistry;
    @Mock private SignalCollector<FlexibleConfig, FlexibleData> mMockTriggerCollector;
    @Mock private SignalCollector<FlexibleConfig, FlexibleData> mMockPullCollector;
    @Mock private AnomalyDetector.OnAnomalyDetectedListener mMockListener;

    @Captor private ArgumentCaptor<AnomalyReport> mReportCaptor;
    @Captor private ArgumentCaptor<OutcomeReceiver<FlexibleData, Throwable>> mReceiverCaptor;
    @Captor private ArgumentCaptor<Bundle> mQueryParamsCaptor;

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
    public void setRules_validRule_activatesRuleAndSubscribes() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void setRules_validRuleWithTriggerAndPullCollector_subscribesBoth() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        RuleDataSource pullSource =
                new RuleDataSource.Builder(PULL_ALIAS, PULL_COLLECTOR_NAME)
                        .setTrigger(false)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        Set.of(triggerSource, pullSource),
                        conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector).subscribe(any(FlexibleConfig.class), any());
        verify(mMockPullCollector).subscribe(any(FlexibleConfig.class));
    }

    @Test
    public void setRules_triggerCollectorNotRegistered_rejectsActivation() {
        String unregisteredTrigger = "unregistered_trigger";
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, unregisteredTrigger)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

        when(mMockRegistry.getSignalCollector(unregisteredTrigger)).thenReturn(null);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void setRules_pullCollectorNotRegistered_activatesPartialRule() {
        String unregisteredPull = "unregistered_pull";
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        RuleDataSource pullSource =
                new RuleDataSource.Builder(PULL_ALIAS, unregisteredPull)
                        .setTrigger(false)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID,
                        TEST_RULE_NAME,
                        Set.of(triggerSource, pullSource),
                        conditionTree);

        when(mMockRegistry.getSignalCollector(unregisteredPull)).thenReturn(null);

        mDetector.setRules(Set.of(rule));

        // Trigger collector is still subscribed for partial rule activation
        verify(mMockTriggerCollector).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void setRules_nullOrEmptyRulesSet_unsubscribesActiveRules() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

        SubscriptionId subId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId);

        mDetector.setRules(Set.of(rule));
        mDetector.setRules(Collections.emptySet());

        verify(mMockTriggerCollector).unsubscribe(subId);
    }

    @Test
    public void setRules_nullRulesSet_unsubscribesActiveRules() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

        SubscriptionId subId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId);

        mDetector.setRules(Set.of(rule));
        mDetector.setRules(null);

        verify(mMockTriggerCollector).unsubscribe(subId);
    }

    @Test
    public void tryActivateRule_duplicateAlias_rejectsActivation() {
        RuleDataSource src1 =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        RuleDataSource src2 =
                new RuleDataSource.Builder(TRIGGER_ALIAS, PULL_COLLECTOR_NAME)
                        .setTrigger(false)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "val");
        Rule rule =
                createFlexibleRule(TEST_RULE_ID, TEST_RULE_NAME, Set.of(src1, src2), conditionTree);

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
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void tryActivateRule_noTriggerSource_rejectsActivation() {
        RuleDataSource pullOnlySource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, PULL_COLLECTOR_NAME)
                        .setTrigger(false)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(pullOnlySource), conditionTree);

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
    public void triggerReceiver_onResult_nullData_handlesSafely() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        // Fire null result to trigger receiver
        receiver.onResult(null);
    }

    @Test
    public void triggerReceiver_onError_handlesSafely() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector)
                .subscribe(any(FlexibleConfig.class), mReceiverCaptor.capture());
        OutcomeReceiver<FlexibleData, Throwable> receiver = mReceiverCaptor.getValue();

        // Fire error to trigger receiver
        receiver.onError(new RuntimeException("Trigger collection error"));
    }

    @Test
    public void setRules_reapplyingExistingRules_keepsExistingSubscriptions() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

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

        RuleDataSource triggerSource1 =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        RuleDataSource triggerSource2 =
                new RuleDataSource.Builder("alias2", PULL_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");

        Rule rule1 = createFlexibleRule(ruleId1, "Rule1", Set.of(triggerSource1), conditionTree);
        Rule rule2 = createFlexibleRule(ruleId2, "Rule2", Set.of(triggerSource2), conditionTree);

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
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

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
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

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
    public void onDataAvailable_singleTriggerCollector_evaluatesFalse_noReport() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(
                        TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");

        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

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
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        RuleDataSource pullSource =
                new RuleDataSource.Builder(
                        PULL_ALIAS, PULL_COLLECTOR_NAME)
                        .setTrigger(false)
                        .setConfigParams(new PersistableBundle())
                        .build();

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
                        Set.of(triggerSource, pullSource),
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
        Rule rule = createFlexibleRule(TEST_RULE_ID, TEST_RULE_NAME, Set.of(src), conditionTree);

        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any()))
                .thenThrow(new RuntimeException("Subscription failure"));

        mDetector.setRules(Set.of(rule));

        // Nothing to unsubscribe because it never successfully registered.
    }

    @Test
    public void tryActivateRule_subscribeThrowsException_unsubscribesCreatedSubscriptions() {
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
                        new java.util.LinkedHashSet<>(java.util.Arrays.asList(pullSrc, triggerSrc)),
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
                        new java.util.LinkedHashSet<>(java.util.Arrays.asList(triggerSrc, pullSrc)),
                        conditionTree);

        when(mMockPullCollector.subscribe(any(FlexibleConfig.class))).thenReturn(null);

        SubscriptionId triggerSubId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any()))
                .thenReturn(triggerSubId);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector).unsubscribe(triggerSubId);
    }

    @Test
    public void tryActivateRule_pullAliasCollidesWithTrigger_rejectsActivation() {
        RuleDataSource src1 =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        RuleDataSource src2 =
                new RuleDataSource.Builder(TRIGGER_ALIAS, PULL_COLLECTOR_NAME)
                        .setTrigger(false)
                        .setConfigParams(new PersistableBundle())
                        .build();

        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "val");
        Rule rule =
                createFlexibleRule(TEST_RULE_ID, TEST_RULE_NAME, Set.of(src1, src2), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void onDataAvailable_nestedPersistableBundle_evaluatesField() {
        RuleDataSource triggerSource =
                new RuleDataSource.Builder(TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(new PersistableBundle())
                        .build();
        AstNode conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "nested.is_anomaly");
        Rule rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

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

    private static AstNode buildBooleanSignalValueTree(String source, String field) {
        PersistableBundle signalParams = new PersistableBundle();
        signalParams.putString("source", source);
        signalParams.putString("field", field);
        return new AstNode.Builder(AstNode.NODE_TYPE_SIGNAL_VALUE)
                .setParamsInternal(signalParams)
                .build();
    }

    private static Rule createFlexibleRule(
            long ruleId, String name, Set<RuleDataSource> dataSources, AstNode conditionTree) {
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
}
