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

package com.android.os.profiling.anomaly.collector.statsd;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.os.BaseBundle;
import android.os.Bundle;
import android.os.PersistableBundle;

import com.android.os.profiling.anomaly.core.RuleDataSource;

import java.util.Arrays;
import java.util.Objects;

/**
 * Configuration for collecting StatsD pushed atoms in the flexible rule engine.
 *
 * <p>This class extracts and encapsulates target atom IDs from the configuration bundle provided by
 * a {@link RuleDataSource}.
 */
@Hide
public final class StatsdAtomConfig {
    /**
     * The list of atoms to enable in this rule. Multiple rules can ask for the same atom, and will
     * get callbacks when the atom is received - statsd uses a single merged list.
     *
     * <p>Passing an empty list will not result in a subscription - the config may pass other
     * options in the future, like metrics.
     */
    public static final String KEY_ATOM_IDS = "atom_ids";

    private final int[] mAtomIds;

    /**
     * Constructs a {@link StatsdAtomConfig} from the given parameters bundle.
     *
     * @param params bundle containing the configuration parameters
     */
    public StatsdAtomConfig(@NonNull BaseBundle params) {
        Objects.requireNonNull(params, "params cannot be null");
        int[] atomIds = params.getIntArray(KEY_ATOM_IDS);
        mAtomIds = atomIds != null ? Arrays.copyOf(atomIds, atomIds.length) : new int[0];
    }

    /**
     * Returns the configured target atom IDs.
     *
     * @return a copy of the target atom IDs array
     */
    @NonNull
    public int[] getAtomIds() {
        return Arrays.copyOf(mAtomIds, mAtomIds.length);
    }

    /**
     * Creates a configuration {@link Bundle} containing the specified atom IDs.
     *
     * @param atomIds target atom IDs to include in the configuration
     * @return a new bundle containing the atom IDs parameter
     */
    @NonNull
    public static Bundle createBundle(@NonNull int[] atomIds) {
        Objects.requireNonNull(atomIds, "atomIds cannot be null");
        Bundle bundle = new Bundle();
        bundle.putIntArray(KEY_ATOM_IDS, atomIds);
        return bundle;
    }

    /**
     * Creates a configuration {@link PersistableBundle} containing the specified atom IDs.
     *
     * @param atomIds target atom IDs to include in the configuration
     * @return a new persistable bundle containing the atom IDs parameter
     */
    @NonNull
    public static PersistableBundle createPersistableBundle(@NonNull int[] atomIds) {
        Objects.requireNonNull(atomIds, "atomIds cannot be null");
        PersistableBundle bundle = new PersistableBundle();
        bundle.putIntArray(KEY_ATOM_IDS, atomIds);
        return bundle;
    }
}
