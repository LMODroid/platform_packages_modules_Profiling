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
import android.os.Parcel;
import android.os.Parcelable;
import android.text.TextUtils;
import android.util.ArraySet;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.Arrays;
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
public final class Rule implements Parcelable {

    private static final String RULE_KEY_PREFIX = "android.os.profiling.anomaly.Rule.";

    /** Action to write a detailed report of the anomaly to the system log. */
    public static final int ACTION_TYPE_LOG = 1;

    /** Action to collect a profile of the package the anomaly originated from. */
    @SuppressLint("UnflaggedApi") // False positive from flag cleanup; finalized in SDK 37.1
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

    /**
     * Parameter key for the requested profiling type. Used by the Profile action handler.
     * Expected type is int matching {@code ProfilingManager.PROFILING_TYPE_*}.
     */
    @Hide
    public static final String REPORT_KEY_PROFILING_TYPE = "profiling_type";

    /**
     * Parameter key for custom profiling parameters. Used by the Profile action handler.
     * Expected type is {@link android.os.PersistableBundle}.
     */
    @Hide
    public static final String REPORT_KEY_PROFILING_PARAMS = "profiling_params";

    /**
     * Default profiling duration in milliseconds. Used by the Profile action handler when no
     * duration is explicitly configured in reporting options or rule conditions.
     */
    @Hide
    public static final long DEFAULT_PROFILING_DURATION_MS = 20_000L;

    /**
     * {@link Bundle} key for the fully qualified name of the AIDL interface to monitor.
     *
     * <p>Example: {@code "android.app.IActivityManager"}
     *
     * <p>Used with {@link #CONDITION_TYPE_BINDER_SPAM}.
     */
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
    @SuppressLint("UnflaggedApi") // False positive from flag cleanup; finalized in SDK 37.1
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

    private final byte[] mConfig;

