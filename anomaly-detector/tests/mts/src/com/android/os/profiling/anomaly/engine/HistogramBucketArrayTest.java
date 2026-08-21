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

package com.android.os.profiling.anomaly.engine;

import static org.junit.Assert.assertEquals;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class HistogramBucketArrayTest {

    @Test
    public void shouldPercentile() {
        HistogramBucketArray array = new HistogramBucketArray(10000, 1000);

        for (int i = 1; i <= 100; i++) {
            array.add(1000, i);
        }

        assertEquals(50.0, array.percentile(2000, 50.0), 0.001);
        assertEquals(99.0, array.percentile(2000, 99.0), 0.001);
        assertEquals(100.0, array.percentile(2000, 100.0), 0.001);
    }

    @Test
    public void shouldExpiration() {
        HistogramBucketArray array = new HistogramBucketArray(10000, 1000);

        array.add(1000, 10.0);
        array.add(2000, 20.0);
        array.add(11000, 30.0); // This expires the 1000 ms bucket

        // Only 20.0 and 30.0 are left
        assertEquals(30.0, array.percentile(11000, 99.0), 0.001);
        assertEquals(20.0, array.percentile(11000, 10.0), 0.001);
    }

    @Test
    public void shouldNegativeTimestamps() {
        HistogramBucketArray array = new HistogramBucketArray(10000, 1000);

        array.add(-1500, 10.0);
        array.add(-500, 20.0);

        // Window from -10000 to 0. Both buckets (-2000 and -1000) are <= 0
        assertEquals(10.0, array.percentile(0, 10.0), 0.001);
        assertEquals(20.0, array.percentile(0, 90.0), 0.001);

        // Window from -1500 to 8500. Cutoff is -1500.
        // The bucket for -1500 starts at -2000.
        // -2000 + 1000 = -1000. -1000 > -1500 (True).
        assertEquals(20.0, array.percentile(8500, 10.0), 0.001);
    }

    @Test
    public void shouldStaleOutOfOrderEventsIgnored() {
        HistogramBucketArray array = new HistogramBucketArray(10000, 1000);

        array.add(20000, 10.0);
        array.add(1000, 50.0); // Stale

        assertEquals(10.0, array.percentile(21000, 99.0), 0.001);
        assertEquals(10.0, array.percentile(21000, 1.0), 0.001);
    }

    @Test
    public void shouldExactCutoffBounds() {
        HistogramBucketArray array = new HistogramBucketArray(10000, 1000);

        array.add(1000, 10.0);
        array.add(2000, 20.0);

        // 1000 bucket excluded at cutoff 2000
        assertEquals(20.0, array.percentile(11000, 50.0), 0.001);
    }

    @Test
    public void add_exceedsHundredDistinct_routesToClosestNeighbor() {
        HistogramBucketArray array = new HistogramBucketArray(1000L, 1000L);
        for (int i = 0; i < 110; i++) {
            array.add(100L, i * 1.5);
        }
        assertEquals(82.5, array.percentile(999L, 50.0), 2.0);
    }

    @Test
    public void add_floorCeilingFallbacks() {
        HistogramBucketArray array = new HistogramBucketArray(1000L, 1000L);
        for (int i = 0; i < 100; i++) {
            array.add(100L, i * 10.0);
        }
        array.add(100L, -50.0);
        array.add(100L, 2000.0);
        assertEquals(500.0, array.percentile(999L, 50.0), 10.0);
    }
}
