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
import android.annotation.Nullable;
import android.annotation.RequiresApi;
import android.annotation.StringDef;
import android.annotation.SuppressLint;
import android.annotation.SystemApi;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.PersistableBundle;
import android.os.profiling.anomaly.flags.Flags;
import android.util.ArraySet;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.Arrays;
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
public final class Rule implements Parcelable {

    private static final String RULE_KEY_PREFIX = "android.os.profiling.anomaly.Rule.";

    /** Action to write a detailed report of the anomaly to the system log. */
    public static final int ACTION_TYPE_LOG = 1;

    /** Action to collect a profile of the package the anomaly originated from. */
    public static final int ACTION_TYPE_COLLECT_PROFILE = 2;

    /**
     * Action to crash the application due to resource policy violations.
     *
     * <p>A crash is exception-induced. The system will trigger an unhandled runtime exception
     * inside the application process. This allows the application's uncaught exception handler (if
     * any) to run, enabling crash reporting tools to capture diagnostic information (such as a
     * stack trace) before the process terminates.
     */
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public static final int ACTION_TYPE_CRASH = 3;

    /**
     * Action to instantly force-kill the application due to critical resource abuse.
     *
     * <p>A kill is process-level. The system will immediately force-terminate the application
     * process (e.g. via a SIGKILL signal). Unlike {@link #ACTION_TYPE_CRASH}, this is an abrupt
     * termination: no uncaught exception handlers will run, and the application cannot perform any
     * cleanup or log diagnostic information before it is stopped.
     */
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public static final int ACTION_TYPE_KILL = 4;

    /**
     * Condition type for monitoring excessive Binder Inter-Process Calls (IPCs), also known as
     * 'Binder Spam'.
     *
     * <p>Binder Spam is characterized by an application making an unusually high number of IPCs to
     * a specific Binder interface and method within a defined time window.
     *
     * <p>When using this condition type, the associated {@link #getRuleCondition()} bundle must
     * only contain the following keys {@link #BUNDLE_KEY_CONDITION_BINDER_SPAM_INTERFACE_NAME},
     * {@link #BUNDLE_KEY_CONDITION_BINDER_SPAM_METHOD_NAME}, {@link
     * #BUNDLE_KEY_CONDITION_BINDER_SPAM_CALL_LIMIT}, and {@link
     * #BUNDLE_KEY_CONDITION_BINDER_SPAM_BINDER_CALL_INTERVAL_MILLIS}.
     */
    // LINT.IfChange(anomaly_binder_spam_tag)
    public static final String CONDITION_TYPE_BINDER_SPAM = RULE_KEY_PREFIX + "binder_spam";

    // LINT.ThenChange(
    //     /service/java/com/android/os/profiling/LoggingHelper.java:anomaly_binder_spam_tag)

    /** Condition type for a flexible rule using the AST engine. */
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public static final String CONDITION_TYPE_FLEXIBLE_RULE = RULE_KEY_PREFIX + "flexible_rule";

    /**
     * {@link Bundle} key for the fully qualified name of the AIDL interface to monitor.
     *
     * <p>Example: {@code "android.app.IActivityManager"}
     *
     * <p>Used with {@link #CONDITION_TYPE_BINDER_SPAM}.
     */
    /**
     * Parameter key for the summary template. The summary template is used by the Log and Crash
     * handlers to format a human-readable anomaly message.
     */
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public static final String REPORT_KEY_SUMMARY_TEMPLATE = "summary_template";

    /**
     * Parameter key for the signature fields. These fields define the unique signature of an
     * anomaly for deduplication and rate limiting. Expected type is String Array.
     */
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public static final String REPORT_KEY_SIGNATURE_FIELDS = "signature_fields";

    /**
     * Parameter key for the requested profiling duration in milliseconds. Used by the Profile
     * action handler. Expected type is long.
     */
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public static final String REPORT_KEY_PROFILING_DURATION_MILLIS = "profiling_duration_ms";

    public static final String BUNDLE_KEY_CONDITION_BINDER_SPAM_INTERFACE_NAME =
            RULE_KEY_PREFIX + "binder_interface_name";

    /**
     * {@link Bundle} key for the name of the method within the AIDL interface to monitor.
     *
     * <p>Example: {@code "startService"}
     *
     * <p>Used with {@link #CONDITION_TYPE_BINDER_SPAM}.
     */
    public static final String BUNDLE_KEY_CONDITION_BINDER_SPAM_METHOD_NAME =
            RULE_KEY_PREFIX + "binder_method_name";

