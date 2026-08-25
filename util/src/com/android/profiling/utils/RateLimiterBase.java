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

import android.annotation.IntDef;
import android.os.Binder;
import android.os.Environment;
import android.os.Handler;
import android.os.RateLimiterRecordsWrapper;
import android.os.SystemClock;
import android.os.profiling.ProfilingStatsLog;
import android.util.Log;
import android.util.SparseIntArray;

import com.android.internal.annotations.GuardedBy;
import com.android.internal.annotations.VisibleForTesting;

import java.io.File;
import java.io.IOException;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicBoolean;

public abstract class RateLimiterBase {
    private static final String TAG = RateLimiterBase.class.getSimpleName();
    protected static final boolean DEBUG = false;

    public static final int RATE_LIMIT_RESULT_ALLOWED = 0;
    public static final int RATE_LIMIT_RESULT_BLOCKED_PROCESS = 1;
    public static final int RATE_LIMIT_RESULT_BLOCKED_SYSTEM = 2;

    /** List of collections of run costs and entries from different time ranges. */
    public volatile List<EntryGroupWrapper> mPastRuns;

    private final HandlerCallback mHandlerCallback;

    private Runnable mPersistRunnable = null;
    private final AtomicBoolean mPersistScheduled = new AtomicBoolean(false);

    private volatile long mLastPersistedTimestampMs = 0L;
    @VisibleForTesting public boolean mNeedsPersistToDisk = false;

    @VisibleForTesting public Injector mInjector;

    protected final Object mLock = new Object();
    /**
     * Lock used specifically for serializing disk I/O operations to prevent concurrent writes to
     * the same {@link AtomicFile}, which is not thread-safe.
     */
    private final Object mWriteLock = new Object();

    /**
     * The path to the directory which includes the historical rate limiter data file as specified
     * in {@link #mPersistFile}.
     */
    @VisibleForTesting public volatile File mPersistStoreDir = null;

    /** The historical rate limiter data file, persisted in the storage. */
    @VisibleForTesting public volatile File mPersistFile = null;

    @VisibleForTesting public AtomicBoolean mDataLoaded = new AtomicBoolean();

    protected boolean mHadStorageFailures;

    @IntDef(
            value = {
                RATE_LIMIT_RESULT_ALLOWED,
                RATE_LIMIT_RESULT_BLOCKED_PROCESS,
                RATE_LIMIT_RESULT_BLOCKED_SYSTEM,
            })
    @Retention(RetentionPolicy.SOURCE)
    public @interface RateLimitResult {}

    /**
     * @param handlerCallback Callback for rate limiter to obtain a {@link Handler} to schedule work
     *     such as persisting to storage.
     */
    public RateLimiterBase(HandlerCallback handlerCallback) {
        mHandlerCallback = handlerCallback;
        mInjector = new Injector();
    }

    /**
     * Initializes rate limiter including reading previous records from disk. Must be called after
     * instance creation and before use. If rate limiter is used before this is called, it will
     * return {@link #RATE_LIMIT_RESULT_BLOCKED_SYSTEM}.
     */
    public void initialize() {
        synchronized (mLock) {
            List<TimeBucket> timeBuckets = getTimeBuckets();
            if (timeBuckets.size() == 0) {
                throw new IllegalArgumentException(
                        "Rate limiter instance needs to have at least 1 time bucket");
            }
            mPastRuns = new ArrayList<EntryGroupWrapper>(timeBuckets.size());
            long lastTimeBucketSizeMs = 0;
            for (int i = 0; i < timeBuckets.size(); i++) {
                mPastRuns.add(new EntryGroupWrapper(timeBuckets.get(i), mLock));

                // Validate the order.
                long currentTimeBucketSizeMs = mPastRuns.get(i).mTimeRangeMs;
                if (currentTimeBucketSizeMs <= lastTimeBucketSizeMs) {
                    throw new IllegalArgumentException(
                            "Time buckets must be provided with times ordered smallest to"
                                    + " largest.");
                }
                lastTimeBucketSizeMs = currentTimeBucketSizeMs;
            }

            mLastPersistedTimestampMs = mInjector.getCurrentTimeMillis();

            setupFromPersistedData();
        }
    }

    /**
     * Provide a list of time buckets to rate limit on, including a time range, max system cost, and
     * max process cost for each. The list is expected to be ordered by time range, smallest to
     * largest. Providing an incorrectly ordered list will result in a {@link
     * IllegalArgumentException} in {@link #initialize()}.
     */
    protected abstract List<TimeBucket> getTimeBuckets();

    /**
     * Obtain the directory for the persist file. This should be just the containing directory name
     * and not the entire path, which will be set by RateLimiterBase.
     */
    protected abstract String getPersistFileDir();