    // Private constructor used by the Builder.
    private Rule(Builder builder) {
        mName = builder.mName;
        mRuleId = builder.mRuleId;
        mAnomalyActions = new ArrayList<>(builder.mAnomalyActions);
        mConditionType = builder.mConditionType;
        mRuleCondition = builder.mRuleCondition;
        mConfig = builder.mConfig != null ? builder.mConfig.clone() : new byte[0];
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

        byte[] config = in.createByteArray();
        mConfig = config != null ? config : new byte[0];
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
     * Returns the raw JSON configuration payload for flexible rules.
     *
     * @return a byte array containing the configuration
     */
    @NonNull
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public byte[] getConfig() {
        return mConfig.clone();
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

        if (!Arrays.equals(mConfig, rule.mConfig)) {
            return false;
        }

        return true;
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(mName, mRuleId, mConditionType);
        // Hash for mAnomalyActions, order-independent
        result = 31 * result + new ArraySet<>(mAnomalyActions).hashCode();
        // Hash for mRuleCondition, order-independent for keys
        result = 31 * result + bundleHashCode(mRuleCondition);
        result = 31 * result + Arrays.hashCode(mConfig);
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
                if (!persistableBundleEquals(
                        (android.os.PersistableBundle) valA, (android.os.PersistableBundle) valB)) {
                    return false;
                }
            } else if (!java.util.Objects.deepEquals(valA, valB)) {
                return false;
            }
        }
        return true;
    }

    private static boolean persistableBundleEquals(
            android.os.PersistableBundle a, android.os.PersistableBundle b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.size() != b.size()) return false;
        for (String key : a.keySet()) {
            if (!b.containsKey(key)) return false;
            Object valA = a.get(key);
            Object valB = b.get(key);
            if (valA instanceof android.os.PersistableBundle
                    && valB instanceof android.os.PersistableBundle) {
                if (!persistableBundleEquals(
                        (android.os.PersistableBundle) valA, (android.os.PersistableBundle) valB)) {
                    return false;
                }
            } else if (!java.util.Objects.deepEquals(valA, valB)) {
                return false;
            }
        }
        return true;
    }

    private static int persistableBundleHashCode(android.os.PersistableBundle b) {
        if (b == null) return 0;
        int hash = 0;
        for (String key : b.keySet()) {
            Object val = b.get(key);
            int valHash;
            if (val instanceof android.os.PersistableBundle) {
                valHash = persistableBundleHashCode((android.os.PersistableBundle) val);
            } else {
                valHash = java.util.Arrays.deepHashCode(new Object[] {val});
            }
            hash += java.util.Objects.hash(key, valHash);
        }
        return hash;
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
                valHash = persistableBundleHashCode((android.os.PersistableBundle) val);
            } else {
                valHash = java.util.Arrays.deepHashCode(new Object[] {val});
            }
            hash += java.util.Objects.hash(key, valHash);
        }
        return hash;
    }

    @Override
    @SuppressLint("UnflaggedApi") // Standard Parcelable override exposed during flag cleanup
    public int describeContents() {
        return 0;
    }

    @Override
    @SuppressLint("UnflaggedApi") // Standard Parcelable override exposed during flag cleanup
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeString(mName);
        dest.writeLong(mRuleId);
        dest.writeInt(mAnomalyActions.size());
        for (Integer action : mAnomalyActions) {
            dest.writeInt(action);
        }
        dest.writeString(mConditionType);
        dest.writeBundle(mRuleCondition);
        dest.writeByteArray(mConfig);
    }

    @NonNull
    @SuppressLint("UnflaggedApi") // Standard Parcelable override exposed during flag cleanup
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
        private byte[] mConfig;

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
         * Sets the raw configuration payload for flexible rules.
         *
         * <p>This payload expects a UTF-8 encoded JSON object containing the data source
         * dependencies and the logical AST evaluation tree. It must conform to the following schema
         * structure:
         *
         * <ul>
         *   <li><b>{@code sources}</b>: An array of data sources the rule depends on. Each source
         *       contains:
         *       <ul>
         *         <li><b>{@code alias}</b>: The local string identifier that the AST will use to
         *             reference this specific collector in expressions.
         *         <li><b>{@code collector}</b>: The internal name of the native telemetry collector
         *             registered in the system (e.g., "binder_spam", "cpu_collector").
         *         <li><b>{@code is_trigger}</b>: A boolean flag dictating the pull/push lifecycle.
         *             If {@code true}, the engine passively listens for asynchronous events pushed
         *             by this collector to initiate an AST evaluation cycle. If {@code false}, the
         *             engine synchronously polls the collector for the freshest data snapshot
         *             during evaluation.
         *         <li><b>{@code config}</b>: A JSON object containing arbitrary configuration
         *             parameters (e.g., thresholds, scopes) passed directly to the specific
         *             collector during subscription initialization. Isolates collector constraints
         *             from AST logic. For example, the existing StatsD collector requires an {@code
         *             atom_ids} integer array parameter to be defined here.
         *       </ul>
         *   <li><b>{@code logic}</b>: The root node of the logical AST evaluation tree. Each node
         *       is an object containing:
         *       <ul>
         *         <li><b>{@code node_type}</b>: The specific operation, mapped via an integer
         *             constant representing the node's conceptual behavior. Common behaviors and
         *             their corresponding numeric values and {@code params} schemas include:
         *             <ul>
         *               <li><b>Logical / Relational / Math</b>: No parameters. Evaluates purely
         *                   against its {@code children} operands. Supported numeric types: AND
         *                   (1), OR (2), NOT (3), GT (4), LT (5), GTE (6), LTE (7), EQ (8), NEQ
         *                   (9), ADD (10), SUB (11), MUL (12), DIV (13).
         *               <li><b>Array Operations</b>: No parameters. Evaluates against a collection
         *                   child node. Supported numeric types: ARRAY_MAX (14), ARRAY_MIN (15),
         *                   ARRAY_SUM (16).
         *               <li><b>Regex Match (17)</b>: Requires a {@code pattern} string parameter to
         *                   evaluate against string inputs.
         *               <li><b>Is Null / Null (18, 21)</b>: No parameters. Evaluates data
         *                   existence.
         *               <li><b>Constant (19)</b>: Requires a {@code value} parameter (Double or
         *                   String) to inject immutable literals into the AST.
         *               <li><b>Boolean (21)</b>: Requires a {@code value} boolean parameter.
         *               <li><b>Null (22)</b>: Evaluates to null.
         *               <li><b>Signal Value (23)</b>: Requires {@code source} (matching a defined
         *                   collector alias) and {@code field} string parameters to extract metric
         *                   data. May optionally include a {@code query_params} JSON object to pass
         *                   dynamically interpolated context to synchronously polled data sources.
         *               <li><b>Signal Timestamp (24)</b>: Requires a {@code source} string
         *                   parameter to extract the timestamp of a specific collector event.
         *               <li><b>Collections</b>: COLLECTION (25), IN (26), CONTAINS_ANY (27),
         *                   CONTAINS_ALL (28), SIZE (29).
         *               <li><b>Time Bucketing / Sliding Window Aggregations</b>: Evaluates stateful
         *                   logic against its child operands over defined rolling windows.
         *                   Supported numeric types: RATE_OF_CHANGE (30), SLIDING_WINDOW_AVG (31),
         *                   SLIDING_WINDOW_COUNT (32), SLIDING_WINDOW_MAX (33), SLIDING_WINDOW_MIN
         *                   (34), SLIDING_WINDOW_PERCENTILE (35), SLIDING_WINDOW_SUM (36). All
         *                   require {@code duration_ms} and {@code bucket_size_ms} long parameters.
         *                   SLIDING_WINDOW_PERCENTILE additionally requires a {@code percentile}
         *                   double parameter.
         *             </ul>
         *         <li><b>{@code params}</b>: (Optional) A JSON object of scalar properties directly
         *             providing configuration required by the chosen {@code node_type} (as defined
         *             above).
         *         <li><b>{@code children}</b>: (Optional) A JSON array of child logic nodes in the
         *             AST (e.g., the left and right operands of an operator gate, or the nested
         *             child input of an aggregation window). Each element in this array is itself a
         *             JSON object conforming to this exact same {@code logic} node schema, allowing
         *             for deeply nested, recursive evaluation trees.
         *       </ul>
         * </ul>
         *
         * @param config the UTF-8 encoded JSON configuration byte array
         * @return This Builder instance for chaining
         */
        @NonNull
        @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
        @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
        public Builder setConfig(@NonNull byte[] config) {
            Objects.requireNonNull(config, "config cannot be null");
            mConfig = config.clone();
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
                if (mConfig == null || mConfig.length == 0) {
                    throw new IllegalStateException("Config must be set for flexible rules.");
                }
                if (!mIsRuleIdSet) {
                    throw new IllegalStateException("RuleId must be set for flexible rules.");
                }
                if (mRuleCondition != null && !mRuleCondition.isEmpty()) {
                    throw new IllegalArgumentException(
                            "RuleCondition Bundle must not be set for flexible rules.");
                }
            } else {
                if (mRuleCondition == null) {
                    throw new IllegalStateException("RuleCondition Bundle must be set.");
                }
                if (mConfig != null && mConfig.length > 0) {
                    throw new IllegalArgumentException(
                            "Config byte array cannot be set for non-flexible condition types.");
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

            String interfaceName =
                    mRuleCondition.getString(BUNDLE_KEY_CONDITION_BINDER_SPAM_INTERFACE_NAME);
            if (TextUtils.isEmpty(interfaceName)) {
                throw new IllegalArgumentException("Interface name cannot be empty");
            }

            String methodName =
                    mRuleCondition.getString(BUNDLE_KEY_CONDITION_BINDER_SPAM_METHOD_NAME);
            if (TextUtils.isEmpty(methodName)) {
                throw new IllegalArgumentException("Method name cannot be empty");
            }

            if (mRuleCondition.getInt(BUNDLE_KEY_CONDITION_BINDER_SPAM_CALL_LIMIT) <= 0) {
                throw new IllegalArgumentException("Call limit must be greater than 0");
            }

            if (mRuleCondition.getLong(BUNDLE_KEY_CONDITION_BINDER_SPAM_BINDER_CALL_INTERVAL_MILLIS)
                    <= 0) {
                throw new IllegalArgumentException("Interval must be greater than 0");
            }
        }
    }
}