    /**
     * {@link Bundle} key for the maximum number of allowed calls to the specified interface and
     * method within the defined interval. This value is an integer.
     *
     * <p>Used with {@link #CONDITION_TYPE_BINDER_SPAM}.
     */
    public static final String BUNDLE_KEY_CONDITION_BINDER_SPAM_CALL_LIMIT =
            RULE_KEY_PREFIX + "binder_call_limit";

    /**
     * {@link Bundle} key for the duration of the sliding time window in milliseconds used to count
     * Binder calls. This value is a long.
     *
     * <p>Exceeding the {@link #BUNDLE_KEY_CONDITION_BINDER_SPAM_CALL_LIMIT} within this interval
     * triggers the associated anomaly actions.
     *
     * <p>Used with {@link #CONDITION_TYPE_BINDER_SPAM}.
     */
    public static final String BUNDLE_KEY_CONDITION_BINDER_SPAM_BINDER_CALL_INTERVAL_MILLIS =
            RULE_KEY_PREFIX + "binder_call_interval_millis";

    /**
     * {@link Bundle} key for the maximum duration of the profiling session in milliseconds. This
     * value is a long.
     *
     * <p>This is an optional key in the rule condition bundle. If not provided, a default value
     * will be used.
     */
    public static final String BUNDLE_KEY_PROFILING_SESSION_DURATION_MILLIS =
            RULE_KEY_PREFIX + "profiling_session_duration_millis";

    private static final Set<String> BINDER_SPAM_CONDITION_KEYS =
            Set.of(
                    BUNDLE_KEY_CONDITION_BINDER_SPAM_INTERFACE_NAME,
                    BUNDLE_KEY_CONDITION_BINDER_SPAM_METHOD_NAME,
                    BUNDLE_KEY_CONDITION_BINDER_SPAM_CALL_LIMIT,
                    BUNDLE_KEY_CONDITION_BINDER_SPAM_BINDER_CALL_INTERVAL_MILLIS);

    /**
     * Defines the types of actions to be executed by the {@code
     * com.android.os.profiling.anomaly.AnomalyDetectorService} when an anomaly is detected based on
     * the {@link Rule}.
     */
    @Hide
    @Target(ElementType.TYPE_USE)
    @Retention(RetentionPolicy.SOURCE)
    // LINT.IfChange(supported_actions)
    @IntDef({
        ACTION_TYPE_LOG,
        ACTION_TYPE_COLLECT_PROFILE,
        ACTION_TYPE_CRASH,
        ACTION_TYPE_KILL,
    })
    // LINT.ThenChange(/anomaly-detector/tests/scripts/generate_anomaly_rules.py:supported_actions)
    public @interface AnomalyActionType {}

    /** Defines the possible types of conditions a {@link Rule} can represent. */
    @Hide
    @Target(ElementType.TYPE_USE)
    @Retention(RetentionPolicy.SOURCE)
    // LINT.IfChange(supported_condition_types)
    @StringDef({
        CONDITION_TYPE_BINDER_SPAM,
        CONDITION_TYPE_FLEXIBLE_RULE,
    })
    // LINT.ThenChange(
    //     /anomaly-detector/tests/scripts/generate_anomaly_rules.py:supported_condition_types)
    public @interface ConditionType {}

    /** The name of the rule. */
    private final String mName;

    private final long mRuleId;

    /**
     * The list of actions to execute when the rule's condition (see {@link #getConditionType()}) is
     * met. Each element must be a value from {@link AnomalyActionType}.
     */
    private final List<@AnomalyActionType Integer> mAnomalyActions;

    /** The type of condition this rule monitors. Must be a value from {@link ConditionType}. */
    private final @ConditionType String mConditionType;

    /**
     * A {@link Bundle} containing the specific parameters for the rule's condition.
     *
     * <p>The system enforces this condition. Non-compliance triggers the execution of the actions
     * specified in {@link #getAnomalyActions()}.
     */
    private final Bundle mRuleCondition;

    private final Set<RuleDataSource> mDataSources;
    private final AstNode mConditionTree;
    private final PersistableBundle mReportConfig;
    private final Set<RuleEnablement> mRulesToEnable;
    private final long[] mRulesToDisable;

