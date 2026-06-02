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
import android.annotation.NonNull;
import android.annotation.SystemApi;

import java.time.Duration;

/** Represents a rule that should be enabled when an anomaly is detected. */
@SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
@FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
public final class RuleEnablement extends RuleEnablementInternal {

    /**
     * Creates a new {@link RuleEnablement}.
     *
     * @param ruleId the 64-bit ID of the rule to enable
     * @param ttl the time-to-live for the enabled rule
     */
    public RuleEnablement(long ruleId, @NonNull Duration ttl) {
        super(ruleId, ttl);
    }

    /**
     * Returns the 64-bit ID of the rule to enable.
     *
     * @return the rule ID
     * @see Rule#getRuleId()
     */
    @Override
    public long getRuleId() {
        return super.getRuleId();
    }

    /**
     * Returns the time-to-live for the enabled rule.
     *
     * @return the TTL
     */
    @NonNull
    @Override
    public Duration getTtl() {
        return super.getTtl();
    }
}
