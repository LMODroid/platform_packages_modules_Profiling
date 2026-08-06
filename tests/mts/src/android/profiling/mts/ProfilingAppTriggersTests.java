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

package android.profiling.mts;

import static com.google.common.truth.Truth.assertThat;

import android.content.Context;
import android.os.ProfilingTrigger;
import android.os.profiling.ProcessMap;
import android.os.profiling.ProfilingAppTriggers;
import android.os.profiling.ProfilingTriggerData;
import android.util.SparseArray;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.runner.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/** Tests for {@link ProfilingAppTriggers}. */
@RunWith(AndroidJUnit4.class)
public class ProfilingAppTriggersTests {

    private File mTestFile;

    private ProfilingAppTriggers mTriggerMap;
    private static final int UID_1 = 10001;
    private static final int UID_2 = 10002;
    private static final String PKG_1 = "pkg1";
    private static final String PKG_2 = "pkg2";

    @Before
    public void setUp() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        mTestFile = new File(context.getCacheDir(), "test_triggers.pb");
        if (mTestFile.exists()) {
            mTestFile.delete();
        }
        mTriggerMap = new ProfilingAppTriggers(mTestFile);
    }

    @After
    public void tearDown() {
        if (mTestFile != null && mTestFile.exists()) {
            mTestFile.delete();
        }
    }

    private ProfilingTriggerData createTrigger(int uid, String packageName, int type) {
        return new ProfilingTriggerData(uid, packageName, type, 0);
    }

    @Test
    public void testAddTrigger() {
        ProfilingTriggerData trigger =
                createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_ANR);
        mTriggerMap.addTrigger(trigger);

        assertThat(mTriggerMap.size()).isEqualTo(1);

        ProfilingTriggerData copy =
                mTriggerMap.getTrigger(PKG_1, UID_1, ProfilingTrigger.TRIGGER_TYPE_ANR);
        assertThat(copy).isNotNull();
        assertThat(copy.getPackageName()).isEqualTo(PKG_1);
        assertThat(copy.getUid()).isEqualTo(UID_1);
    }

    @Test
    public void testRemoveTrigger() {
        ProfilingTriggerData trigger1 =
                createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_ANR);
        ProfilingTriggerData trigger2 =
                createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN);
        mTriggerMap.addTrigger(trigger1);
        mTriggerMap.addTrigger(trigger2);

        assertThat(mTriggerMap.removeTrigger(PKG_1, UID_1, ProfilingTrigger.TRIGGER_TYPE_ANR))
                .isTrue();
        assertThat(mTriggerMap.size()).isEqualTo(1);
        assertThat(mTriggerMap.getTrigger(PKG_1, UID_1, ProfilingTrigger.TRIGGER_TYPE_ANR))
                .isNull();
        assertThat(
                        mTriggerMap.getTrigger(
                                PKG_1, UID_1, ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN))
                .isNotNull();
    }

    @Test
    public void testRemovePackageUid() {
        mTriggerMap.addTrigger(createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_ANR));
        mTriggerMap.addTrigger(
                createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN));
        mTriggerMap.addTrigger(createTrigger(UID_2, PKG_2, ProfilingTrigger.TRIGGER_TYPE_ANR));

        mTriggerMap.remove(PKG_1, UID_1);
        assertThat(mTriggerMap.size()).isEqualTo(1); // Only PKG_2, UID_2 remains
        assertThat(mTriggerMap.getTrigger(PKG_1, UID_1, ProfilingTrigger.TRIGGER_TYPE_ANR))
                .isNull();
    }

    @Test
    public void testRemoveUid() {
        mTriggerMap.addTrigger(createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_ANR));
        mTriggerMap.addTrigger(createTrigger(UID_2, PKG_2, ProfilingTrigger.TRIGGER_TYPE_ANR));

        mTriggerMap.removeUid(UID_1);
        assertThat(mTriggerMap.size()).isEqualTo(1);
        assertThat(mTriggerMap.getTrigger(PKG_1, UID_1, ProfilingTrigger.TRIGGER_TYPE_ANR))
                .isNull();
    }

    @Test
    public void testClear() {
        mTriggerMap.addTrigger(createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_ANR));

        mTriggerMap.clear();
        assertThat(mTriggerMap.size()).isEqualTo(0);
    }

    @Test
    public void testUpdateLastTriggeredTime() {
        ProfilingTriggerData trigger =
                createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_ANR);
        mTriggerMap.addTrigger(trigger);

        mTriggerMap.updateLastTriggeredTime(PKG_1, UID_1, ProfilingTrigger.TRIGGER_TYPE_ANR, 1000L);

        ProfilingTriggerData copy =
                mTriggerMap.getTrigger(PKG_1, UID_1, ProfilingTrigger.TRIGGER_TYPE_ANR);
        assertThat(copy.getLastTriggeredTimeMs()).isEqualTo(1000L);
    }

    @Test
    public void testMapCopy_isDeepAndIndependent() {
        ProfilingTriggerData trigger =
                createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_ANR);
        mTriggerMap.addTrigger(trigger);

        ProcessMap<SparseArray<ProfilingTriggerData>> copyMap = mTriggerMap.getMapCopy();
        assertThat(copyMap).isNotNull();
        assertThat(copyMap.getMap().containsKey(PKG_1)).isTrue();

        // Mutate original store
        mTriggerMap.clear();
        assertThat(mTriggerMap.size()).isEqualTo(0);

        // Verify copy map remains unchanged
        assertThat(copyMap.getMap().containsKey(PKG_1)).isTrue();
        SparseArray<SparseArray<ProfilingTriggerData>> uidMap = copyMap.getMap().get(PKG_1);
        assertThat(uidMap).isNotNull();
        assertThat(uidMap.get(UID_1)).isNotNull();
    }

    @Test
    public void testPersistAndLoad() {
        ProfilingTriggerData trigger =
                createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_ANR);
        trigger.setLastTriggeredTimeMs(500L);
        mTriggerMap.addTrigger(trigger);

        mTriggerMap.persistToDisk();
        assertThat(mTestFile.exists()).isTrue();

        ProfilingAppTriggers newMap = new ProfilingAppTriggers(mTestFile);
        newMap.loadFromDisk();

        assertThat(newMap.size()).isEqualTo(1);
        ProfilingTriggerData loaded =
                newMap.getTrigger(PKG_1, UID_1, ProfilingTrigger.TRIGGER_TYPE_ANR);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getLastTriggeredTimeMs()).isEqualTo(500L);
    }

    @Test
    public void testLoadCorruptFileDeletesIt() throws Exception {
        mTestFile.createNewFile();
        java.io.FileOutputStream out = new java.io.FileOutputStream(mTestFile);
        out.write("corrupt data".getBytes());
        out.close();

        mTriggerMap.loadFromDisk();
        assertThat(mTriggerMap.size()).isEqualTo(0);
        assertThat(mTestFile.exists()).isFalse();
    }

    @Test
    public void testGetMapCopy_returnsIndependentDeepCopy() {
        ProfilingTriggerData trigger =
                createTrigger(UID_1, PKG_1, ProfilingTrigger.TRIGGER_TYPE_ANR);
        mTriggerMap.addTrigger(trigger);

        ProcessMap<SparseArray<ProfilingTriggerData>> copy = mTriggerMap.getMapCopy();
        copy.getMap().get(PKG_1).clear();

        // Ensure original map was not modified by changes to the copy
        assertThat(mTriggerMap.getTriggerCount(PKG_1, UID_1)).isEqualTo(1);
    }
}
