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

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.RequiresFlag;
import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.os.PersistableBundle;
import android.os.profiling.anomaly.Rule;
import android.os.profiling.anomaly.beta.flags.Flags;
import android.util.LongSparseArray;

import com.android.internal.annotations.GuardedBy;
import com.android.internal.annotations.VisibleForTesting;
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
import com.android.os.profiling.anomaly.engine.EvaluationContext;
import com.android.os.profiling.anomaly.engine.EvaluationNode;
import com.android.os.profiling.anomaly.engine.EvaluationNodeFactory;
import com.android.os.profiling.anomaly.util.LogUtil;

import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Anomaly detector engine for rules evaluating AST condition trees over push and pull signals.
 *
 * <p>Supports partial rule activation: A rule will activate as long as its push trigger collector
 * is registered. If any pull signal collectors referenced by the rule are not currently registered,
 * the rule still activates and subscribes to available collectors; missing pull collectors evaluate
 * to {@code null} during rule evaluation.
 */
@Hide
@RequiresFlag(Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
public final class FlexibleRuleDetector extends AnomalyDetector {

    @VisibleForTesting public static final String KEY_PROCESS_STATE = "process_state";
    @VisibleForTesting public static final String KEY_PROCESS_NAME = "process_name";

    private static final LogUtil sLog = new LogUtil("FlexibleRuleDetector");

    private final SignalCollectorRegistry mRegistry;
    // Guards all write operations to mActiveRules. This serializes setRules() against asynchronous
    // SignalCollector registration callbacks (to be implemented) to prevent lost updates during
    // copy-on-write data structure modification. Reads are lock-free.
    private final Object mWriteLock = new Object();

    // Copy-on-write references allowing lock-free reads during high-frequency trigger evaluations
    private volatile LongSparseArray<RuleState> mActiveRules = new LongSparseArray<>();

    /**
     * Constructs a new {@link FlexibleRuleDetector}. Package-private for testing.
     *
     * @param registry The signal collector registry to look up collectors.
     */
    @VisibleForTesting
    FlexibleRuleDetector(@NonNull SignalCollectorRegistry registry) {
        mRegistry = Objects.requireNonNull(registry, "registry cannot be null");
    }

    public static final AnomalyDetector.AnomalyDetectorFactory FACTORY =
            new AnomalyDetector.AnomalyDetectorFactory() {
                @Override
                public AnomalyDetector create(SignalCollectorRegistry registry) {
                    return new FlexibleRuleDetector(registry);
                }

                @Override
                public String getConditionType() {
                    return Rule.CONDITION_TYPE_FLEXIBLE_RULE;
                }

                @Override
                public Set<SignalTypeId> getRequiredSignalCollectorTypes() {
                    return Set.of();
                }
            };

    @Override
    public void setRules(@Nullable Set<Rule> rules) {
        List<RuleState> statesToUnsubscribe = new ArrayList<>();
        synchronized (mWriteLock) {
            LongSparseArray<RuleState> currentActive = mActiveRules;

            Iterable<Rule> newAllRules = rules != null ? rules : Collections.emptySet();

            LongSparseArray<RuleState> newActiveMap = new LongSparseArray<>();
            for (Rule rule : newAllRules) {
                // Rule IDs are unique identifiers assigned upon creation. Since a rule's
                // internal condition or config cannot change after creation, matching rule ID
                // is sufficient to reuse existing active rule state.
                RuleState existing = currentActive.get(rule.getRuleId());
                if (existing != null) {
                    newActiveMap.put(rule.getRuleId(), existing);
                } else {
                    tryActivateRuleLocked(rule, newActiveMap);
                }
            }

            mActiveRules = newActiveMap;

            // Collect rules that are no longer active
            for (int i = 0; i < currentActive.size(); i++) {
                long ruleId = currentActive.keyAt(i);
                if (newActiveMap.get(ruleId) == null) {
                    statesToUnsubscribe.add(currentActive.valueAt(i));
                }
            }
        }
        for (int i = 0; i < statesToUnsubscribe.size(); i++) {
            unsubscribeState(statesToUnsubscribe.get(i));
        }
    }

    private static void unsubscribeState(@NonNull RuleState state) {
        state.deactivate();
        for (Map.Entry<String, SubscriptionId> entry : state.subscriptionIds().entrySet()) {
            String alias = entry.getKey();
            SubscriptionId subId = entry.getValue();
            SignalCollector<FlexibleConfig, FlexibleData> collector = state.collectors().get(alias);
            if (collector != null && subId != null) {
                try {
                    collector.unsubscribe(subId);
                } catch (Exception e) {
                    sLog.e("Error unsubscribing collector for alias: " + alias, e);
                }
            }
        }
    }

    /**
     * Attempts to activate a rule if its required push trigger signal collector is registered.
     *
     * <p>Supports partial rule activation: As long as the push trigger collector is available, the
     * rule is activated. Missing pull signal collectors are skipped during subscription and
     * evaluate to {@code null} during rule condition evaluation.
     *
     * @param rule The rule to activate.
     * @param activeRulesMap The destination map of active rules.
     */
    @GuardedBy("mWriteLock")
    private void tryActivateRuleLocked(
            @NonNull Rule rule, @NonNull LongSparseArray<RuleState> activeRulesMap) {
        if (activeRulesMap.indexOfKey(rule.getRuleId()) >= 0) {
            return;
        }

        byte[] config = rule.getConfig();

        FlexibleRuleParser.ParsedRuleConfig parsedConfig;
        try {
            parsedConfig = FlexibleRuleParser.parseConfig(config);
        } catch (JSONException e) {
            sLog.e("Failed to parse JSON config for rule ID " + rule.getRuleId(), e);
            return;
        }

        Set<RuleDataSource> sources = parsedConfig.dataSources;
        if (sources == null || sources.isEmpty()) {
            return;
        }

        Map<String, RuleDataSource> dataSourcesMap = new HashMap<>();
        Map<String, SignalCollector<FlexibleConfig, FlexibleData>> collectorsMap = new HashMap<>();

        if (!validateAndCollectDataSources(
                mRegistry, rule, sources, dataSourcesMap, collectorsMap)) {
            return;
        }

        AstNode conditionTree = parsedConfig.conditionTree;
        if (conditionTree == null) {
            sLog.w("Rule ID " + rule.getRuleId() + " has null condition tree");
            return;
        }

        EvaluationNode rootNode;
        try {
            rootNode = EvaluationNodeFactory.create(conditionTree);
        } catch (IllegalArgumentException e) {
            sLog.e("Invalid AST for rule ID " + rule.getRuleId(), e);
            return;
        }
        Map<String, SubscriptionId> subscriptionIdsMap = new HashMap<>();

        try {
            for (RuleDataSource source : sources) {
                String alias = source.getAlias();
                SignalCollector<FlexibleConfig, FlexibleData> collector = collectorsMap.get(alias);
                if (collector != null) {
                    subscribeSingleCollector(rule, source, collector, subscriptionIdsMap);
                }
            }
        } catch (Exception e) {
            sLog.e("Error subscribing signal collectors for rule ID " + rule.getRuleId(), e);
            unsubscribeState(
                    new RuleState(
                            rule,
                            rootNode,
                            dataSourcesMap,
                            subscriptionIdsMap,
                            collectorsMap,
                            parsedConfig.reportingConfig));
            return;
        }

        RuleState finalState =
                new RuleState(
                        rule,
                        rootNode,
                        dataSourcesMap,
                        subscriptionIdsMap,
                        collectorsMap,
                        parsedConfig.reportingConfig);
        activeRulesMap.put(rule.getRuleId(), finalState);
    }

    private static boolean validateAndCollectDataSources(
            @NonNull SignalCollectorRegistry registry,
            @NonNull Rule rule,
            @NonNull Set<RuleDataSource> sources,
            @NonNull Map<String, RuleDataSource> dataSourcesMap,
            @NonNull Map<String, SignalCollector<FlexibleConfig, FlexibleData>> collectorsMap) {
        boolean hasTrigger = false;
        for (RuleDataSource source : sources) {
            String alias = source.getAlias();
            String collectorName = source.getCollectorName();
            if (alias == null || collectorName == null) {
                sLog.w("Null source alias or collector name in rule ID " + rule.getRuleId());
                return false;
            }
            if (dataSourcesMap.containsKey(alias)) {
                sLog.w(
                        "Duplicate data source alias '"
                                + alias
                                + "' in rule ID "
                                + rule.getRuleId());
                return false;
            }

            if (source.isTrigger()) {
                hasTrigger = true;
            }

            SignalCollector<FlexibleConfig, FlexibleData> collector =
                    registry.getSignalCollector(collectorName);
            if (source.isTrigger() && collector == null) {
                sLog.i(
                        "Trigger collector '"
                                + collectorName
                                + "' not registered for rule ID "
                                + rule.getRuleId());
                return false;
            }
            if (collector == null) {
                sLog.i(
                        "Pull collector '"
                                + collectorName
                                + "' not registered for rule ID "
                                + rule.getRuleId()
                                + ". Activating rule with partial collectors.");
            } else {
                collectorsMap.put(alias, collector);
            }
            dataSourcesMap.put(alias, source);
        }

        if (!hasTrigger) {
            sLog.w("Rule ID " + rule.getRuleId() + " has no trigger data source");
            return false;
        }

        return true;
    }

    private void subscribeSingleCollector(
            @NonNull Rule rule,
            @NonNull RuleDataSource source,
            @NonNull SignalCollector<FlexibleConfig, FlexibleData> collector,
            @NonNull Map<String, SubscriptionId> outSubscriptionIdsMap) {
        String alias = source.getAlias();
        FlexibleConfig config = new FlexibleConfig(new Bundle(source.getConfigParams()));

        SubscriptionId subId =
                source.isTrigger()
                        ? collector.subscribe(
                                config, createTriggerReceiver(rule.getRuleId(), alias))
                        : collector.subscribe(config);
        if (subId == null) {
            throw new RuntimeException("Subscription failure: returned null for " + alias);
        }
        outSubscriptionIdsMap.put(alias, subId);
    }

    private OutcomeReceiver<FlexibleData, Throwable> createTriggerReceiver(
            long ruleId, @NonNull String alias) {
        return new OutcomeReceiver<FlexibleData, Throwable>() {
            @Override
            public void onResult(FlexibleData data) {
                if (data == null) {
                    sLog.d("Received null trigger data for rule ID " + ruleId + ", alias " + alias);
                    return;
                }
                try {
                    onTriggerDataAvailable(ruleId, alias, data);
                } catch (Throwable t) {
                    sLog.e("Error processing trigger data for rule ID " + ruleId, t);
                }
            }

            @Override
            public void onError(Throwable error) {
                sLog.e(
                        "Error receiving trigger data for rule ID " + ruleId + ", alias " + alias,
                        error);
            }
        };
    }

    @Override
    public void onSignalCollectorUnregistered(@NonNull SignalTypeId signalTypeId) {
        String collectorName = signalTypeId.name();
        if (collectorName == null) {
            return;
        }
        List<RuleState> statesToUnsubscribe = new ArrayList<>();
        // Guarded by mWriteLock to serialize copy-on-write modifications to mActiveRules against
        // concurrent setRules() or unregistration calls, preventing lost updates.
        synchronized (mWriteLock) {
            LongSparseArray<RuleState> remainingActive = new LongSparseArray<>();
            for (int i = 0; i < mActiveRules.size(); i++) {
                long ruleId = mActiveRules.keyAt(i);
                RuleState state = mActiveRules.valueAt(i);
                boolean usesUnregisteredCollector = false;
                for (RuleDataSource source : state.dataSources().values()) {
                    if (collectorName.equals(source.getCollectorName())) {
                        usesUnregisteredCollector = true;
                        break;
                    }
                }
                if (usesUnregisteredCollector) {
                    statesToUnsubscribe.add(state);
                } else {
                    remainingActive.append(ruleId, state);
                }
            }
            mActiveRules = remainingActive;
        }
        for (int i = 0; i < statesToUnsubscribe.size(); i++) {
            unsubscribeState(statesToUnsubscribe.get(i));
        }
    }

    /** Handles incoming asynchronous trigger events from signal collectors. */
    private void onTriggerDataAvailable(
            long ruleId, @NonNull String triggerAlias, @NonNull FlexibleData triggerData) {
        RuleState state = mActiveRules.get(ruleId);
        // The state might be null if a concurrent update replaced mActiveRules, or
        // !isActive() if it was deactivated in unsubscribeState() but the listener
        // was not yet fully unsubscribed. Both are benign edge-cases.
        if (state == null || !state.isActive()) {
            sLog.d("Ignoring trigger data for inactive rule ID " + ruleId);
            return;
        }

        EvaluationContext context = new EvaluationContextImpl(triggerAlias, triggerData, state);
        Object result = state.evaluationRoot().evaluate(context);
        sLog.d(
                "Trigger data pushed for rule ID "
                        + ruleId
                        + " ("
                        + state.rule().getName()
                        + "), alias: "
                        + triggerAlias
                        + ", triggerData: "
                        + triggerData
                        + ", evaluation decision: "
                        + result);

        if (Boolean.TRUE.equals(result)) {
            // Log that we reported the anomaly.
            Bundle payload = triggerData.getPayload();
            int processState =
                    AnomalyStatsAtomsLog
                            .ANOMALY_STATS_REPORTED__PROCESS_STATE__PROCESS_STATE_UNKNOWN;
            String processName = "";
            if (payload != null) {
                processState = payload.getInt(KEY_PROCESS_STATE, processState);
                processName = payload.getString(KEY_PROCESS_NAME, "");
            }
            AnomalyStatsAtomsLog.write(
                    AnomalyStatsAtomsLog.ANOMALY_STATS_REPORTED,
                    triggerData.getUid(),
                    state.rule().getRuleId(),
                    processState,
                    processName);

            AnomalyReport report =
                    FlexibleReportGenerator.generate(state, triggerData, context);
            reportAnomaly(report);
        }
    }
}
