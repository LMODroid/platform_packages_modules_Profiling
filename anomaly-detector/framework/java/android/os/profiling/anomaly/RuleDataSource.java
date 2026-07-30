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

package android.os.profiling.anomaly;

import static android.os.profiling.anomaly.beta.flags.Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE;

import android.annotation.FlaggedApi;
import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.SystemApi;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.PersistableBundle;

import java.util.Objects;

/**
 * Represents a data source required by a rule in the flexible rule engine.
 *
 * <p>A flexible anomaly rule evaluates conditions based on telemetry streams. A {@code
 * RuleDataSource} informs the engine which specific signal collector it needs to subscribe to in
 * order to receive this data.
 *
 * <p>Data sources operate in one of two modes, determined by {@link #isTrigger()}:
 *
 * <ul>
 *   <li><b>Trigger (Push):</b> The engine listens asynchronously for the collector to emit an
 *       event. When an event is received, it "wakes up" the rule engine and initiates an evaluation
 *       of the Abstract Syntax Tree (AST).
 *   <li><b>Polled (Pull):</b> The collector does not initiate evaluations. Instead, during an AST
 *       evaluation (initiated by a trigger), a specific node may query this collector to pull the
 *       latest state synchronously.
 * </ul>
 *
 * @see Rule.Builder#addDataSource(RuleDataSource)
 */
@SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
@FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
public final class RuleDataSource implements Parcelable {

    private final String mAlias;
    private final String mCollectorName;
    private final boolean mIsTrigger;
    private final PersistableBundle mConfigParams;

    private RuleDataSource(Builder builder) {
        mAlias = builder.mAlias;
        mCollectorName = builder.mCollectorName;
        mIsTrigger = builder.mIsTrigger;
        mConfigParams =
                builder.mConfigParams != null
                        ? new PersistableBundle(builder.mConfigParams)
                        : new PersistableBundle();
    }

    /**
     * Returns the local alias assigned to this data source.
     *
     * <p>The alias acts as a local variable name for this data source within the context of the
     * specific rule. This allows the rule's AST condition tree to reference the data source easily
     * (e.g., using an alias like "app_cpu" or "binder_spam") rather than repeating the fully
     * qualified collector name throughout the tree.
     *
     * @return the string alias
     */
    @NonNull
    public String getAlias() {
        return mAlias;
    }

    /**
     * Returns the system-wide name of the underlying signal collector.
     *
     * <p>This must correspond to a collector that has been registered with the platform's {@code
     * SignalCollectorRegistry} (e.g., "android.statsd.alert"). If the requested collector is not
     * registered when the rule is submitted, the rule will not be activated.
     *
     * @return the fully qualified name of the registered collector
     */
    @NonNull
    public String getCollectorName() {
        return mCollectorName;
    }

    /**
     * Returns whether this data source acts as a trigger for AST evaluation.
     *
     * <p>If true, the rule engine will listen for asynchronous pushes from this collector. When
     * data arrives, it wakes up the rule and evaluates the condition tree. If false, the collector
     * is only ever polled synchronously by the AST during an evaluation cycle initiated by a
     * different trigger.
     *
     * @return true if the source is a trigger (push mode), false if it is polled (pull mode)
     */
    public boolean isTrigger() {
        return mIsTrigger;
    }

    /**
     * Returns the configuration parameters required by the specific signal collector.
     *
     * <p>Different collectors require different configuration parameters to operate correctly. For
     * instance, a generic CPU collector might require a parameter indicating whether to track
     * per-app or system-wide usage. A trigger collector might require a parameter defining its
     * threshold. These parameters are bundled here and passed directly to the collector upon
     * subscription.
     *
     * @return a {@link PersistableBundle} containing the collector-specific configuration
     *     parameters
     */
    @NonNull
    public PersistableBundle getConfigParams() {
        return new PersistableBundle(mConfigParams);
    }

    @Hide
    private RuleDataSource(@NonNull Parcel in) {
        String alias = in.readString();
        mAlias = alias != null ? alias : "";
        String collectorName = in.readString();
        mCollectorName = collectorName != null ? collectorName : "";
        mIsTrigger = in.readBoolean();
        PersistableBundle configParams = in.readPersistableBundle(getClass().getClassLoader());
        mConfigParams = configParams != null ? configParams : new PersistableBundle();
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeString(mAlias);
        dest.writeString(mCollectorName);
        dest.writeBoolean(mIsTrigger);
        dest.writePersistableBundle(mConfigParams);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @NonNull
    public static final Parcelable.Creator<RuleDataSource> CREATOR =
            new Parcelable.Creator<RuleDataSource>() {
                @Override
                public RuleDataSource createFromParcel(Parcel in) {
                    return new RuleDataSource(in);
                }

                @Override
                public RuleDataSource[] newArray(int size) {
                    return new RuleDataSource[size];
                }
            };

    @Override
    @SuppressWarnings({"deprecation"})
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RuleDataSource that = (RuleDataSource) o;
        if (mIsTrigger != that.mIsTrigger) return false;
        if (!Objects.equals(mAlias, that.mAlias)) return false;
        if (!Objects.equals(mCollectorName, that.mCollectorName)) return false;

        return AstNode.persistableBundleEquals(mConfigParams, that.mConfigParams);
    }

    @Override
    @SuppressWarnings({"deprecation"})
    public int hashCode() {
        int result = Objects.hash(mAlias, mCollectorName, mIsTrigger);
        result = 31 * result + AstNode.persistableBundleHashCode(mConfigParams);
        return result;
    }

    /** Builder class for creating {@link RuleDataSource} instances. */
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public static final class Builder {
        private final String mAlias;
        private final String mCollectorName;
        private boolean mIsTrigger;
        private PersistableBundle mConfigParams = new PersistableBundle();

        /**
         * Creates a new Builder for a {@link RuleDataSource}.
         *
         * @param alias the local variable name used by the rule's AST to reference this source
         * @param collectorName the fully qualified name of the registered signal collector
         */
        public Builder(@NonNull String alias, @NonNull String collectorName) {
            Objects.requireNonNull(alias, "alias cannot be null");
            Objects.requireNonNull(collectorName, "collectorName cannot be null");
            mAlias = alias;
            mCollectorName = collectorName;
        }

        /**
         * Sets whether this data source should actively trigger evaluations.
         *
         * <p>If set to true, the engine will listen for data pushes from this collector and run the
         * rule's AST whenever data arrives. If false, the engine will only pull data from this
         * collector when requested by a node inside the AST during an active evaluation.
         *
         * @param isTrigger true to configure as a push trigger, false to configure as a polled
         *     source
         * @return this builder instance for chaining
         */
        @NonNull
        public Builder setTrigger(boolean isTrigger) {
            mIsTrigger = isTrigger;
            return this;
        }

        /**
         * Sets the configuration parameters for the underlying collector.
         *
         * <p>These parameters are passed transparently to the specific signal collector to
         * configure its behavior upon subscription. Note that setting new parameters replaces any
         * previously set parameters on this builder.
         *
         * @param configParams the PersistableBundle containing collector-specific configuration
         * @return this builder instance for chaining
         */
        @NonNull
        public Builder setConfigParams(@NonNull PersistableBundle configParams) {
            Objects.requireNonNull(configParams, "configParams cannot be null");
            mConfigParams = new PersistableBundle(configParams);
            return this;
        }

        /**
         * Builds and returns the immutable {@link RuleDataSource} instance.
         *
         * @return the constructed RuleDataSource
         */
        @NonNull
        public RuleDataSource build() {
            return new RuleDataSource(this);
        }
    }
}