    // Private constructor used by the Builder.
    private Rule(Builder builder) {
        mName = builder.mName;
        mRuleId = builder.mRuleId;
        mAnomalyActions = new ArrayList<>(builder.mAnomalyActions);
        mConditionType = builder.mConditionType;
        mRuleCondition = builder.mRuleCondition;
        mDataSources = Collections.unmodifiableSet(new ArraySet<>(builder.mDataSources));
        mConditionTree = builder.mConditionTree;
        mReportConfig = builder.mReportConfig;
        mRulesToEnable = Collections.unmodifiableSet(new ArraySet<>(builder.mRulesToEnable));
        mRulesToDisable =
                builder.mRulesToDisable.stream().mapToLong(l -> l).distinct().sorted().toArray();
    }

    @Hide
    @SuppressWarnings("WrongConstant")
    private Rule(Parcel in) {
        String name = in.readString();
        mName = name != null ? name : "";
        mRuleId = in.readLong();

        int actionsSize = in.readInt();
        if (actionsSize < 0) actionsSize = 0;
        mAnomalyActions = new ArrayList<>(actionsSize);
        for (int i = 0; i < actionsSize; i++) {
            mAnomalyActions.add(in.readInt());
        }

        String conditionType = in.readString();
        mConditionType = conditionType != null ? conditionType : "";
        mRuleCondition = in.readBundle(getClass().getClassLoader());

        int dataSourcesSize = in.readInt();
        if (dataSourcesSize < 0) dataSourcesSize = 0;
        Set<RuleDataSource> dataSources = new ArraySet<>();
        for (int i = 0; i < dataSourcesSize; i++) {
            dataSources.add(RuleDataSource.CREATOR.createFromParcel(in));
        }
        mDataSources = Collections.unmodifiableSet(dataSources);

        mConditionTree = in.readParcelable(AstNode.class.getClassLoader(), AstNode.class);
        mReportConfig = in.readPersistableBundle(getClass().getClassLoader());

        int rulesToEnableSize = in.readInt();
        if (rulesToEnableSize < 0) rulesToEnableSize = 0;
        Set<RuleEnablement> rulesToEnable = new ArraySet<>();
        for (int i = 0; i < rulesToEnableSize; i++) {
            rulesToEnable.add(RuleEnablement.CREATOR.createFromParcel(in));
        }
        mRulesToEnable = Collections.unmodifiableSet(rulesToEnable);

        long[] rulesToDisable = in.createLongArray();
        mRulesToDisable =
                rulesToDisable != null
                        ? java.util.Arrays.stream(rulesToDisable).distinct().sorted().toArray()
                        : new long[0];
    }

