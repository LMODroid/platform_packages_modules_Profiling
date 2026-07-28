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

import android.os.profiling.ProcessMap;
import android.util.ArrayMap;
import android.util.SparseArray;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Tests for {@link ProcessMap}. */
@RunWith(AndroidJUnit4.class)
public class ProcessMapTests {

    private ProcessMap<String> mProcessMap;

    @Before
    public void setUp() {
        mProcessMap = new ProcessMap<>();
    }

    @Test
    public void testPutAndGet() {
        mProcessMap.put("proc1", 1001, "val1");
        mProcessMap.put("proc1", 1002, "val2");
        mProcessMap.put("proc2", 1001, "val3");

        assertThat(mProcessMap.get("proc1", 1001)).isEqualTo("val1");
        assertThat(mProcessMap.get("proc1", 1002)).isEqualTo("val2");
        assertThat(mProcessMap.get("proc2", 1001)).isEqualTo("val3");
        assertThat(mProcessMap.get("proc1", 1003)).isNull();
        assertThat(mProcessMap.get("proc3", 1001)).isNull();
    }

    @Test
    public void testRemove() {
        mProcessMap.put("proc1", 1001, "val1");
        mProcessMap.put("proc1", 1002, "val2");

        assertThat(mProcessMap.remove("proc1", 1003)).isFalse();
        assertThat(mProcessMap.remove("proc2", 1001)).isFalse();

        assertThat(mProcessMap.remove("proc1", 1001)).isTrue();
        assertThat(mProcessMap.get("proc1", 1001)).isNull();
        assertThat(mProcessMap.get("proc1", 1002)).isEqualTo("val2");
        assertThat(mProcessMap.size()).isEqualTo(1);

        assertThat(mProcessMap.remove("proc1", 1002)).isTrue();
        assertThat(mProcessMap.get("proc1", 1002)).isNull();
        assertThat(mProcessMap.size()).isEqualTo(0);
    }

    @Test
    public void testGetMap() {
        mProcessMap.put("proc1", 1001, "val1");

        ArrayMap<String, SparseArray<String>> map = mProcessMap.getMap();
        assertThat(map).isNotNull();
        assertThat(map.size()).isEqualTo(1);
        assertThat(map.get("proc1")).isNotNull();
        assertThat(map.get("proc1").get(1001)).isEqualTo("val1");
    }

    @Test
    public void testRemoveProcessName() {
        mProcessMap.put("proc1", 1001, "val1");
        mProcessMap.put("proc1", 1002, "val2");
        mProcessMap.put("proc2", 1001, "val3");

        assertThat(mProcessMap.remove("nonexistent")).isFalse();
        assertThat(mProcessMap.remove("proc1")).isTrue();
        assertThat(mProcessMap.get("proc1", 1001)).isNull();
        assertThat(mProcessMap.get("proc1", 1002)).isNull();
        assertThat(mProcessMap.size()).isEqualTo(1);
    }

    @Test
    public void testRemoveUid() {
        mProcessMap.put("proc1", 1001, "val1");
        mProcessMap.put("proc1", 1002, "val2");
        mProcessMap.put("proc2", 1001, "val3");

        assertThat(mProcessMap.removeUid(9999)).isFalse();
        assertThat(mProcessMap.removeUid(1001)).isTrue();

        assertThat(mProcessMap.get("proc1", 1001)).isNull();
        assertThat(mProcessMap.get("proc2", 1001)).isNull();
        assertThat(mProcessMap.get("proc1", 1002)).isEqualTo("val2");
        assertThat(mProcessMap.size()).isEqualTo(1);
    }

    @Test
    public void testClearAndIsEmpty() {
        assertThat(mProcessMap.isEmpty()).isTrue();

        mProcessMap.put("proc1", 1001, "val1");
        assertThat(mProcessMap.isEmpty()).isFalse();

        mProcessMap.clear();
        assertThat(mProcessMap.isEmpty()).isTrue();
        assertThat(mProcessMap.size()).isEqualTo(0);
    }

    @Test
    public void testSize() {
        assertThat(mProcessMap.size()).isEqualTo(0);

        mProcessMap.put("proc1", 1001, "val1");
        assertThat(mProcessMap.size()).isEqualTo(1);

        mProcessMap.put("proc1", 1002, "val2");
        assertThat(mProcessMap.size()).isEqualTo(1);

        mProcessMap.put("proc2", 1001, "val3");
        assertThat(mProcessMap.size()).isEqualTo(2);
    }
}
