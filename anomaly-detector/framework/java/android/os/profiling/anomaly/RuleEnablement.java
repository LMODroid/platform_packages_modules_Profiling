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

import java.time.Duration;
import java.util.Objects;

/** Represents a rule that should be enabled when an anomaly is detected. */
@SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
@FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
public final class RuleEnablement implements Parcelable {

    private final long mRuleId;
    private final Duration mTtl;

    /**
     * Creates a new {@link RuleEnablement}.
     *
     * @param ruleId the 64-bit ID of the rule to enable
     * @param ttl the time-to-live for the enabled rule
     */
    public RuleEnablement(long ruleId, @NonNull Duration ttl) {
        Objects.requireNonNull(ttl, "ttl cannot be null");
        mRuleId = ruleId;
        mTtl = ttl;
    }

    /**
     * Returns the 64-bit ID of the rule to enable.
     *
     * @return the rule ID
     * @see Rule#getRuleId()
     */
    public long getRuleId() {
        return mRuleId;
    }

    /**
     * Returns the time-to-live for the enabled rule.
     *
     * @return the TTL
     */
    @NonNull
    public Duration getTtl() {
        return mTtl;
    }

    @Hide
    private RuleEnablement(@NonNull Parcel in) {
        mRuleId = in.readLong();
        mTtl = Duration.ofMillis(in.readLong());
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeLong(mRuleId);
        dest.writeLong(mTtl.toMillis());
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @NonNull
    public static final Parcelable.Creator<RuleEnablement> CREATOR =
            new Parcelable.Creator<RuleEnablement>() {
                @Override
                public RuleEnablement createFromParcel(Parcel in) {
                    return new RuleEnablement(in);
                }

                @Override
                public RuleEnablement[] newArray(int size) {
                    return new RuleEnablement[size];
                }
            };

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RuleEnablement that = (RuleEnablement) o;
        return mRuleId == that.mRuleId && Objects.equals(mTtl, that.mTtl);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mRuleId, mTtl);
    }
}