    protected abstract String getPersistFileName();

    protected abstract long getPersistToDiskFrequencyMs();

    /**
     * Check whether a profiling session with a specified cost is allowed to run per current rate
     * limiting restrictions, optionally logging telemetry.
     *
     * @param uid The UID of the process requesting quota.
     * @param cost The cost of the profiling session to check against limits.
     * @param shouldLog Whether to emit telemetry events for this rate limiter check. Set to {@code
     *     false} for passive queries (e.g. background eligibility polling) where no session quota
     *     is consumed, and {@code true} for active profiling requests or trigger executions.
     * @return {@link #RATE_LIMIT_RESULT_ALLOWED} if allowed, or a failure result code if blocked.
     */
    public @RateLimitResult int hasQuota(int uid, int cost, boolean shouldLog) {
        if (!mDataLoaded.get()) {
            // Requests are rejected before rate limiter data is loaded or if data load fails.
            Log.e(TAG, "Data loading in progress or failed, request denied.");
            if (shouldLog) {
                StatsLogger.logProfilingRateLimiterCheck(
                        isRateLimiterDisabled(),
                        uid,
                        StatsLogger.PROFILING_RATE_LIMITER_RESULT_DENIED_DATA_LOAD_FAILED,
                        mHadStorageFailures,
                        /* timeBucketId */ StatsLogger.UNSPECIFIED_FIELD,
                        /* timeBucketUidMaxCost */ StatsLogger.UNSPECIFIED_FIELD,
                        /* timeBucketSystemMaxCost */ StatsLogger.UNSPECIFIED_FIELD,
                        /* timeBucketUidConsumed */ StatsLogger.UNSPECIFIED_FIELD,
                        /* timeBucketSystemConsumed */ StatsLogger.UNSPECIFIED_FIELD);
            }
            return RATE_LIMIT_RESULT_BLOCKED_SYSTEM;
        }

        final long currentTimeMillis = mInjector.getCurrentTimeMillis();
        int status = RATE_LIMIT_RESULT_ALLOWED;
        synchronized (mLock) {
            for (int i = 0; i < mPastRuns.size(); i++) {
                EntryGroupWrapper timeBucket = mPastRuns.get(i);
                status = timeBucket.isProfilingAllowed(uid, cost, currentTimeMillis);
                int resultStat =
                        switch (status) {
                            case RATE_LIMIT_RESULT_BLOCKED_SYSTEM ->
                                    StatsLogger.PROFILING_RATE_LIMITER_RESULT_DENIED_SYSTEM;
                            case RATE_LIMIT_RESULT_BLOCKED_PROCESS ->
                                    StatsLogger.PROFILING_RATE_LIMITER_RESULT_DENIED_PROCESS;
                            case RATE_LIMIT_RESULT_ALLOWED ->
                                    StatsLogger.PROFILING_RATE_LIMITER_RESULT_ALLOWED;
                            default -> StatsLogger.PROFILING_RATE_LIMITER_RESULT_UNSPECIFIED;
                        };
                if (shouldLog) {
                    StatsLogger.logProfilingRateLimiterCheck(
                            isRateLimiterDisabled(),
                            uid,
                            resultStat,
                            mHadStorageFailures,
                            /* timeBucketId */ i,
                            /* timeBucketUidMaxCost */ timeBucket.mMaxCostPerUid,
                            /* timeBucketSystemMaxCost */ timeBucket.mMaxCost,
                            /* timeBucketUidConsumed */ timeBucket.mPerUidCost.get(uid, 0),
                            /* timeBucketSystemConsumed */ timeBucket.mTotalCost);
                }
                if (status != RATE_LIMIT_RESULT_ALLOWED) {
                    return status;
                }
            }
        }
        return status;
    }

    /** Record the cost for a profiling request that has been made. */
    public void recordQuota(int uid, int cost) {
        final long currentTimeMillis = mInjector.getCurrentTimeMillis();
        synchronized (mLock) {
            for (int i = 0; i < mPastRuns.size(); i++) {
                mPastRuns.get(i).add(uid, cost, currentTimeMillis);
            }
            mNeedsPersistToDisk = true;
        }
        maybePersistToDisk();
    }

    /**
     * Check whether a profiling session with a specified cost is allowed to run per current rate
     * limiting restrictions. If the request is allowed, it will be stored as having run.
     */
    public @RateLimitResult int isProfilingRequestAllowed(int uid, int cost) {
        int status = hasQuota(uid, cost, /* shouldLog= */ true);
        if (status == RATE_LIMIT_RESULT_ALLOWED) {
            recordQuota(uid, cost);
        }
        return status;
    }

