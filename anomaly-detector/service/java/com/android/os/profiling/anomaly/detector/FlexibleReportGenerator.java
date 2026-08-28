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
import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.ProfilingManager;
import android.os.profiling.anomaly.Rule;

import com.android.os.profiling.anomaly.attribute.ProfilingParamsAttribute;
import com.android.os.profiling.anomaly.attribute.RateLimitSignatureAttribute;
import com.android.os.profiling.anomaly.attribute.SummaryAttribute;
import com.android.os.profiling.anomaly.attribute.UidAttribute;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.statsd.StatsdAtomCollector;
import com.android.os.profiling.anomaly.core.AnomalyReport;
import com.android.os.profiling.anomaly.engine.EvaluationContext;
import com.android.os.profiling.anomaly.internal.AnomalyReportImpl;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Generator for AnomalyReport based on flexible rule evaluation. */
@Hide
public final class FlexibleReportGenerator {

    private FlexibleReportGenerator() {}

    /**
     * Generates an AnomalyReport from the evaluation context and rule state.
     *
     * @param state The state of the rule containing config and definitions.
     * @param triggerData The trigger data that initiated evaluation.
     * @param context The evaluation context containing resolved variables.
     * @return The generated AnomalyReport.
     */
    @NonNull
    public static AnomalyReport generate(
            @NonNull RuleState state,
            @NonNull FlexibleData triggerData,
            @NonNull EvaluationContext context) {
        AnomalyReportImpl.Builder reportBuilder =
                new AnomalyReportImpl.Builder(state.rule())
                        .addAttribute(new UidAttribute(triggerData.getUid()));

        PersistableBundle reportingConfig = state.reportingConfig();

        addSummary(reportBuilder, state, reportingConfig, context);
        addRateLimitSignature(reportBuilder, reportingConfig, context);
        addProfilingParams(reportBuilder, state, reportingConfig);

        return reportBuilder.build();
    }

    private static void addSummary(
            @NonNull AnomalyReportImpl.Builder reportBuilder,
            @NonNull RuleState state,
            @Nullable PersistableBundle reportingConfig,
            @NonNull EvaluationContext context) {
        String summary = null;
        if (reportingConfig != null) {
            String summaryTemplate = reportingConfig.getString(Rule.REPORT_KEY_SUMMARY_TEMPLATE);
            if (summaryTemplate != null) {
                Object resolvedSummaryObj = context.interpolate(summaryTemplate);
                if (resolvedSummaryObj != null) {
                    String resolvedSummary = resolvedSummaryObj.toString();
                    if (!resolvedSummary.isBlank()) {
                        summary = resolvedSummary;
                    }
                }
            }
        }

        if (summary == null) {
            summary =
                    "Flexible rule anomaly detected for rule '"
                            + state.rule().getName()
                            + "' (ID: "
                            + state.rule().getRuleId()
                            + ")";
        }

        reportBuilder.addAttribute(new SummaryAttribute(summary));
    }

    private static void addRateLimitSignature(
            @NonNull AnomalyReportImpl.Builder reportBuilder,
            @Nullable PersistableBundle reportingConfig,
            @NonNull EvaluationContext context) {
        if (reportingConfig == null) {
            return;
        }
        String[] signatureFields =
                reportingConfig.getStringArray(Rule.REPORT_KEY_SIGNATURE_FIELDS);
        if (signatureFields == null) {
            return;
        }
        Map<String, String> signature = new HashMap<>();
        for (String field : signatureFields) {
            if (field == null) {
                continue;
            }
            Object resolvedValue = context.resolvePath(field);
            if (resolvedValue != null) {
                if (resolvedValue instanceof byte[] bytes) {
                    signature.put(field, new String(bytes, StandardCharsets.UTF_8));
                } else {
                    signature.put(field, resolvedValue.toString());
                }
            }
        }
        if (!signature.isEmpty()) {
            reportBuilder.addAttribute(new RateLimitSignatureAttribute(signature));
        }
    }

    private static void addProfilingParams(
            @NonNull AnomalyReportImpl.Builder reportBuilder,
            @NonNull RuleState state,
            @Nullable PersistableBundle reportingConfig) {
        if (!state.rule().getAnomalyActions().contains(Rule.ACTION_TYPE_COLLECT_PROFILE)) {
            return;
        }

        long maxSessionDurationMs = Rule.DEFAULT_PROFILING_DURATION_MS;
        int profilingType = ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE;
        Bundle sessionParams = new Bundle();

        if (reportingConfig != null) {
            maxSessionDurationMs =
                    reportingConfig.getLong(
                            Rule.REPORT_KEY_PROFILING_DURATION_MILLIS,
                            Rule.DEFAULT_PROFILING_DURATION_MS);
            if (reportingConfig.containsKey(Rule.REPORT_KEY_PROFILING_TYPE)) {
                profilingType =
                        reportingConfig.getInt(Rule.REPORT_KEY_PROFILING_TYPE, profilingType);
            }
            if (reportingConfig.containsKey(Rule.REPORT_KEY_PROFILING_PARAMS)) {
                PersistableBundle paramsBundle =
                        reportingConfig.getPersistableBundle(Rule.REPORT_KEY_PROFILING_PARAMS);
                if (paramsBundle != null) {
                    sessionParams.putAll(paramsBundle);
                }
            }
        } else if (state.rule().getRuleCondition() != null) {
            maxSessionDurationMs =
                    state.rule()
                            .getRuleCondition()
                            .getLong(
                                    Rule.BUNDLE_KEY_PROFILING_SESSION_DURATION_MILLIS,
                                    Rule.DEFAULT_PROFILING_DURATION_MS);
        }

        // Check if any of the active collectors for this rule are StatsdAtomCollector.
        boolean fromStatsdCollector = false;
        for (SignalCollector<?, ?> collector : state.collectors().values()) {
            if (collector instanceof StatsdAtomCollector) {
                fromStatsdCollector = true;
                break;
            }
        }

        reportBuilder.addAttribute(
                new ProfilingParamsAttribute(
                        maxSessionDurationMs,
                        profilingType,
                        sessionParams,
                        fromStatsdCollector));
    }
}

