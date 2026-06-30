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

import android.annotation.Hide;
import android.annotation.NonNull;

import java.time.Duration;
import java.util.Objects;

/** Internal representation of a rule enablement configuration. */
@Hide
public class RuleEnablementInternal {
    private final long mRuleId;
    private final Duration mTtl;

    public RuleEnablementInternal(long ruleId, @NonNull Duration ttl) {
        Objects.requireNonNull(ttl, "ttl cannot be null");
        mRuleId = ruleId;
        mTtl = ttl;
    }

    public long getRuleId() {
        return mRuleId;
    }

    @NonNull
    public Duration getTtl() {
        return mTtl;
    }

    /*
     * "EqualsGetClass" suppression: The API class RuleEnablement
     * (which extends RuleEnablementInternal)
     * is final and adds no state, but semantically, we want to maintain a strict type equality to
     * distinguish internal objects from API objects.
     */
    @Override
    @SuppressWarnings({"EqualsGetClass"})
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RuleEnablementInternal that = (RuleEnablementInternal) o;
        return mRuleId == that.mRuleId && Objects.equals(mTtl, that.mTtl);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mRuleId, mTtl);
    }
}
