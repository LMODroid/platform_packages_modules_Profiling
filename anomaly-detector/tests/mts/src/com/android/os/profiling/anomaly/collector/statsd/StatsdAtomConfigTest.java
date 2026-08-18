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

import static com.google.common.truth.Truth.assertThat;

import android.os.Bundle;
import android.os.PersistableBundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class StatsdAtomConfigTest {
    private static final int ATOM_ID = 10001;

    @Test
    public void createBundle_success() {
        Bundle bundle = StatsdAtomConfig.createBundle(ATOM_ID);
        assertThat(bundle.getInt(StatsdAtomConfig.KEY_ATOM_ID)).isEqualTo(ATOM_ID);
        assertThat(bundle.containsKey(StatsdAtomConfig.KEY_UID_FIELD)).isFalse();

        StatsdAtomConfig config = new StatsdAtomConfig(bundle);
        assertThat(config.getAtomId()).isEqualTo(ATOM_ID);
        assertThat(config.getUidField()).isEqualTo(StatsdAtomConfig.INVALID_UID_FIELD);
    }

    @Test
    public void createBundle_withUidField_success() {
        Bundle bundle = StatsdAtomConfig.createBundle(ATOM_ID, 2);
        assertThat(bundle.getInt(StatsdAtomConfig.KEY_ATOM_ID)).isEqualTo(ATOM_ID);
        assertThat(bundle.getInt(StatsdAtomConfig.KEY_UID_FIELD)).isEqualTo(2);

        StatsdAtomConfig config = new StatsdAtomConfig(bundle);
        assertThat(config.getAtomId()).isEqualTo(ATOM_ID);
        assertThat(config.getUidField()).isEqualTo(2);
    }

    @Test
    public void createPersistableBundle_success() {
        PersistableBundle bundle = StatsdAtomConfig.createPersistableBundle(ATOM_ID);
        assertThat(bundle.getInt(StatsdAtomConfig.KEY_ATOM_ID)).isEqualTo(ATOM_ID);
        assertThat(bundle.containsKey(StatsdAtomConfig.KEY_UID_FIELD)).isFalse();

        StatsdAtomConfig config = new StatsdAtomConfig(bundle);
        assertThat(config.getAtomId()).isEqualTo(ATOM_ID);
        assertThat(config.getUidField()).isEqualTo(StatsdAtomConfig.INVALID_UID_FIELD);
    }

    @Test
    public void createPersistableBundle_withUidField_success() {
        PersistableBundle bundle = StatsdAtomConfig.createPersistableBundle(ATOM_ID, 3);
        assertThat(bundle.getInt(StatsdAtomConfig.KEY_ATOM_ID)).isEqualTo(ATOM_ID);
        assertThat(bundle.getInt(StatsdAtomConfig.KEY_UID_FIELD)).isEqualTo(3);

        StatsdAtomConfig config = new StatsdAtomConfig(bundle);
        assertThat(config.getAtomId()).isEqualTo(ATOM_ID);
        assertThat(config.getUidField()).isEqualTo(3);
    }

    @Test
    public void emptyBundle_defaultsToInvalidValues() {
        Bundle emptyBundle = new Bundle();
        StatsdAtomConfig config = new StatsdAtomConfig(emptyBundle);
        assertThat(config.getAtomId()).isEqualTo(StatsdAtomConfig.INVALID_ATOM_ID);
        assertThat(config.getUidField()).isEqualTo(StatsdAtomConfig.INVALID_UID_FIELD);
    }
}

