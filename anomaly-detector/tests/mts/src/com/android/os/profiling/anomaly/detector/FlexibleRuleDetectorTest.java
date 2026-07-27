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

import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_SIGNAL_VALUE;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.os.PersistableBundle;
import android.os.profiling.anomaly.AstNode;
import android.os.profiling.anomaly.AstNodeInternal;
import android.os.profiling.anomaly.RuleDataSourceInternal;
import android.os.profiling.anomaly.RuleInternal;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.collector.FlexibleConfig;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.SubscriptionId;
import com.android.os.profiling.anomaly.core.AnomalyDetector;
import com.android.os.profiling.anomaly.core.SignalCollectorRegistry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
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
    private static final long TEST_RULE_ID = 12345L;
    private static final String TEST_RULE_NAME = "TestFlexibleRule";

    @Mock private SignalCollectorRegistry mMockRegistry;
    @Mock private SignalCollector<FlexibleConfig, FlexibleData> mMockTriggerCollector;
    @Mock private SignalCollector<FlexibleConfig, FlexibleData> mMockPullCollector;
    @Mock private AnomalyDetector.OnAnomalyDetectedListener mMockListener;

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
    public void setRules_validRule_activatesRuleAndSubscribes() {
        RuleDataSourceInternal triggerSource =
                new RuleDataSourceInternal(
                        TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME, true, new PersistableBundle());
        AstNodeInternal conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        RuleInternal rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        //TODO(b/528358346) Subscription/unsubscription is implemented in descendant CLs.
        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void setRules_nullOrEmpty_unsubscribesActiveRules() {
        RuleDataSourceInternal triggerSource =
                new RuleDataSourceInternal(
                        TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME, true, new PersistableBundle());
        AstNodeInternal conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        RuleInternal rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

        SubscriptionId subId = SubscriptionId.generateNew();
        when(mMockTriggerCollector.subscribe(any(FlexibleConfig.class), any())).thenReturn(subId);

        mDetector.setRules(Set.of(rule));
        mDetector.setRules(Collections.emptySet());

        //TODO(b/528358346) Subscription/unsubscription is implemented in descendant CLs.
        verify(mMockTriggerCollector, never()).unsubscribe(subId);
    }

    @Test
    public void tryActivateRule_duplicateAlias_rejectsActivation() {
        RuleDataSourceInternal src1 =
                new RuleDataSourceInternal(
                        TRIGGER_ALIAS, TRIGGER_COLLECTOR_NAME, true, new PersistableBundle());
        RuleDataSourceInternal src2 =
                new RuleDataSourceInternal(
                        TRIGGER_ALIAS, PULL_COLLECTOR_NAME, false, new PersistableBundle());

        AstNodeInternal conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "val");
        RuleInternal rule =
                createFlexibleRule(TEST_RULE_ID, TEST_RULE_NAME, Set.of(src1, src2), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void tryActivateRule_missingTriggerCollector_rejectsActivation() {
        String unregisteredCollectorName = "unregistered_trigger_collector";
        when(mMockRegistry.getSignalCollector(unregisteredCollectorName)).thenReturn(null);

        RuleDataSourceInternal triggerSource =
                new RuleDataSourceInternal(
                        TRIGGER_ALIAS, unregisteredCollectorName, true, new PersistableBundle());
        AstNodeInternal conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        RuleInternal rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(triggerSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    @Test
    public void tryActivateRule_noTriggerSource_rejectsActivation() {
        RuleDataSourceInternal pullOnlySource =
                new RuleDataSourceInternal(
                        TRIGGER_ALIAS, PULL_COLLECTOR_NAME, false, new PersistableBundle());
        AstNodeInternal conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        RuleInternal rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(pullOnlySource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockPullCollector, never()).subscribe(any(FlexibleConfig.class));
    }

    @Test
    public void tryActivateRule_subscriptionFailure_rejectsActivation() {
        RuleDataSourceInternal mockSource = mock(RuleDataSourceInternal.class);
        when(mockSource.getAlias())
                .thenReturn(TRIGGER_ALIAS)
                .thenThrow(new RuntimeException("Subscription failure"));
        when(mockSource.getCollectorName()).thenReturn(TRIGGER_COLLECTOR_NAME);
        when(mockSource.isTrigger()).thenReturn(true);

        AstNodeInternal conditionTree = buildBooleanSignalValueTree(TRIGGER_ALIAS, "is_anomaly");
        RuleInternal rule =
                createFlexibleRule(
                        TEST_RULE_ID, TEST_RULE_NAME, Set.of(mockSource), conditionTree);

        mDetector.setRules(Set.of(rule));

        verify(mMockTriggerCollector, never()).subscribe(any(FlexibleConfig.class), any());
    }

    private static AstNodeInternal buildBooleanSignalValueTree(String source, String field) {
        PersistableBundle signalParams = new PersistableBundle();
        signalParams.putString("source", source);
        signalParams.putString("field", field);
        return new AstNode.Builder(NODE_TYPE_SIGNAL_VALUE).setParams(signalParams).build();
    }

    private static RuleInternal createFlexibleRule(
            long ruleId,
            String name,
            Set<RuleDataSourceInternal> dataSources,
            AstNodeInternal conditionTree) {
        return new RuleInternal.Builder()
                .setRuleId(ruleId)
                .setName(name)
                .setConditionType(RuleInternal.CONDITION_TYPE_FLEXIBLE_RULE)
                .addDataSourcesInternal(dataSources)
                .setConditionTreeInternal(conditionTree)
                .addAnomalyAction(RuleInternal.ACTION_TYPE_LOG)
                .build();
    }
}
