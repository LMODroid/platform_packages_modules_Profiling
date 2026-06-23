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

package com.android.profiling.utils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.function.LongSupplier;

/**
 * A thread-safe ring buffer that supports dual eviction: 1. Eviction based on size capacity
 * (configured dynamically). 2. Eviction based on age (elements older than a specified duration are
 * discarded).
 *
 * <p>Eviction occurs on both write (add) and read (getEvents) operations.
 *
 * @param <T> the type of events stored in this buffer
 */
public final class EventRingBuffer<T> {
    private final Queue<Entry<T>> mQueue = new ArrayDeque<>();
    private final Object mLock = new Object();
    private int mCapacity;
    private long mMaxAgeMs;
    private final LongSupplier mClock;

    public EventRingBuffer(int capacity, long maxAgeMs) {
        this(capacity, maxAgeMs, System::currentTimeMillis);
    }

    @com.android.internal.annotations.VisibleForTesting
    public EventRingBuffer(int capacity, long maxAgeMs, LongSupplier clock) {
        mCapacity = Math.max(0, capacity);
        mMaxAgeMs = maxAgeMs;
        mClock = clock;
    }

    /**
     * Updates the capacity of the buffer. If the new capacity is smaller than the current size,
     * excess elements will be evicted immediately.
     */
    public void setCapacity(int capacity) {
        synchronized (mLock) {
            mCapacity = Math.max(0, capacity);
            evictLocked();
        }
    }

    /** Returns the current capacity of the buffer. */
    public int getCapacity() {
        synchronized (mLock) {
            return mCapacity;
        }
    }

    /**
     * Updates the maximum age of elements in the buffer. Expired elements will be evicted
     * immediately.
     */
    public void setMaxAgeMs(long maxAgeMs) {
        synchronized (mLock) {
            mMaxAgeMs = maxAgeMs;
            evictLocked();
        }
    }

    /** Adds a new event to the buffer, triggering eviction of old or excess entries. */
    public void add(T event) {
        synchronized (mLock) {
            mQueue.offer(new Entry<>(event, mClock.getAsLong()));
            evictLocked();
        }
    }

    /** Returns a copy of the current events in the buffer, after evicting any expired entries. */
    public List<Entry<T>> getEvents() {
        synchronized (mLock) {
            evictLocked();
            return new ArrayList<>(mQueue);
        }
    }

    /** Clears all entries from the buffer. */
    public void clear() {
        synchronized (mLock) {
            mQueue.clear();
        }
    }

    private void evictLocked() {
        long cutoff = mClock.getAsLong() - mMaxAgeMs;
        // 1. Evict by age
        while (!mQueue.isEmpty() && mQueue.peek().timestamp < cutoff) {
            mQueue.poll();
        }
        // 2. Evict by size
        while (mQueue.size() > mCapacity) {
            mQueue.poll();
        }
    }

    /**
     * Represents a single entry in the buffer, containing the event data and its timestamp.
     *
     * @param <T> the type of event stored in this entry
     */
    public static final class Entry<T> {
        public final T event;
        public final long timestamp;

        public Entry(T event, long timestamp) {
            this.event = event;
            this.timestamp = timestamp;
        }
    }
}
