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

package android.os.profiling.anomaly;

import static android.os.profiling.anomaly.beta.flags.Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE;

import android.annotation.FlaggedApi;
import android.annotation.Hide;
import android.annotation.IntDef;
import android.annotation.NonNull;
import android.annotation.RequiresApi;
import android.annotation.StringDef;
import android.annotation.SuppressLint;
import android.annotation.SystemApi;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.profiling.anomaly.flags.Flags;
import android.util.ArraySet;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Defines a rule for detecting system anomalies.
 *
 * <p>Each rule consists of a condition and a set of actions to be taken if the condition is met.
 * These rules are set through {@link
 * android.os.profiling.anomaly.AnomalyDetectorManager#setAnomalyDetectorRules}.
 *
 * <p>Use the {@link Builder} to construct {@link Rule} instances.
 */
@RequiresApi(37)
@SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
@FlaggedApi(Flags.FLAG_ANOMALY_DETECTOR_CORE_C)
public final class Rule extends RuleInternal {

    /**
     * Defines the types of actions to be executed by the {@code
     * com.android.os.profiling.anomaly.AnomalyDetectorService} when an anomaly is detected based on
     * the {@link Rule}.
     */
    @Hide
    @Target(ElementType.TYPE_USE)
    @Retention(RetentionPolicy.SOURCE)
    @IntDef({
        ACTION_TYPE_LOG,
        ACTION_TYPE_COLLECT_PROFILE,
        ACTION_TYPE_CRASH,
        ACTION_TYPE_KILL,
    })
    public @interface AnomalyActionType {}

    /** Defines the possible types of conditions a {@link Rule} can represent. */
    @Hide
    @Retention(RetentionPolicy.SOURCE)
    @StringDef({
        CONDITION_TYPE_BINDER_SPAM,
        CONDITION_TYPE_FLEXIBLE_RULE,
    })
    public @interface ConditionType {}

    private volatile Set<RuleDataSource> mCachedDataSources;
    private volatile AstNode mCachedConditionTree;
    private volatile Set<RuleEnablement> mCachedRulesToEnable;

    // Private constructor used by the Builder.
    private Rule(Builder builder) {
        super(builder);
    }

    /**
     * Returns the name of the rule.
     *
     * @return The name of the rule.
     * @see #getRuleId()
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @Override
    public String getName() {
        return super.getName();
    }

    /**
     * Returns the 64-bit ID of the rule.
     *
     * @return The 64-bit ID of the rule.
     */
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    @Override
    public long getRuleId() {
        return super.getRuleId();
    }

    /**
     * Returns the list of actions to be executed by the anomaly detection service when the {@code
     * mRuleCondition} defined by this rule is met.
     *
     * <p>Each integer in the list corresponds to a constant defined in {@link AnomalyActionType},
     * representing a specific action.
     *
     * @return A non-null list of {@link AnomalyActionType} integers.
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @Override
    public List<@AnomalyActionType Integer> getAnomalyActions() {
        return super.getAnomalyActions();
    }

    /**
     * Returns a string indicating the type of condition this rule monitors.
     *
     * <p>The condition type determines how the parameters in the {@link #getRuleCondition()} Bundle
     * are interpreted and what system behavior is being observed.
     *
     * @return One of the string constants defined in {@link ConditionType}, for example, {@link
     *     #CONDITION_TYPE_BINDER_SPAM}.
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @Override
    public @ConditionType String getConditionType() {
        return super.getConditionType();
    }

    /**
     * Returns the {@link Bundle} containing the specific parameters that define the condition for
     * this rule.
     *
     * <p>The expected keys and value types within this Bundle are strictly dependent on the {@link
     * ConditionType} returned by {@link #getConditionType()}. For instance, if the type is {@link
     * #CONDITION_TYPE_BINDER_SPAM}, the Bundle should contain the following keys: {@link
     * #BUNDLE_KEY_CONDITION_BINDER_SPAM_INTERFACE_NAME}, {@link
     * #BUNDLE_KEY_CONDITION_BINDER_SPAM_METHOD_NAME}, {@link
     * #BUNDLE_KEY_CONDITION_BINDER_SPAM_CALL_LIMIT}, and {@link
     * #BUNDLE_KEY_CONDITION_BINDER_SPAM_BINDER_CALL_INTERVAL_MILLIS}.
     *
     * @return A non-null {@link Bundle} instance. The Bundle may be empty if the condition type
     *     requires no parameters.
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @Override
    public Bundle getRuleCondition() {
        return super.getRuleCondition();
    }

    /**
     * Returns the required data sources for flexible rules.
     *
     * @return a list of data sources
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public Set<RuleDataSource> getDataSources() {
        Set<RuleDataSource> cached = mCachedDataSources;
        if (cached == null) {
            Set<RuleDataSourceInternal> dataSources = super.getDataSourcesInternal();
            Set<RuleDataSource> result = new ArraySet<>();
            for (RuleDataSourceInternal source : dataSources) {
                if (source instanceof RuleDataSource) {
                    result.add((RuleDataSource) source);
                } else {
                    result.add(
                            new RuleDataSource.Builder(source.getAlias(), source.getCollectorName())
                                    .setTrigger(source.isTrigger())
                                    .setConfigParams(source.getConfigParams())
                                    .build());
                }
            }
            cached = Collections.unmodifiableSet(result);
            mCachedDataSources = cached;
        }
        return cached;
    }

    /**
     * Returns the AST root node for flexible rules.
     *
     * @return the AST condition tree
     * @throws IllegalStateException if this rule does not have a condition tree (e.g., legacy
     *     rules)
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public AstNode getConditionTree() {
        AstNode cached = mCachedConditionTree;
        if (cached == null) {
            AstNodeInternal tree = super.getConditionTreeInternal();
            if (tree == null) {
                throw new IllegalStateException(
                        "Condition tree is not available for condition type: "
                                + getConditionType());
            }
            if (tree instanceof AstNode) {
                cached = (AstNode) tree;
            } else {
                cached =
                        new AstNode.Builder(tree.getNodeType())
                                .setChildrenInternal(tree.getChildrenInternal())
                                .setParams(tree.getParams())
                                .build();
            }
            mCachedConditionTree = cached;
        }
        return cached;
    }

    /**
     * Returns the flexible reporting configuration.
     *
     * @return the configuration bundle
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public PersistableBundle getReportConfig() {
        return super.getReportConfig();
    }

    /**
     * Returns the rules to enable when this rule triggers.
     *
     * @return a list of rules to enable. Can be empty.
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    @SuppressLint("MethodNameTense")
    public Set<RuleEnablement> getRulesToEnable() {
        Set<RuleEnablement> cached = mCachedRulesToEnable;
        if (cached == null) {
            Set<RuleEnablementInternal> rulesToEnable = super.getRulesToEnableInternal();
            Set<RuleEnablement> result = new ArraySet<>();
            for (RuleEnablementInternal rule : rulesToEnable) {
                if (rule instanceof RuleEnablement) {
                    result.add((RuleEnablement) rule);
                } else {
                    result.add(new RuleEnablement(rule.getRuleId(), rule.getTtl()));
                }
            }
            cached = Collections.unmodifiableSet(result);
            mCachedRulesToEnable = cached;
        }
        return cached;
    }

    /**
     * Returns the rules to disable when this rule triggers.
     *
     * @return an array of rule IDs to disable
     * @see #getRuleId()
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    @SuppressLint("MethodNameTense")
    public long[] getRulesToDisable() {
        return super.getRulesToDisable();
    }

    /**
     * Builder class for creating {@link Rule} instances.
     */
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    public static final class Builder extends RuleInternal.Builder {

        /**
         * Sets the name of the rule.
         *
         * <p>Rule names are displayed in logs and system dumps for debugging purposes and are
         * intended only for human consumption.
         *
         * <p>The name must be a non-empty string. There are no other restrictions on the format. If
         * a name is not explicitly set using this method, it will default to an empty string.
         *
         * @param name The name of the rule.
         * @return This Builder instance for chaining.
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @Override
        public Builder setName(@NonNull String name) {
            Objects.requireNonNull(name, "name cannot be null");
            if (name.trim().isEmpty()) {
                throw new IllegalArgumentException("name cannot be empty or blank");
            }
            super.setName(name);
            return this;
        }

        /**
         * Sets the 64-bit ID of the rule.
         *
         * <p>This ID is used to correlate rules across the system. It is mandatory for flexible
         * rules.
         *
         * @param ruleId The 64-bit ID of the rule.
         * @return This Builder instance for chaining.
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        @Override
        public Builder setRuleId(long ruleId) {
            super.setRuleId(ruleId);
            return this;
        }

        /**
         * Adds a action to be taken when the rule's condition is met. Duplicate actions will be
         * ignored.
         *
         * @param anomalyAction An integer representing one of the constants defined in {@link
         *     AnomalyActionType}.
         * @return This Builder instance for chaining.
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @Override
        public Builder addAnomalyAction(@AnomalyActionType int anomalyAction) {
            super.addAnomalyAction(anomalyAction);
            return this;
        }

        /**
         * Sets the type of condition this rule monitors.
         *
         * @param conditionType One of the string constants defined in {@link ConditionType}.
         * @return This Builder instance for chaining.
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @Override
        public Builder setConditionType(@NonNull @ConditionType String conditionType) {
            super.setConditionType(conditionType);
            return this;
        }

        /**
         * Sets the {@link Bundle} containing the specific parameters for this rule's condition.
         *
         * <p>The keys and values expected in the Bundle depend on the {@link
         * #setConditionType(String) ConditionType}.
         *
         * @param ruleCondition A Bundle containing the condition parameters.
         * @return This Builder instance for chaining.
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @Override
        public Builder setRuleCondition(@NonNull Bundle ruleCondition) {
            super.setRuleCondition(ruleCondition);
            return this;
        }

        /**
         * Adds a data source to the flexible rule.
         *
         * @param dataSource the data source to add
         * @return This Builder instance for chaining
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        public Builder addDataSource(@NonNull RuleDataSource dataSource) {
            super.addDataSourceInternal(dataSource);
            return this;
        }

        /**
         * Adds a collection of data sources to the flexible rule.
         *
         * @param dataSources the data sources to add
         * @return This Builder instance for chaining
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        public Builder addDataSources(@NonNull Collection<RuleDataSource> dataSources) {
            Objects.requireNonNull(dataSources, "dataSources cannot be null");
            for (RuleDataSource source : dataSources) {
                super.addDataSourceInternal(source);
            }
            return this;
        }

        /**
         * Sets the condition tree for the flexible rule.
         *
         * @param conditionTree the AST condition tree
         * @return This Builder instance for chaining
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        public Builder setConditionTree(@NonNull AstNode conditionTree) {
            Objects.requireNonNull(conditionTree, "conditionTree cannot be null");
            super.setConditionTreeInternal(conditionTree);
            return this;
        }

        /**
         * Sets the flexible reporting configuration for the rule.
         *
         * @param reportConfig the reporting configuration bundle
         * @return This Builder instance for chaining
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        public Builder setReportConfig(@NonNull PersistableBundle reportConfig) {
            super.setReportConfig(reportConfig);
            return this;
        }

        /**
         * Adds a rule to enable when this rule triggers.
         *
         * @param ruleToEnable the rule to enable
         * @return This Builder instance for chaining
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        @SuppressLint({"MethodNameTense", "MissingGetterMatchingBuilder"})
        public Builder addRuleToEnable(@NonNull RuleEnablement ruleToEnable) {
            Objects.requireNonNull(ruleToEnable, "ruleToEnable cannot be null");
            super.addRuleToEnableInternal(ruleToEnable);
            return this;
        }

        /**
         * Adds rules to enable when this rule triggers.
         *
         * @param rulesToEnable the collection of rules to enable
         * @return This Builder instance for chaining
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        @SuppressLint({"MethodNameTense", "MissingGetterMatchingBuilder"})
        public Builder addRulesToEnable(@NonNull Collection<RuleEnablement> rulesToEnable) {
            Objects.requireNonNull(rulesToEnable, "rulesToEnable cannot be null");
            for (RuleEnablement rule : rulesToEnable) {
                super.addRuleToEnableInternal(rule);
            }
            return this;
        }

        /**
         * Adds a rule ID to disable when this rule triggers.
         *
         * @param ruleToDisable the rule ID to disable
         * @return This Builder instance for chaining
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        @SuppressLint({"MethodNameTense", "MissingGetterMatchingBuilder"})
        public Builder addRuleToDisable(long ruleToDisable) {
            super.addRuleToDisable(ruleToDisable);
            return this;
        }

        /**
         * Adds rule IDs to disable when this rule triggers.
         *
         * @param rulesToDisable the array of rule IDs to disable
         * @return This Builder instance for chaining
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        @SuppressLint({"MethodNameTense", "MissingGetterMatchingBuilder"})
        public Builder addRulesToDisable(@NonNull long... rulesToDisable) {
            Objects.requireNonNull(rulesToDisable, "rulesToDisable cannot be null");
            super.addRulesToDisable(rulesToDisable);
            return this;
        }

        /**
         * Builds the {@link Rule} instance.
         *
         * @return The configured {@link Rule} object.
         * @throws IllegalStateException if required fields (ConditionType or RuleCondition) are not
         *     set.
         * @throws IllegalArgumentException if any values are invalid (e.g., unknown action type,
         *     unknown condition type, or invalid Bundle keys for the given condition type).
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @Override
        public Rule build() {
            super.validate();
            return new Rule(this);
        }
    }
}
