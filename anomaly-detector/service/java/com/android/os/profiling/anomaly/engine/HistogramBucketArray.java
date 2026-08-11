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

import java.util.TreeMap;

@Hide
public final class HistogramBucketArray {
    private final long mDurationMs;
    private final long mBucketSizeMs;
    private final int mNumBuckets;
    private final HistogramBucket[] mBuckets;

    private static class HistogramBucket {
        long mBucketStartMs = Long.MIN_VALUE;
        TreeMap<Double, Long> mCounts = new TreeMap<>();

        void reset(long startMs) {
            mBucketStartMs = startMs;
            mCounts.clear();
        }

        void add(double value) {
            double binnedValue = Math.round(value * 100.0) / 100.0;
            if (mCounts.size() < 100 || mCounts.containsKey(binnedValue)) {
                mCounts.put(binnedValue, mCounts.getOrDefault(binnedValue, 0L) + 1);
            } else {
                Double floor = mCounts.floorKey(binnedValue);
                Double ceiling = mCounts.ceilingKey(binnedValue);
                Double closest = null;
                if (floor == null) {
                    closest = ceiling;
                } else if (ceiling == null) {
                    closest = floor;
                } else {
                    closest = (binnedValue - floor < ceiling - binnedValue) ? floor : ceiling;
                }
                mCounts.put(closest, mCounts.get(closest) + 1);
            }
        }
    }

    private long mCurrentTimestampMs = Long.MIN_VALUE;

    public HistogramBucketArray(long durationMs, long bucketSizeMs) {
        if (durationMs <= 0 || bucketSizeMs <= 0) {
            throw new IllegalArgumentException("durationMs and bucketSizeMs must be > 0");
        }
        mDurationMs = durationMs;
        mBucketSizeMs = bucketSizeMs;
        mNumBuckets = (int) Math.ceil((double) durationMs / bucketSizeMs) + 1;
        mBuckets = new HistogramBucket[mNumBuckets];
        for (int i = 0; i < mNumBuckets; i++) {
            mBuckets[i] = new HistogramBucket();
        }
    }

    /** Adds a value. */
    public void add(long timestampMs, double value) {
        mCurrentTimestampMs = Math.max(mCurrentTimestampMs, timestampMs);
        long bucketStartMs = timestampMs - Math.floorMod(timestampMs, mBucketSizeMs);

        long cutoffMs = mCurrentTimestampMs - mDurationMs;
        if (bucketStartMs <= cutoffMs) {
            return;
        }

        int index = Math.floorMod((int) (bucketStartMs / mBucketSizeMs), mNumBuckets);
        HistogramBucket bucket = mBuckets[index];
        if (bucket.mBucketStartMs != bucketStartMs) {
            bucket.reset(bucketStartMs);
        }
        bucket.add(value);
    }

    /** Computes percentile. */
    public double percentile(long currentTimestampMs, double p) {
        if (p < 0 || p > 100) {
            throw new IllegalArgumentException("p must be between 0 and 100");
        }
        long cutoffMs = currentTimestampMs - mDurationMs;
        TreeMap<Double, Long> merged = new TreeMap<>();
        long totalCount = 0;
        for (HistogramBucket bucket : mBuckets) {
            if (bucket.mBucketStartMs > cutoffMs && bucket.mBucketStartMs <= currentTimestampMs) {
                for (Double k : bucket.mCounts.keySet()) {
                    long c = bucket.mCounts.get(k);
                    merged.put(k, merged.getOrDefault(k, 0L) + c);
                    totalCount += c;
                }
            }
        }
        if (totalCount == 0 || merged.isEmpty()) return 0;

        long target = (long) Math.ceil((p / 100.0) * totalCount);
        if (target == 0) target = 1;

        long current = 0;
        for (Double k : merged.keySet()) {
            current += merged.get(k);
            if (current >= target) {
                return k;
            }
        }
        return merged.lastKey();
    }
}