    /** Whether rate limiter is currently disabled. */
    public boolean isRateLimiterDisabled() {
        return false;
    }

    /**
     * This method is meant to be called every time a profiling record is added to the history.
     *
     * <ul>
     *   <li>If persist frequency is set to 0, it will immediately persist the records to disk.
     *   <li>If a persist is already scheduled, it will do nothing.
     *   <li>If the last records persist occurred longer ago than the persist frequency, it will
     *       persist immediately.
     *   <li>In all other cases, it will schedule a persist event at persist frequency after the
     *       last persist event.
     * </ul>
     */
    @VisibleForTesting
    public void maybePersistToDisk() {
        if (mPersistScheduled.get()) {
            // We're already waiting on a scheduled persist job, do nothing.
            return;
        }

        long frequency = getPersistToDiskFrequencyMs();
        if (frequency != 0
                && (mInjector.getCurrentTimeMillis() - mLastPersistedTimestampMs < frequency)) {
            if (!mPersistScheduled.compareAndSet(false, true)) {
                // Someone else scheduled it while we were checking.
                return;
            }

            // Schedule the persist job.
            if (mPersistRunnable == null) {
                mPersistRunnable =
                        new Runnable() {
                            @Override
                            public void run() {
                                persistToDisk();
                                mPersistScheduled.set(false);
                            }
                        };
            }
            long persistDelay =
                    mLastPersistedTimestampMs + frequency - mInjector.getCurrentTimeMillis();
            mHandlerCallback.obtainHandler().postDelayed(mPersistRunnable, persistDelay);
            return;
        }

        // If we got here then either persist frequency is 0 or it has already been longer than
        // persist frequency since the last persist. Persist immediately.
        persistToDisk();
    }

