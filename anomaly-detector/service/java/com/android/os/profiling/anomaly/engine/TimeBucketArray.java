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

import android.annotation.Hide;

/** Represents a bounded array of time buckets for aggregations. */
@Hide
public final class TimeBucketArray {
    private final long mDurationMs;
    private final long mBucketSizeMs;
    private final int mNumBuckets;
    private final TimeBucket[] mBuckets;

    private static class TimeBucket {
        long mBucketStartMs = Long.MIN_VALUE;
        double mSum = 0;
        long mCount = 0;
        double mMin = Double.MAX_VALUE;
        double mMax = -Double.MAX_VALUE;

        long mOldestTimestampMs = Long.MAX_VALUE;
        double mOldestValue = 0;
        long mNewestTimestampMs = Long.MIN_VALUE;
        double mNewestValue = 0;

        void reset(long startMs) {
            mBucketStartMs = startMs;
            mSum = 0;
            mCount = 0;
            mMin = Double.MAX_VALUE;
            mMax = -Double.MAX_VALUE;
            mOldestTimestampMs = Long.MAX_VALUE;
            mOldestValue = 0;
            mNewestTimestampMs = Long.MIN_VALUE;
            mNewestValue = 0;
        }

        void add(long timestampMs, double value) {
            mSum += value;
            mCount++;
            if (value < mMin) mMin = value;
            if (value > mMax) mMax = value;
            if (timestampMs < mOldestTimestampMs) {
                mOldestTimestampMs = timestampMs;
                mOldestValue = value;
            }
            if (timestampMs >= mNewestTimestampMs) {
                mNewestTimestampMs = timestampMs;
                mNewestValue = value;
            }
        }
    }

    public TimeBucketArray(long durationMs, long bucketSizeMs) {
        if (durationMs <= 0 || bucketSizeMs <= 0) {
            throw new IllegalArgumentException("durationMs and bucketSizeMs must be > 0");
        }
        mDurationMs = durationMs;
        mBucketSizeMs = bucketSizeMs;
        mNumBuckets = (int) Math.ceil((double) durationMs / bucketSizeMs) + 1;
        mBuckets = new TimeBucket[mNumBuckets];
        for (int i = 0; i < mNumBuckets; i++) {
            mBuckets[i] = new TimeBucket();
        }
    }

    private long mCurrentTimestampMs = Long.MIN_VALUE;

    /** Add */
    public void add(long timestampMs, double value) {
        mCurrentTimestampMs = Math.max(mCurrentTimestampMs, timestampMs);
        long bucketStartMs = timestampMs - Math.floorMod(timestampMs, mBucketSizeMs);

        long cutoffMs = mCurrentTimestampMs - mDurationMs;
        if (bucketStartMs <= cutoffMs) {
            return; // Ignore stale event that falls outside the active window
        }

        int index = Math.floorMod((int) (bucketStartMs / mBucketSizeMs), mNumBuckets);
        TimeBucket bucket = mBuckets[index];
        if (bucket.mBucketStartMs != bucketStartMs) {
            bucket.reset(bucketStartMs);
        }
        bucket.add(timestampMs, value);
    }

    /** Sum */
    public double sum(long currentTimestampMs) {
        long cutoffMs = currentTimestampMs - mDurationMs;
        double total = 0;
        for (TimeBucket bucket : mBuckets) {
            if (bucket.mBucketStartMs > cutoffMs && bucket.mBucketStartMs <= currentTimestampMs) {
                total += bucket.mSum;
            }
        }
        return total;
    }

    /** Count */
    public long count(long currentTimestampMs) {
        long cutoffMs = currentTimestampMs - mDurationMs;
        long total = 0;
        for (TimeBucket bucket : mBuckets) {
            if (bucket.mBucketStartMs > cutoffMs && bucket.mBucketStartMs <= currentTimestampMs) {
                total += bucket.mCount;
            }
        }
        return total;
    }

    /** Avg */
    public double avg(long currentTimestampMs) {
        long c = count(currentTimestampMs);
        return c == 0 ? 0 : sum(currentTimestampMs) / c;
    }

    /** Max */
    public double max(long currentTimestampMs) {
        long cutoffMs = currentTimestampMs - mDurationMs;
        double m = -Double.MAX_VALUE;
        boolean found = false;
        for (TimeBucket bucket : mBuckets) {
            if (bucket.mBucketStartMs > cutoffMs
                    && bucket.mBucketStartMs <= currentTimestampMs
                    && bucket.mCount > 0) {
                if (bucket.mMax > m) m = bucket.mMax;
                found = true;
            }
        }
        return found ? m : 0;
    }

    /** Min */
    public double min(long currentTimestampMs) {
        long cutoffMs = currentTimestampMs - mDurationMs;
        double m = Double.MAX_VALUE;
        boolean found = false;
        for (TimeBucket bucket : mBuckets) {
            if (bucket.mBucketStartMs > cutoffMs
                    && bucket.mBucketStartMs <= currentTimestampMs
                    && bucket.mCount > 0) {
                if (bucket.mMin < m) m = bucket.mMin;
                found = true;
            }
        }
        return found ? m : 0;
    }

    /** Rate */
    public double rateOfChange(long currentTimestampMs) {
        long cutoffMs = currentTimestampMs - mDurationMs;
        long oldestT = Long.MAX_VALUE;
        double oldestV = 0;
        long newestT = Long.MIN_VALUE;
        double newestV = 0;

        for (TimeBucket bucket : mBuckets) {
            if (bucket.mBucketStartMs > cutoffMs
                    && bucket.mBucketStartMs <= currentTimestampMs
                    && bucket.mCount > 0) {
                if (bucket.mOldestTimestampMs < oldestT) {
                    oldestT = bucket.mOldestTimestampMs;
                    oldestV = bucket.mOldestValue;
                }
                if (bucket.mNewestTimestampMs > newestT) {
                    newestT = bucket.mNewestTimestampMs;
                    newestV = bucket.mNewestValue;
                }
            }
        }

        if (newestT > oldestT) {
            return (newestV - oldestV) / (double) (newestT - oldestT);
        }
        return 0;
    }
}