    /**
     * Returns the name of the rule.
     *
     * @return The name of the rule.
     * @see #getRuleId()
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    public String getName() {
        return mName;
    }

    /**
     * Returns the 64-bit ID of the rule.
     *
     * <p>This is an arbitrary 64-bit identifier generated by the backend server that orchestrates
     * rule distribution. It is used strictly for correlation in telemetry and anomaly reporting.
     * Only the privileged client application managing these rules sets this ID.
     *
     * @return The 64-bit ID of the rule.
     */
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public long getRuleId() {
        return mRuleId;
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
    public List<@AnomalyActionType Integer> getAnomalyActions() {
        return new ArrayList<>(mAnomalyActions);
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
    public @ConditionType String getConditionType() {
        return mConditionType;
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
    public Bundle getRuleCondition() {
        return mRuleCondition != null ? new Bundle(mRuleCondition) : new Bundle();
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
        return mDataSources;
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
        if (mConditionTree == null) {
            throw new IllegalStateException(
                    "Condition tree is not available for condition type: " + getConditionType());
        }
        return mConditionTree;
    }

    /**
     * Returns the string report parameter associated with the given key.
     *
     * @param key the parameter key to look up
     * @return the string value, or null if the key does not exist or the value is not a string
     */
    @Nullable
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public String getReportParameterString(@NonNull String key) {
        return mReportConfig != null ? mReportConfig.getString(key) : null;
    }

    /**
     * Returns the string array report parameter associated with the given key.
     *
     * @param key the parameter key to look up
     * @return the string array value, or an empty array if the key does not exist or the value is
     *     not a string array
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public String[] getReportParameterStringArray(@NonNull String key) {
        if (mReportConfig != null) {
            String[] array = mReportConfig.getStringArray(key);
            if (array != null) {
                return array.clone();
            }
        }
        return new String[0];
    }

    /**
     * Returns the long report parameter associated with the given key.
     *
     * @param key the parameter key to look up
     * @param defaultValue the value to return if the key does not exist
     * @return the long value
     */
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public long getReportParameterLong(@NonNull String key, long defaultValue) {
        return mReportConfig != null ? mReportConfig.getLong(key, defaultValue) : defaultValue;
    }

    @Hide
    public PersistableBundle getReportConfigInternal() {
        return mReportConfig != null
                ? new PersistableBundle(mReportConfig)
                : new PersistableBundle();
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
        return mRulesToEnable;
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
        return mRulesToDisable.clone();
    }

    @Override
    @SuppressWarnings({"deprecation"})
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Rule rule = (Rule) o;

        if (!mName.equals(rule.mName)) {
            return false;
        }

        if (mRuleId != rule.mRuleId) {
            return false;
        }

        if (!mConditionType.equals(rule.mConditionType)) {
            return false;
        }

        // Compare mAnomalyActions. Order doesn't matter.
        if (mAnomalyActions.size() != rule.mAnomalyActions.size()
                || !new ArraySet<>(mAnomalyActions).equals(new ArraySet<>(rule.mAnomalyActions))) {
            return false;
        }

        // Compare mRuleCondition
        if (!bundleEquals(mRuleCondition, rule.mRuleCondition)) {
            return false;
        }

        if (!Objects.equals(mConditionTree, rule.mConditionTree)) {
            return false;
        }

        if (!mDataSources.equals(rule.mDataSources)) {
            return false;
        }

        // Compare mReportConfig
        if (!AstNode.persistableBundleEquals(mReportConfig, rule.mReportConfig)) {
            return false;
        }

        if (!mRulesToEnable.equals(rule.mRulesToEnable)) {
            return false;
        }

        if (!Arrays.equals(mRulesToDisable, rule.mRulesToDisable)) {
            return false;
        }

        return true;
    }

    @Override
    public int hashCode() {
        int result =
                Objects.hash(
                        mName,
                        mRuleId,
                        mConditionType,
                        mConditionTree,
                        mDataSources,
                        mRulesToEnable);

        // Hash for mAnomalyActions, order-independent
        result = 31 * result + new ArraySet<>(mAnomalyActions).hashCode();

        // Hash for mRulesToDisable
        result = 31 * result + Arrays.hashCode(mRulesToDisable);

        // Hash for mRuleCondition, order-independent for keys
        result = 31 * result + bundleHashCode(mRuleCondition);

        // Hash for mReportConfig, order-independent for keys
        result = 31 * result + AstNode.persistableBundleHashCode(mReportConfig);

        return result;
    }

    private static boolean bundleEquals(android.os.Bundle a, android.os.Bundle b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.size() != b.size()) return false;
        for (String key : a.keySet()) {
            if (!b.containsKey(key)) return false;
            Object valA = a.get(key);
            Object valB = b.get(key);
            if (valA instanceof android.os.Bundle && valB instanceof android.os.Bundle) {
                if (!bundleEquals((android.os.Bundle) valA, (android.os.Bundle) valB)) return false;
            } else if (valA instanceof android.os.PersistableBundle
                    && valB instanceof android.os.PersistableBundle) {
                if (!AstNode.persistableBundleEquals(
                        (android.os.PersistableBundle) valA, (android.os.PersistableBundle) valB)) {
                    return false;
                }
            } else if (!java.util.Objects.deepEquals(valA, valB)) {
                return false;
            }
        }
        return true;
    }

    private static int bundleHashCode(android.os.Bundle b) {
        if (b == null) return 0;
        int hash = 0;
        for (String key : b.keySet()) {
            Object val = b.get(key);
            int valHash;
            if (val instanceof android.os.Bundle) {
                valHash = bundleHashCode((android.os.Bundle) val);
            } else if (val instanceof android.os.PersistableBundle) {
                valHash = AstNode.persistableBundleHashCode((android.os.PersistableBundle) val);
            } else {
                valHash = java.util.Arrays.deepHashCode(new Object[] {val});
            }
            hash += java.util.Objects.hash(key, valHash);
        }
        return hash;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeString(mName);
        dest.writeLong(mRuleId);
        dest.writeInt(mAnomalyActions.size());
        for (Integer action : mAnomalyActions) {
            dest.writeInt(action);
        }
        dest.writeString(mConditionType);
        dest.writeBundle(mRuleCondition);
        dest.writeInt(mDataSources.size());
        for (RuleDataSource dataSource : mDataSources) {
            dataSource.writeToParcel(dest, flags);
        }
        dest.writeParcelable(mConditionTree, flags);
        dest.writePersistableBundle(mReportConfig);
        dest.writeInt(mRulesToEnable.size());
        for (RuleEnablement ruleEnablement : mRulesToEnable) {
            ruleEnablement.writeToParcel(dest, flags);
        }
        dest.writeLongArray(mRulesToDisable);
    }

    @NonNull
    public static final Parcelable.Creator<Rule> CREATOR =
            new Parcelable.Creator<Rule>() {
                @Override
                public Rule createFromParcel(Parcel in) {
                    return new Rule(in);
                }

                @Override
                public Rule[] newArray(int size) {
                    return new Rule[size];
                }
            };

    /** Builder class for creating {@link Rule} instances. */
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    public static final class Builder {

        private String mName = "";
        private long mRuleId = 0L;
        private boolean mIsRuleIdSet = false;
        private final Set<@AnomalyActionType Integer> mAnomalyActions = new ArraySet<>();
        private @ConditionType String mConditionType;
        private Bundle mRuleCondition;
        private Set<RuleDataSource> mDataSources = new ArraySet<>();
        private AstNode mConditionTree;
        private PersistableBundle mReportConfig;
        private Set<RuleEnablement> mRulesToEnable = new ArraySet<>();
        private List<Long> mRulesToDisable = new ArrayList<>();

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
        public Builder setName(@NonNull String name) {
            Objects.requireNonNull(name, "name cannot be null");
            if (name.trim().isEmpty()) {
                throw new IllegalArgumentException("name cannot be empty or blank");
            }
            mName = name;
            return this;
        }

        /**
         * Sets the name of the rule internally, bypassing empty name checks.
         *
         * @param name The name of the rule.
         * @return This Builder instance for chaining.
         */
        @Hide
        public Builder setNameInternal(@NonNull String name) {
            Objects.requireNonNull(name, "name cannot be null");
            mName = name;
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
        public Builder setRuleId(long ruleId) {
            mRuleId = ruleId;
            mIsRuleIdSet = true;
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
        public Builder addAnomalyAction(@AnomalyActionType int anomalyAction) {
            mAnomalyActions.add(anomalyAction);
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
        public Builder setConditionType(@NonNull @ConditionType String conditionType) {
            Objects.requireNonNull(conditionType, "conditionType cannot be null");
            mConditionType = conditionType;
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
        public Builder setRuleCondition(@NonNull Bundle ruleCondition) {
            Objects.requireNonNull(ruleCondition, "ruleCondition cannot be null");
            mRuleCondition = ruleCondition;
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
            Objects.requireNonNull(dataSource, "dataSource cannot be null");
            mDataSources.add(dataSource);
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
                addDataSource(source);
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
            mConditionTree = conditionTree;
            return this;
        }

        /**
         * Sets a string parameter for dynamic reporting.
         *
         * @param key the parameter key
         * @param value the string value
         * @return this builder instance
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder setReportParameter(@NonNull String key, @NonNull String value) {
            if (mReportConfig == null) {
                mReportConfig = new PersistableBundle();
            }
            mReportConfig.putString(key, value);
            return this;
        }

        /**
         * Sets a string array parameter for dynamic reporting.
         *
         * @param key the parameter key
         * @param values the string array values
         * @return this builder instance
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder setReportParameter(@NonNull String key, @NonNull String[] values) {
            if (mReportConfig == null) {
                mReportConfig = new PersistableBundle();
            }
            mReportConfig.putStringArray(key, values.clone());
            return this;
        }

        /**
         * Sets a long parameter for dynamic reporting.
         *
         * @param key the parameter key
         * @param value the long value
         * @return this builder instance
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder setReportParameter(@NonNull String key, long value) {
            if (mReportConfig == null) {
                mReportConfig = new PersistableBundle();
            }
            mReportConfig.putLong(key, value);
            return this;
        }

        /**
         * Sets the report config internally.
         *
         * @param reportConfig the reporting configuration
         * @return This Builder instance for chaining
         */
        @Hide
        public Builder setReportConfigInternal(@NonNull PersistableBundle reportConfig) {
            mReportConfig = reportConfig;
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
            mRulesToEnable.add(ruleToEnable);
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
                addRuleToEnable(rule);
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
            mRulesToDisable.add(ruleToDisable);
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
            for (long rule : rulesToDisable) {
                addRuleToDisable(rule);
            }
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
        public Rule build() {
            validate();
            return new Rule(this);
        }

        private void validate() {
            if (mConditionType == null) {
                throw new IllegalStateException("ConditionType must be set.");
            }
            if (mAnomalyActions.isEmpty()) {
                throw new IllegalStateException("AnomalyActions must be set.");
            }

            if (CONDITION_TYPE_FLEXIBLE_RULE.equals(mConditionType)) {
                if (mConditionTree == null) {
                    throw new IllegalStateException(
                            "ConditionTree must be set for flexible rules.");
                }
                if (!mIsRuleIdSet) {
                    throw new IllegalStateException("RuleId must be set for flexible rules.");
                }
                if (mRuleCondition != null && !mRuleCondition.isEmpty()) {
                    throw new IllegalArgumentException(
                            "RuleCondition Bundle must not be set for flexible rules.");
                }

                Set<Long> enableIds = new ArraySet<>();
                for (RuleEnablement enablement : mRulesToEnable) {
                    if (!enableIds.add(enablement.getRuleId())) {
                        throw new IllegalArgumentException(
                                "Duplicate Rule ID '"
                                        + enablement.getRuleId()
                                        + "' in rulesToEnable.");
                    }
                }
                for (long disableId : mRulesToDisable) {
                    if (enableIds.contains(disableId)) {
                        throw new IllegalArgumentException(
                                "Rule ID '"
                                        + disableId
                                        + "' cannot be in both rulesToEnable and rulesToDisable.");
                    }
                }
            } else {
                if (mRuleCondition == null) {
                    throw new IllegalStateException("RuleCondition Bundle must be set.");
                }
                if (mConditionTree != null
                        || !mDataSources.isEmpty()
                        || mReportConfig != null
                        || !mRulesToEnable.isEmpty()
                        || !mRulesToDisable.isEmpty()) {
                    throw new IllegalArgumentException(
                            "Flexible rule fields (ConditionTree, DataSources, PersistableBundle, "
                                    + "RulesToEnable, RulesToDisable) "
                                    + "cannot be set for non-flexible condition types.");
                }
                validateRuleConditionBundle();
            }
        }

        @SuppressWarnings("deprecation")
        private void validateBundleValueType(Bundle bundle, String key, Class<?> expectedType) {
            Object value = bundle.get(key);

            if (!expectedType.isInstance(value)) {
                throw new IllegalArgumentException(
                        String.format(
                                "Invalid value type for key: %s. Expected: %s, Actual: %s",
                                key,
                                expectedType.getSimpleName(),
                                (value == null ? "null" : value.getClass().getSimpleName())));
            }
        }

        private void validateRuleConditionBundle() {
            Set<String> requiredKeys = new ArraySet<>();
            Set<String> providedKeys = mRuleCondition.keySet();

            switch (mConditionType) {
                case CONDITION_TYPE_BINDER_SPAM -> {
                    requiredKeys = new ArraySet<>(BINDER_SPAM_CONDITION_KEYS);
                }
            }

            if (!providedKeys.containsAll(requiredKeys)) {
                Set<String> missingKeys = new ArraySet<>(requiredKeys);
                missingKeys.removeAll(providedKeys);

                throw new IllegalArgumentException(
                        "mRuleCondition is missing keys. Missing keys: " + missingKeys);
            }

            switch (mConditionType) {
                case CONDITION_TYPE_BINDER_SPAM -> validateBinderSpamBundleValuesType();
            }

            if (mRuleCondition.containsKey(BUNDLE_KEY_PROFILING_SESSION_DURATION_MILLIS)) {
                if (!mAnomalyActions.contains(ACTION_TYPE_COLLECT_PROFILE)) {
                    throw new IllegalArgumentException(
                            "Profiling session duration should only be set if"
                                    + " ACTION_TYPE_COLLECT_PROFILE is present.");
                }
                validateBundleValueType(
                        mRuleCondition, BUNDLE_KEY_PROFILING_SESSION_DURATION_MILLIS, Long.class);
            }
        }

        private void validateBinderSpamBundleValuesType() {
            validateBundleValueType(
                    mRuleCondition, BUNDLE_KEY_CONDITION_BINDER_SPAM_INTERFACE_NAME, String.class);
            validateBundleValueType(
                    mRuleCondition, BUNDLE_KEY_CONDITION_BINDER_SPAM_METHOD_NAME, String.class);
            validateBundleValueType(
                    mRuleCondition, BUNDLE_KEY_CONDITION_BINDER_SPAM_CALL_LIMIT, Integer.class);
            validateBundleValueType(
                    mRuleCondition,
                    BUNDLE_KEY_CONDITION_BINDER_SPAM_BINDER_CALL_INTERVAL_MILLIS,
                    Long.class);
        }
    }
}