    /**
     * Clean up records and persist to disk.
     *
     * <p>Skips if {@link mPersistFile} is not accessible to write to.
     */
    public void persistToDisk() {
        // Setup persist files
        try {
            synchronized (mLock) {
                if (!mNeedsPersistToDisk) {
                    return;
                }
                if (mPersistFile == null) {
                    // Try again to create the necessary files.
                    if (!setupPersistDir()) {
                        // No file, nowhere to save.
                        Log.e(TAG, "Failed setting up persist files so nowhere to save to.");
                        return;
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Exception accessing persisted records", e);
            return;
        }

        RateLimiterRecordsWrapper outerWrapper;
        synchronized (mLock) {
            // Persist using the longest time range entry group only as this will contain all
            // records for the smaller groups.
            EntryGroupWrapper pastRunsLongestTimeRange = mPastRuns.get(mPastRuns.size() - 1);

            // Clean up old records to reduce extraneous writes
            pastRunsLongestTimeRange.cleanUpOldRecords();

            // Generate proto for records.
            outerWrapper =
                    RateLimiterRecordsWrapper.newBuilder()
                            .setRecords(pastRunsLongestTimeRange.toProto())
                            .build();
        }

        // Write to disk. Use mWriteLock to serialize I/O.
        synchronized (mWriteLock) {
            File file;
            synchronized (mLock) {
                file = mPersistFile;
            }
            if (file == null) {
                Log.e(TAG, "No file found to serialize rate limiter data.");
                return;
            }

            boolean success = FilePersistenceHelper.writeProto(file, outerWrapper);
            if (success) {
                synchronized (mLock) {
                    mLastPersistedTimestampMs = mInjector.getCurrentTimeMillis();
                    mNeedsPersistToDisk = false;
                }
                if (DEBUG) {
                    Log.d(TAG, "Wrote rate limiter data to file=" + file.getAbsolutePath());
                }
            }
        }
    }

    /**
     * Load initial records data from disk and marks rate limiter ready to use if it's in an
     * acceptable state.
     */
    @VisibleForTesting
    public void setupFromPersistedData() {
        synchronized (mLock) {
            // Setup persist files
            try {
                if (!setupPersistDir()) {
                    // If setup directory and file was unsuccessful then we won't be able to persist
                    // records, return and leave feature disabled entirely.
                    Log.e(TAG, "Failed to setup persist directory/files. Feature disabled.");
                    mHadStorageFailures = true;
                    mDataLoaded.set(false);
                    StatsLogger.logStorageFailure(
                            StatsLogger.STORAGE_FAILURE_CREATE_PERSIST_DIR_ON_SETUP);
                    return;
                }
            } catch (SecurityException e) {
                // Can't access files.
                Log.wtf(TAG, "Failed to setup persist directory/files. Feature disabled.", e);
                StatsLogger.logStorageFailure(
                        StatsLogger.STORAGE_FAILURE_CREATE_PERSIST_DIR_SECURITY_EXCEPTION);
                mHadStorageFailures = true;
                mDataLoaded.set(false);
                return;
            }

            // Check if file exists
            try {
                if (!mPersistFile.exists()) {
                    // No file, nothing to load. This is an expected state for before the feature
                    // has ever been used so mark ready to use and return.
                    if (DEBUG) Log.d(TAG, "Persist file does not exist, skipping load from disk.");
                    StatsLogger.logStorageFailure(
                            StatsLogger.STORAGE_FAILURE_PERSIST_FILE_NOT_FOUND_ON_SETUP);
                    mHadStorageFailures = true;
                    mDataLoaded.set(true);
                    return;
                }
            } catch (SecurityException e) {
                // Can't access file.
                Log.wtf(TAG, "Exception accessing persist file", e);
                StatsLogger.logStorageFailure(
                        StatsLogger.STORAGE_FAILURE_ACCESS_PERSIST_FILE_SECURITY_EXCEPTION);
                mHadStorageFailures = true;
                mDataLoaded.set(false);
                return;
            }

            if (mPersistFile.length() == 0) {
                // Empty file, nothing to load. This is an expected state for before the feature
                // persists so mark ready to use and return.
                if (DEBUG) Log.d(TAG, "Persist file is empty, skipping load from disk.");
                mDataLoaded.set(true);
                return;
            }

            // Read the file and parse to proto.
            RateLimiterRecordsWrapper outerWrapper =
                    FilePersistenceHelper.readProto(
                            mPersistFile, RateLimiterRecordsWrapper.parser());

            if (outerWrapper == null) {
                Log.wtf(TAG, "Exception reading persist file or file corrupt");
                StatsLogger.logStorageFailure(
                        StatsLogger.STORAGE_FAILURE_READ_PERSIST_FILE_IO_EXCEPTION);
                mHadStorageFailures = true;

                // We already handled no file case above, so if it is null it is either IOException
                // or parse error. Attempt remediation.
                if (handleBadFile()) {
                    // Successfully remediated bad state! Mark ready to use.
                    mDataLoaded.set(true);
                } else {
                    // Failed to remediate bad state. Feature disabled.
                    mDataLoaded.set(false);
                }
                // Return either way as {@link handleBadFile} handles the entirety of remediating
                // the bad state and the remainder of this method is no longer applicable.
                return;
            }

            // Populate in memory records stores
            RateLimiterRecordsWrapper.EntryGroupWrapper persistedGroupWrapper =
                    outerWrapper.getRecords();
            final long currentTimeMillis = mInjector.getCurrentTimeMillis();
            for (int i = 0; i < persistedGroupWrapper.getEntriesCount(); i++) {
                RateLimiterRecordsWrapper.EntryGroupWrapper.Entry entry =
                        persistedGroupWrapper.getEntries(i);
                // Check if this timestamp fits the time range for each records collection.
                for (int j = 0; j < mPastRuns.size(); j++) {
                    EntryGroupWrapper pastRuns = mPastRuns.get(j);
                    if (entry.getTimestamp() > currentTimeMillis - pastRuns.mTimeRangeMs) {
                        pastRuns.add(entry.getUid(), entry.getCost(), entry.getTimestamp());
                    }
                }
            }

            // Success!
            mDataLoaded.set(true);
        }
    }

    /**
     * Handle a bad persist file - this can be a file that can't be read or can't be parsed.
     *
     * <p>This case is handled by attempting to delete and recreate the persist file. If this is
     * successful, it adds some fake records to make up for potentially lost records.
     *
     * <p>If the bad file is successfully remediated then RateLimiter is ready to use and no further
     * initialization is needed.
     *
     * @return whether the bad file state has been successfully remediated.
     */
    @VisibleForTesting
    public boolean handleBadFile() {
        synchronized (mLock) {
            if (mPersistFile == null) {
                // This should not happen, if there is no file how can it have been determined to
                // be bad?
                Log.e(TAG, "Attempted to remediate a bad file but the file doesn't exist.");
                return false;
            }

            try {
                // Delete the bad file, we won't likely have better luck reading it a second time.
                mPersistFile.delete();
                if (DEBUG) Log.d(TAG, "Deleted persist file which could not be parsed.");
            } catch (SecurityException e) {
                // Can't delete file so we can't recover from this state.
                Log.wtf(TAG, "Failed to delete persist file", e);
                return false;
            }

            try {
                if (!setupPersistDir()) {
                    // If setup files was unsuccessful then we won't be able to persist files.
                    Log.e(TAG, "Failed to setup persist directory/files. Feature disabled.");
                    return false;
                }
                mPersistFile.createNewFile();
                if (!mPersistFile.exists()) {
                    // If creating the file failed then we won't be able to persist.
                    Log.e(TAG, "Failed to create persist file. Feature disabled.");
                    return false;
                }
            } catch (SecurityException | IOException e) {
                // Can't access/setup files.
                Log.wtf(TAG, "Failed to setup persist directory/files. Feature disabled.", e);
                return false;
            }

            // If we made it this far then we have successfully deleted the bad file and created a
            // new useable one - the feature is now ready to be used!
            // However, we may have lost some records from the bad file, so add some fake records
            // for the current time with a very high cost, this effectively disables the feature
            // for the maximum duration of rate limiting to err on the cautious side regarding the
            // potentially lost records.
            final long timestamp = mInjector.getCurrentTimeMillis();
            for (int i = 0; i < mPastRuns.size(); i++) {
                mPastRuns.get(i).add(-1 /*fake uid*/, Integer.MAX_VALUE, timestamp);
            }
            mNeedsPersistToDisk = true;

            // Now persist the fake records.
            maybePersistToDisk();

            StatsLogger.logStorageFailure(StatsLogger.STORAGE_FAILURE_HANDLE_BAD_FILE);

            // Finally, return true as we successfully remediated the bad file state.
            return true;
        }
    }

    /**
     * Update the duration and max system and/or process costs for each time bucket. List of time
     * buckets provided here is expected to match the one provided by {@link #getTimeBuckets()} by
     * having the same number of entries and maintaining ascending duration order. Cost values of <=
     * 0 or duration values of <= 0 will result in the previous value being retained.
     */
    protected void maybeUpdateConfigs(List<TimeBucket> timeBuckets) {
        // If mPastRuns is not yet initialized then there's nothing to update.
        if (mPastRuns == null || timeBuckets.size() != mPastRuns.size()) {
            return;
        }

        synchronized (mLock) {
            boolean durationsChanged = false;
            long prevDuration = 0;
            boolean validDurations = true;
            for (int i = 0; i < timeBuckets.size(); i++) {
                long duration = timeBuckets.get(i).mTimeBucketLengthMs;
                // If duration is non-positive, retain the existing bucket duration.
                long effective = duration > 0 ? duration : mPastRuns.get(i).getTimeRangeMs();
                // Validate that bucket durations are in strictly ascending order.
                if (effective <= prevDuration) {
                    validDurations = false;
                    Log.w(
                            TAG,
                            "Invalid rate limiter time bucket durations order in update, retaining"
                                    + " previous durations.");
                    break;
                }
                // Check if any bucket duration has changed from its previous configured value.
                if (duration > 0 && duration != mPastRuns.get(i).getTimeRangeMs()) {
                    durationsChanged = true;
                }
                prevDuration = effective;
            }

            if (validDurations && durationsChanged) {
                // Collect all entries from the longest bucket before modifying time ranges
                EntryGroupWrapper longestBucket = mPastRuns.get(mPastRuns.size() - 1);
                List<CollectionEntry> allEntries = longestBucket.getAllEntriesCopy();

                final long currentTimeMillis = mInjector.getCurrentTimeMillis();
                for (int i = 0; i < timeBuckets.size(); i++) {
                    EntryGroupWrapper pastRuns = mPastRuns.get(i);
                    TimeBucket timeBucket = timeBuckets.get(i);
                    long duration = timeBucket.mTimeBucketLengthMs;
                    pastRuns.resetAndRepopulate(
                            duration,
                            timeBucket.mMaxCostSystem,
                            timeBucket.mMaxCostProcess,
                            allEntries,
                            currentTimeMillis);
                }
            } else {
                for (int i = 0; i < timeBuckets.size(); i++) {
                    EntryGroupWrapper pastRuns = mPastRuns.get(i);
                    TimeBucket timeBucket = timeBuckets.get(i);
                    pastRuns.maybeUpdateMaxCosts(
                            timeBucket.mMaxCostSystem, timeBucket.mMaxCostProcess);
                }
            }
        }
    }

    /**
     * Create the directory and initialize the file variable for persisting records.
     *
     * @return Whether the files were successfully created.
     */
    @VisibleForTesting
    public boolean setupPersistDir() throws SecurityException {
        File dataDir = Environment.getDataDirectory();
        File systemDir = new File(dataDir, "system");
        mPersistStoreDir = new File(systemDir, getPersistFileDir());
        if (createDir(mPersistStoreDir)) {
            mPersistFile = new File(mPersistStoreDir, getPersistFileName());
            return true;
        }
        return false;
    }

    private static boolean createDir(File dir) throws SecurityException {
        if (dir.mkdir()) {
            return true;
        }

        if (dir.exists()) {
            return dir.isDirectory();
        }

        return false;
    }

    public final class EntryGroupWrapper {
        private final Object mLock;

        @GuardedBy("mLock")
        final Queue<CollectionEntry> mEntries;

        // uid indexed
        @GuardedBy("mLock")
        final SparseIntArray mPerUidCost;

        @GuardedBy("mLock")
        long mTimeRangeMs;

        @GuardedBy("mLock")
        int mMaxCost;

        @GuardedBy("mLock")
        int mMaxCostPerUid;

        @GuardedBy("mLock")
        int mTotalCost;

        EntryGroupWrapper(TimeBucket timeBucket, Object lock) {
            mLock = lock;
            synchronized (mLock) {
                mMaxCost = timeBucket.mMaxCostSystem;
                mMaxCostPerUid = timeBucket.mMaxCostProcess;
                mTimeRangeMs = timeBucket.mTimeBucketLengthMs;
                mEntries = new ArrayDeque<>();
                mPerUidCost = new SparseIntArray();
            }
        }

        /**
         * Reset duration and max per system and process costs, and repopulate entries matching the
         * new time window from the provided historical entries.
         */
        public void resetAndRepopulate(
                long timeRangeMs,
                int maxCost,
                int maxPerUidCost,
                List<CollectionEntry> allEntries,
                long currentTimeMillis) {
            synchronized (mLock) {
                if (timeRangeMs > 0) {
                    mTimeRangeMs = timeRangeMs;
                }
                if (maxCost >= 0) {
                    mMaxCost = maxCost;
                }
                if (maxPerUidCost >= 0) {
                    mMaxCostPerUid = maxPerUidCost;
                }
                mEntries.clear();
                mPerUidCost.clear();
                mTotalCost = 0;
                for (CollectionEntry entry : allEntries) {
                    if (entry.mTimestamp > currentTimeMillis - mTimeRangeMs) {
                        add(entry.mUid, entry.mCost, entry.mTimestamp);
                    }
                }
            }
        }

        /** Update max per system and process costs if values are valid (>=0). */
        public void maybeUpdateMaxCosts(int maxCost, int maxPerUidCost) {
            synchronized (mLock) {
                if (maxCost >= 0) {
                    mMaxCost = maxCost;
                }
                if (maxPerUidCost >= 0) {
                    mMaxCostPerUid = maxPerUidCost;
                }
            }
        }

        /** Returns a copy of all collection entries. */
        public List<CollectionEntry> getAllEntriesCopy() {
            synchronized (mLock) {
                return new ArrayList<>(mEntries);
            }
        }

        public long getTimeRangeMs() {
            synchronized (mLock) {
                return mTimeRangeMs;
            }
        }

        public int getMaxCost() {
            synchronized (mLock) {
                return mMaxCost;
            }
        }

        public int getMaxCostPerUid() {
            synchronized (mLock) {
                return mMaxCostPerUid;
            }
        }

        public int getTotalCost() {
            synchronized (mLock) {
                return mTotalCost;
            }
        }

        /** Returns a copy of the per-uid cost data. */
        public SparseIntArray getPerUidCost() {
            synchronized (mLock) {
                return mPerUidCost.clone();
            }
        }

        /** Add a record and update cached costs accordingly. */
        public void add(final int uid, final int cost, final long timestamp) {
            synchronized (mLock) {
                mTotalCost += cost;
                final int index = mPerUidCost.indexOfKey(uid);
                if (index < 0) {
                    mPerUidCost.put(uid, cost);
                } else {
                    mPerUidCost.put(uid, mPerUidCost.valueAt(index) + cost);
                }
                mEntries.offer(new CollectionEntry(uid, cost, timestamp));
            }
        }

        /** Clean up the queue by removing entries that are too old. */
        public void cleanUpOldRecords() {
            removeOlderThan(mInjector.getCurrentTimeMillis() - getTimeRangeMs());
        }

        /**
         * Clean up the queue by removing entries that are too old.
         *
         * @param olderThanTimestamp timestamp to remove record which are older than.
         */
        public void removeOlderThan(final long olderThanTimestamp) {
            synchronized (mLock) {
                while (mEntries.peek() != null
                        && mEntries.peek().mTimestamp <= olderThanTimestamp) {
                    final CollectionEntry entry = mEntries.poll();
                    if (entry == null) {
                        return;
                    }
                    mTotalCost -= entry.mCost;
                    if (mTotalCost < 0) {
                        mTotalCost = 0;
                    }
                    final int index = mPerUidCost.indexOfKey(entry.mUid);
                    if (index >= 0) {
                        mPerUidCost.setValueAt(
                                index, Math.max(0, mPerUidCost.valueAt(index) - entry.mCost));
                    }
                }
            }
        }

        /**
         * Check if the requested profiling is allowed by the limits of this collection after
         * ensuring the collection is up to date.
         *
         * @param uid of requesting process
         * @param cost calculated perf cost of running this query
         * @param currentTimeMillis cache time and keep consistent across checks
         * @return status indicating whether request is allowed, or which rate limiting applied to
         *     deny it.
         */
        @RateLimitResult
        int isProfilingAllowed(final int uid, final int cost, final long currentTimeMillis) {
            synchronized (mLock) {
                removeOlderThan(currentTimeMillis - mTimeRangeMs);
                if (mTotalCost + cost > mMaxCost) {
                    return RATE_LIMIT_RESULT_BLOCKED_SYSTEM;
                }
                if (mPerUidCost.get(uid, 0) + cost > mMaxCostPerUid) {
                    return RATE_LIMIT_RESULT_BLOCKED_PROCESS;
                }
                return RATE_LIMIT_RESULT_ALLOWED;
            }
        }

        RateLimiterRecordsWrapper.EntryGroupWrapper toProto() {
            synchronized (mLock) {
                RateLimiterRecordsWrapper.EntryGroupWrapper.Builder builder =
                        RateLimiterRecordsWrapper.EntryGroupWrapper.newBuilder();

                CollectionEntry[] entries = mEntries.toArray(new CollectionEntry[mEntries.size()]);
                for (int i = 0; i < entries.length; i++) {
                    builder.addEntries(entries[i].toProto());
                }

                return builder.build();
            }
        }

        void populateFromProto(RateLimiterRecordsWrapper.EntryGroupWrapper group) {
            synchronized (mLock) {
                final long currentTimeMillis = mInjector.getCurrentTimeMillis();
                for (int i = 0; i < group.getEntriesCount(); i++) {
                    RateLimiterRecordsWrapper.EntryGroupWrapper.Entry entry = group.getEntries(i);
                    if (entry.getTimestamp() > currentTimeMillis - mTimeRangeMs) {
                        add(entry.getUid(), entry.getCost(), entry.getTimestamp());
                    }
                }
            }
        }

        /** Get a copied array of the backing data. */
        public CollectionEntry[] getEntriesCopy() {
            synchronized (mLock) {
                CollectionEntry[] array = new CollectionEntry[mEntries.size()];
                array = mEntries.toArray(array);
                return array.clone();
            }
        }
    }

    public static final class CollectionEntry {
        public final int mUid;
        public final int mCost;
        public final Long mTimestamp;

        CollectionEntry(final int uid, final int cost, final Long timestamp) {
            mUid = uid;
            mCost = cost;
            mTimestamp = timestamp;
        }

        RateLimiterRecordsWrapper.EntryGroupWrapper.Entry toProto() {
            return RateLimiterRecordsWrapper.EntryGroupWrapper.Entry.newBuilder()
                    .setUid(mUid)
                    .setCost(mCost)
                    .setTimestamp(mTimestamp)
                    .build();
        }
    }

    public static final class TimeBucket {
        final long mTimeBucketLengthMs;
        final int mMaxCostSystem;
        final int mMaxCostProcess;

        public TimeBucket(long timeBucketLengthMs, int maxCostSystem, int maxCostProcess) {
            mTimeBucketLengthMs = timeBucketLengthMs;
            mMaxCostSystem = maxCostSystem;
            mMaxCostProcess = maxCostProcess;
        }
    }

    public interface HandlerCallback {

        /** Obtain a handler to schedule persisting records to disk. */
        Handler obtainHandler();
    }

    /**
     * TODO b/502223780: Remove ProfilingManager dep from LoggingHelper move to utils dir and have
     * refactor this class inside there.
     */
    public static final class StatsLogger {
        public static final int PROFILING_RATE_LIMITER_RESULT_UNSPECIFIED = 0;
        public static final int PROFILING_RATE_LIMITER_RESULT_ALLOWED = 1;
        public static final int PROFILING_RATE_LIMITER_RESULT_DENIED_PROCESS = 2;
        public static final int PROFILING_RATE_LIMITER_RESULT_DENIED_SYSTEM = 3;
        public static final int PROFILING_RATE_LIMITER_RESULT_DENIED_DATA_LOAD_FAILED = 4;

        public static final int STORAGE_FAILURE_UNSPECIFIED = 0;
        public static final int STORAGE_FAILURE_CREATE_PERSIST_DIR_ON_SETUP = 1;
        public static final int STORAGE_FAILURE_CREATE_PERSIST_DIR_SECURITY_EXCEPTION = 2;
        public static final int STORAGE_FAILURE_PERSIST_FILE_NOT_FOUND_ON_SETUP = 3;
        public static final int STORAGE_FAILURE_ACCESS_PERSIST_FILE_SECURITY_EXCEPTION = 4;
        public static final int STORAGE_FAILURE_READ_PERSIST_FILE_IO_EXCEPTION = 5;
        public static final int STORAGE_FAILURE_HANDLE_BAD_FILE = 6;

        public static final int UNSPECIFIED_FIELD = -1;

        @IntDef(
                prefix = {"STORAGE_FAILURE_"},
                value = {
                    STORAGE_FAILURE_UNSPECIFIED,
                    STORAGE_FAILURE_CREATE_PERSIST_DIR_ON_SETUP,
                    STORAGE_FAILURE_CREATE_PERSIST_DIR_SECURITY_EXCEPTION,
                    STORAGE_FAILURE_PERSIST_FILE_NOT_FOUND_ON_SETUP,
                    STORAGE_FAILURE_ACCESS_PERSIST_FILE_SECURITY_EXCEPTION,
                    STORAGE_FAILURE_READ_PERSIST_FILE_IO_EXCEPTION,
                    STORAGE_FAILURE_HANDLE_BAD_FILE
                })
        @Retention(RetentionPolicy.SOURCE)
        public @interface RateLimitStorageFailure {}

        @IntDef(
                prefix = {"PROFILING_RATE_LIMITER_RESULT_"},
                value = {
                    PROFILING_RATE_LIMITER_RESULT_UNSPECIFIED,
                    PROFILING_RATE_LIMITER_RESULT_ALLOWED,
                    PROFILING_RATE_LIMITER_RESULT_DENIED_PROCESS,
                    PROFILING_RATE_LIMITER_RESULT_DENIED_SYSTEM,
                    PROFILING_RATE_LIMITER_RESULT_DENIED_DATA_LOAD_FAILED
                })
        @Retention(RetentionPolicy.SOURCE)
        public @interface ProfilingRateLimiterResult {}

        /**
         * Log storage failure stats for the rate limiter.
         *
         * @param storageFailureType the type of storage failure.
         */
        public static void logStorageFailure(@RateLimitStorageFailure int storageFailureType) {
            int uid = Binder.getCallingUid();
            ProfilingStatsLog.write(
                    ProfilingStatsLog.PROFILING_RATE_LIMITER_STORAGE_FAILURE,
                    uid,
                    storageFailureType);
        }

        /**
         * Log stats for rate limiter checks. The stat logging could occur on a per-bucket basis, so
         * a single request that checks every bucket may have one stat emitted per bucket. However,
         * it can lead to a failure before even checking buckets.
         *
         * @param isRateLimiterDisabled Whether the rate limiter has been disabled via adb.
         * @param uid The uid that performs the rate limiter check
         * @param rateLimiterResult The result for the current bucket, if no bucket is specified
         *     then its assumed as a global result.
         * @param hadStorageFailures Whether the rate limiter had any storage failures since boot.
         * @param timeBucketId This is the bucket whose stats are being logged. May be {@link
         *     #UNSPECIFIED_FIELD} if no bucket is logged.
         * @param timeBucketUidMaxCost Max cost allowed per-UID for {@code timeBucketId}
         * @param timeBucketSystemMaxCost Max cost allowed for all processes combined for {@code
         *     timeBucketId}
         * @param timeBucketUidConsumed Consumed cost for {@code uid} within {@code timeBucketId}
         * @param timeBucketSystemConsumed Consumed cost for all processes combined within {@code
         *     timeBucketId}
         */
        public static void logProfilingRateLimiterCheck(
                boolean isRateLimiterDisabled,
                int uid,
                @ProfilingRateLimiterResult int rateLimiterResult,
                boolean hadStorageFailures,
                int timeBucketId,
                int timeBucketUidMaxCost,
                int timeBucketSystemMaxCost,
                int timeBucketUidConsumed,
                int timeBucketSystemConsumed) {
            ProfilingStatsLog.write(
                    ProfilingStatsLog.PROFILING_RATE_LIMITER_CHECK,
                    uid,
                    isRateLimiterDisabled,
                    rateLimiterResult,
                    SystemClock.elapsedRealtime(),
                    timeBucketId,
                    timeBucketUidMaxCost,
                    timeBucketSystemMaxCost,
                    timeBucketUidConsumed,
                    timeBucketSystemConsumed,
                    hadStorageFailures);
        }
    }

    @VisibleForTesting
    public static class Injector {
        public long getCurrentTimeMillis() {
            return System.currentTimeMillis();
        }
    }
}
