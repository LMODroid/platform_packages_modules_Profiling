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
public class TimeBucketArrayTest {

    @Test
    public void shouldSumAndCount() {
        // duration: 10s, bucket size: 1s
        TimeBucketArray array = new TimeBucketArray(10000, 1000);

        array.add(1000, 5.0);
        array.add(1500, 5.0); // Same bucket (1000-1999)
        array.add(5000, 10.0); // Another bucket

        assertEquals(20.0, array.sum(6000), 0.001);
        assertEquals(3, array.count(6000));
        assertEquals(20.0 / 3, array.avg(6000), 0.001);
    }

    @Test
    public void shouldWindowExpiration() {
        TimeBucketArray array = new TimeBucketArray(10000, 1000);

        array.add(1000, 5.0);
        array.add(1500, 5.0);

        // This is at 12000. Window is [2000, 12000]. The 1000-1999 bucket is old (bucket start 1000
        // < 2000).
        // Wait, cutoffMs is 12000 - 10000 = 2000. bucketStartMs must be >= 2000.
        // So the first bucket is excluded.
        array.add(12000, 10.0);

        assertEquals(10.0, array.sum(12000), 0.001);
        assertEquals(1, array.count(12000));
    }

    @Test
    public void shouldMinMax() {
        TimeBucketArray array = new TimeBucketArray(10000, 1000);

        array.add(1000, 5.0);
        array.add(1500, 2.0);
        array.add(5000, 10.0);
        array.add(5500, 8.0);

        assertEquals(2.0, array.min(6000), 0.001);
        assertEquals(10.0, array.max(6000), 0.001);

        // Expire the first bucket
        array.add(12000, 9.0);
        assertEquals(8.0, array.min(12000), 0.001);
        assertEquals(10.0, array.max(12000), 0.001);
    }

    @Test
    public void shouldRateOfChange() {
        TimeBucketArray array = new TimeBucketArray(10000, 1000);

        array.add(1000, 10.0); // oldest
        array.add(2000, 20.0);
        array.add(5000, 50.0); // newest

        // delta V = 40, delta T = 4000. Rate = 40 / 4000 = 0.01 per ms
        assertEquals(0.01, array.rateOfChange(6000), 0.001);
    }

    @Test
    public void shouldNegativeTimestamps() {
        TimeBucketArray array = new TimeBucketArray(10000, 1000);

        // Add events at negative timestamps
        array.add(-1500, 10.0); // Goes to bucket [-2000, -1001]
        array.add(-500, 20.0); // Goes to bucket [-1000, -1]

        // Window from -10000 to 0. Both buckets (-2000 and -1000) are <= 0
        assertEquals(30.0, array.sum(0), 0.001);

        // Window from -1500 to 8500. Cutoff is -1500.
        // The bucket for -1500 starts at -2000.
        // -2000 + 1000 = -1000. -1000 > -1500 (True).
        assertEquals(20.0, array.sum(8500), 0.001);
    }

    @Test
    public void shouldStaleOutOfOrderEventsIgnored() {
        TimeBucketArray array = new TimeBucketArray(10000, 1000);

        // Active window advances to 20000
        array.add(20000, 10.0);
        // This causes buckets < 10000 to be logically "expired" if we were querying,
        // but physically they might be overwritten.

        // Add an event way in the past that maps to the same index as the 20000 bucket or a newly
        // active one
        array.add(1000, 50.0); // 1000 index overlaps with 12000 if 11 buckets.

        // The stale event should be dropped.
        // Sum from window [11000, 21000] should only be 10.0.
        assertEquals(10.0, array.sum(21000), 0.001);
    }

    @Test
    public void shouldExactCutoffBounds() {
        TimeBucketArray array = new TimeBucketArray(10000, 1000);

        array.add(1000, 10.0); // Bucket [1000, 1999]
        array.add(2000, 20.0); // Bucket [2000, 2999]

        // Cutoff is exactly 1000.
        // Bucket [1000, 1999] ends at 2000. 1000 > 1000 is false. Excluded.
        // Bucket [2000, 2999] ends at 3000. 2000 > 1000 is true. Included.
        assertEquals(20.0, array.sum(11000), 0.001);
    }

    @Test
    public void add_staleEventBeforeBucketStart_isIgnored() {
        TimeBucketArray array = new TimeBucketArray(3000L, 1000L);
        array.add(5000L, 1.0);
        array.add(100L, 1.0);
        assertEquals(1.0, array.sum(5000L), 0.001);
    }
}
