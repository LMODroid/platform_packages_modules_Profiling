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

import java.util.Objects;

/**
 * Configuration for collecting StatsD pushed atoms in the flexible rule engine.
 *
 * <p>This class extracts and encapsulates the target atom ID and optional UID proto field number
 * from the configuration bundle provided by a {@link RuleDataSource}. Note that the UID field
 * number represents the protobuf field index (tag) within the atom definition that holds the UID,
 * not the actual UID value itself.
 */
@Hide
public final class StatsdAtomConfig {
    /**
     * Key containing the target atom ID to enable in this rule.
     *
     * <p>Note: Rules that need multiple atoms are not currently supported.
     */
    public static final String KEY_ATOM_ID = "atom_id";

    /**
     * Key containing the proto field number (tag) within the atom message from which to extract
     * the attributed UID. This specifies the field index in the atom definition, not an actual UID
     * value.
     */
    public static final String KEY_UID_FIELD = "uid_field";

    /** Sentinel value representing an unconfigured or invalid atom ID. */
    public static final int INVALID_ATOM_ID = 0;

    /**
     * Sentinel value representing an unconfigured or invalid UID field number (0 indicates no
     * field index is configured, aligned with proto3 default values).
     */
    public static final int INVALID_UID_FIELD = 0;

    private final int mAtomId;
    private final int mUidField;

    /**
     * Constructs a {@link StatsdAtomConfig} from the given parameters bundle.
     *
     * @param params bundle containing the configuration parameters
     */
    public StatsdAtomConfig(@NonNull BaseBundle params) {
        Objects.requireNonNull(params, "params cannot be null");
        mAtomId = params.getInt(KEY_ATOM_ID, INVALID_ATOM_ID);
        mUidField = params.getInt(KEY_UID_FIELD, INVALID_UID_FIELD);
    }

    /**
     * Returns the configured target atom ID.
     *
     * @return the target atom ID, or {@link #INVALID_ATOM_ID} if not configured
     */
    public int getAtomId() {
        return mAtomId;
    }

    /**
     * Returns the configured UID proto field number (tag).
     *
     * <p>This represents the field index within the atom definition, not an actual UID value.
     *
     * @return the UID field number, or {@link #INVALID_UID_FIELD} if not configured
     */
    public int getUidField() {
        return mUidField;
    }

    /**
     * Creates a configuration {@link Bundle} containing the specified atom ID.
     *
     * @param atomId target atom ID to include in the configuration
     * @return a new bundle containing the atom ID parameter
     */
    @NonNull
    public static Bundle createBundle(int atomId) {
        return createBundle(atomId, INVALID_UID_FIELD);
    }

    /**
     * Creates a configuration {@link Bundle} containing the specified atom ID and UID field number.
     *
     * @param atomId target atom ID to include in the configuration
     * @param uidField proto field number (tag) within the atom to extract as the attributed UID
     *     (not the actual UID value itself)
     * @return a new bundle containing the configuration parameters
     */
    @NonNull
    public static Bundle createBundle(int atomId, int uidField) {
        Bundle bundle = new Bundle();
        bundle.putInt(KEY_ATOM_ID, atomId);
        if (uidField != INVALID_UID_FIELD) {
            bundle.putInt(KEY_UID_FIELD, uidField);
        }
        return bundle;
    }

    /**
     * Creates a configuration {@link PersistableBundle} containing the specified atom ID.
     *
     * @param atomId target atom ID to include in the configuration
     * @return a new persistable bundle containing the atom ID parameter
     */
    @NonNull
    public static PersistableBundle createPersistableBundle(int atomId) {
        return createPersistableBundle(atomId, INVALID_UID_FIELD);
    }

    /**
     * Creates a configuration {@link PersistableBundle} containing the specified atom ID and UID
     * field number.
     *
     * @param atomId target atom ID to include in the configuration
     * @param uidField proto field number (tag) within the atom to extract as the attributed UID
     *     (not the actual UID value itself)
     * @return a new persistable bundle containing the configuration parameters
     */
    @NonNull
    public static PersistableBundle createPersistableBundle(int atomId, int uidField) {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt(KEY_ATOM_ID, atomId);
        if (uidField != INVALID_UID_FIELD) {
            bundle.putInt(KEY_UID_FIELD, uidField);
        }
        return bundle;
    }
}

