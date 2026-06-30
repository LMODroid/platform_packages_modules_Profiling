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
import android.os.PersistableBundle;

import java.util.Arrays;
import java.util.Objects;

/** Internal representation of a data source required by a rule. */
@Hide
public class RuleDataSourceInternal {
    private final String mAlias;
    private final String mCollectorName;
    private final boolean mIsTrigger;
    private final PersistableBundle mConfigParams;

    public RuleDataSourceInternal(
            String alias, String collectorName, boolean isTrigger, PersistableBundle configParams) {
        mAlias = Objects.requireNonNull(alias);
        mCollectorName = Objects.requireNonNull(collectorName);
        mIsTrigger = isTrigger;
        mConfigParams =
                configParams != null
                        ? new PersistableBundle(configParams)
                        : new PersistableBundle();
    }

    public String getAlias() {
        return mAlias;
    }

    public String getCollectorName() {
        return mCollectorName;
    }

    public boolean isTrigger() {
        return mIsTrigger;
    }

    public PersistableBundle getConfigParams() {
        return new PersistableBundle(mConfigParams);
    }

    /*
     * "deprecation" suppression: PersistableBundle.get(String) is deprecated, but used here for
     * generic key-value comparison across different types.
     * "EqualsGetClass" suppression: The API class RuleDataSource
     * (which extends RuleDataSourceInternal)
     * is final and adds no state, but semantically, we want to maintain a strict type equality to
     * distinguish internal objects from API objects.
     */
    @Override
    @SuppressWarnings({"deprecation", "EqualsGetClass"})
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RuleDataSourceInternal that = (RuleDataSourceInternal) o;
        if (mIsTrigger != that.mIsTrigger) return false;
        if (!Objects.equals(mAlias, that.mAlias)) return false;
        if (!Objects.equals(mCollectorName, that.mCollectorName)) return false;

        if (mConfigParams.size() != that.mConfigParams.size()) {
            return false;
        }
        for (String key : mConfigParams.keySet()) {
            if (!that.mConfigParams.containsKey(key)) {
                return false;
            }
            if (!Objects.deepEquals(mConfigParams.get(key), that.mConfigParams.get(key))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(mAlias, mCollectorName, mIsTrigger);
        int bundleHash = 0;
        for (String key : mConfigParams.keySet()) {
            Object value = mConfigParams.get(key);
            bundleHash += Objects.hash(key, Arrays.deepHashCode(new Object[] {value}));
        }
        result = 31 * result + bundleHash;
        return result;
    }
}
