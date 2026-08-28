/*
 * Copyright (C) 2023 The Android Open Source Project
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

package android.os.profiling;

import static com.android.profiling.utils.DeviceConfigHelper.updateBoolean;
import static com.android.profiling.utils.DeviceConfigHelper.updateInt;
import static com.android.profiling.utils.DeviceConfigHelper.updateLong;

import android.annotation.Nullable;
import android.os.Bundle;
import android.os.ProfilingManager;
import android.provider.DeviceConfig;
import android.util.Log;
import android.util.SparseIntArray;

import com.android.internal.annotations.VisibleForTesting;
import com.android.profiling.utils.DeviceConfigHelper;
import com.android.profiling.utils.RateLimiterBase;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

/** Instance of {@link RateLimiterBase} for general {@link ProfilingService} rate limiting. */
public class RateLimiter extends RateLimiterBase {
    private static final String TAG = RateLimiter.class.getSimpleName();

    private static final String RATE_LIMITER_STORE_DIR = "profiling_rate_limiter_store";
    private static final String RATE_LIMITER_INFO_FILE = "profiling_rate_limiter_info";

    // Default time bucket durations: 1 hour, 24 hours, and 7 days.
    public static final long DEFAULT_RATE_LIMIT_SHORT_WINDOW_DURATION_MS = 60 * 60 * 1000;
    public static final long DEFAULT_RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS = 24 * 60 * 60 * 1000;
    public static final long DEFAULT_RATE_LIMIT_LONG_WINDOW_DURATION_MS = 7 * 24 * 60 * 60 * 1000;

    // Default max system and per-process costs for each time window.
    private static final int DEFAULT_MAX_COST_SYSTEM_SHORT_WINDOW = 20;
    private static final int DEFAULT_MAX_COST_PROCESS_SHORT_WINDOW = 10;
    private static final int DEFAULT_MAX_COST_SYSTEM_MEDIUM_WINDOW = 50;
    private static final int DEFAULT_MAX_COST_PROCESS_MEDIUM_WINDOW = 20;
    private static final int DEFAULT_MAX_COST_SYSTEM_LONG_WINDOW = 150;
    private static final int DEFAULT_MAX_COST_PROCESS_LONG_WINDOW = 30;
    private static final int DEFAULT_COST_PER_SESSION = 10;
    private static final int DEFAULT_COST_PER_SYSTEM_TRIGGERED_SESSION = 5;

    public static final long DEFAULT_PERSIST_TO_DISK_FREQUENCY_MS = 5 * 60 * 1000;

    @VisibleForTesting public volatile int mCostJavaHeapDump;
    @VisibleForTesting public volatile int mCostHeapProfile;
    @VisibleForTesting public volatile int mCostStackSampling;
    @VisibleForTesting public volatile int mCostSystemTrace;
    @VisibleForTesting public volatile int mCostSystemTriggeredSystemTrace;

    @VisibleForTesting public volatile long mPersistToDiskFrequency;

    /** To be disabled for testing only. */
    private volatile boolean mRateLimiterDisabled = false;

    public RateLimiter(HandlerCallback handlerCallback) {
        super(handlerCallback);

        DeviceConfig.Properties properties = DeviceConfigHelper.getAllRateLimiterProperties();

        mCostJavaHeapDump =
                properties.getInt(DeviceConfigHelper.COST_JAVA_HEAP_DUMP, DEFAULT_COST_PER_SESSION);
        mCostHeapProfile =
                properties.getInt(DeviceConfigHelper.COST_HEAP_PROFILE, DEFAULT_COST_PER_SESSION);
        mCostStackSampling =
                properties.getInt(DeviceConfigHelper.COST_STACK_SAMPLING, DEFAULT_COST_PER_SESSION);
        mCostSystemTrace =
                properties.getInt(DeviceConfigHelper.COST_SYSTEM_TRACE, DEFAULT_COST_PER_SESSION);
        mCostSystemTriggeredSystemTrace =
                properties.getInt(
                        DeviceConfigHelper.COST_SYSTEM_TRIGGERED_SYSTEM_TRACE,
                        DEFAULT_COST_PER_SYSTEM_TRIGGERED_SESSION);

        mPersistToDiskFrequency =
                properties.getLong(
                        DeviceConfigHelper.PERSIST_TO_DISK_FREQUENCY_MS,
                        DEFAULT_PERSIST_TO_DISK_FREQUENCY_MS);

        // Get initial value for whether rate limiter should be enforcing or if it should always
        // allow profiling requests. This is used for (automated and manual) testing only.
        synchronized (mLock) {
            mRateLimiterDisabled =
                    DeviceConfigHelper.getTestBoolean(
                            DeviceConfigHelper.RATE_LIMITER_DISABLE_PROPERTY, false);
        }
    }

    @Override
    protected List<TimeBucket> getTimeBuckets() {
        DeviceConfig.Properties properties = DeviceConfigHelper.getAllRateLimiterProperties();

        long shortWindowDuration =
                properties.getLong(
                        DeviceConfigHelper.RATE_LIMIT_SHORT_WINDOW_DURATION_MS,
                        DEFAULT_RATE_LIMIT_SHORT_WINDOW_DURATION_MS);
        long mediumWindowDuration =
                properties.getLong(
                        DeviceConfigHelper.RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS,
                        DEFAULT_RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS);
        long longWindowDuration =
                properties.getLong(
                        DeviceConfigHelper.RATE_LIMIT_LONG_WINDOW_DURATION_MS,
                        DEFAULT_RATE_LIMIT_LONG_WINDOW_DURATION_MS);

        // Ensure durations are positive and strictly ascending (short < medium < long).
        // If invalid or misconfigured, fall back to the default window durations.
        if (shortWindowDuration <= 0
                || mediumWindowDuration <= shortWindowDuration
                || longWindowDuration <= mediumWindowDuration) {
            Log.w(
                    TAG,
                    "Invalid rate limiter window durations configured (short="
                            + shortWindowDuration
                            + "ms, medium="
                            + mediumWindowDuration
                            + "ms, long="
                            + longWindowDuration
                            + "ms). Falling back to defaults.");
            shortWindowDuration = DEFAULT_RATE_LIMIT_SHORT_WINDOW_DURATION_MS;
            mediumWindowDuration = DEFAULT_RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS;
            longWindowDuration = DEFAULT_RATE_LIMIT_LONG_WINDOW_DURATION_MS;
        }

        List<TimeBucket> timeBuckets = new ArrayList<TimeBucket>(3);
        timeBuckets.add(
                new TimeBucket(
                        shortWindowDuration,
                        properties.getInt(
                                DeviceConfigHelper.MAX_COST_SYSTEM_SHORT_WINDOW,
                                DEFAULT_MAX_COST_SYSTEM_SHORT_WINDOW),
                        properties.getInt(
                                DeviceConfigHelper.MAX_COST_PROCESS_SHORT_WINDOW,
                                DEFAULT_MAX_COST_PROCESS_SHORT_WINDOW)));
        timeBuckets.add(
                new TimeBucket(
                        mediumWindowDuration,
                        properties.getInt(
                                DeviceConfigHelper.MAX_COST_SYSTEM_MEDIUM_WINDOW,
                                DEFAULT_MAX_COST_SYSTEM_MEDIUM_WINDOW),
                        properties.getInt(
                                DeviceConfigHelper.MAX_COST_PROCESS_MEDIUM_WINDOW,
                                DEFAULT_MAX_COST_PROCESS_MEDIUM_WINDOW)));
        timeBuckets.add(
                new TimeBucket(
                        longWindowDuration,
                        properties.getInt(
                                DeviceConfigHelper.MAX_COST_SYSTEM_LONG_WINDOW,
                                DEFAULT_MAX_COST_SYSTEM_LONG_WINDOW),
                        properties.getInt(
                                DeviceConfigHelper.MAX_COST_PROCESS_LONG_WINDOW,
                                DEFAULT_MAX_COST_PROCESS_LONG_WINDOW)));

        return timeBuckets;
    }

    @Override
    protected String getPersistFileDir() {
        return RATE_LIMITER_STORE_DIR;
    }

    @Override
    protected String getPersistFileName() {
        return RATE_LIMITER_INFO_FILE;
    }

    @Override
    protected long getPersistToDiskFrequencyMs() {
        return mPersistToDiskFrequency;
    }

    /** Whether rate limiter is currently disabled. */
    @Override
    public boolean isRateLimiterDisabled() {
        return mRateLimiterDisabled;
    }

    /** Dump rate limiter configuration and bucket utilization. */
    public void dump(PrintWriter pw) {
        pw.println(
                "  Rate Limiter Status: "
                        + (isRateLimiterDisabled() ? "DISABLED (testing)" : "ENABLED (enforcing)"));
        pw.println();
        pw.println("  Configured Costs per Session Type:");
        pw.println("    Java Heap Dump: " + mCostJavaHeapDump);
        pw.println("    Heap Profile: " + mCostHeapProfile);
        pw.println("    Stack Sampling: " + mCostStackSampling);
        pw.println("    System Trace: " + mCostSystemTrace);
        pw.println("    System Triggered Trace: " + mCostSystemTriggeredSystemTrace);
        pw.println();
        pw.println("  Time Bucket Utilization:");
        if (mPastRuns != null && mPastRuns.size() > 0) {
            for (int i = 0; i < mPastRuns.size(); i++) {
                EntryGroupWrapper bucket = mPastRuns.get(i);
                pw.println(
                        "    * BUCKET "
                                + (i + 1)
                                + ": "
                                + (bucket.getTimeRangeMs() / 1000 / 60)
                                + " Minutes ("
                                + bucket.getTimeRangeMs()
                                + " ms)");
                pw.println(
                        "        Max System Cost: "
                                + bucket.getMaxCost()
                                + " | Current System Cost: "
                                + bucket.getTotalCost());
                pw.println("        Max Process Cost: " + bucket.getMaxCostPerUid());
                pw.println("        Per-UID Cost Breakdown:");
                SparseIntArray perUidCost = bucket.getPerUidCost();
                if (perUidCost.size() == 0) {
                    pw.println("          None");
                } else {
                    for (int j = 0; j < perUidCost.size(); j++) {
                        int uid = perUidCost.keyAt(j);
                        int cost = perUidCost.valueAt(j);
                        pw.println("          UID " + uid + ": Cost = " + cost);
                    }
                }
                pw.println();
            }
        } else {
            pw.println("    No time buckets initialized.");
        }
    }

    /**
     * Check whether a profiling session is allowed to run per current rate limiting restrictions.
     */
    public @RateLimitResult int isProfilingRequestAllowed(
            int uid, int profilingType, boolean isTriggered, @Nullable Bundle params) {
        if (mRateLimiterDisabled && !isTriggered) {
            // Rate limiter is disabled for testing, approve request and don't store cost.
            // This mechanism applies only to direct requests, not system triggered ones.
            Log.w(TAG, "Rate limiter disabled, request allowed.");
            return RATE_LIMIT_RESULT_ALLOWED;
        }

        return isProfilingRequestAllowed(uid, getCostForProfiling(profilingType, isTriggered));
    }

    /**
     * Check whether a profiling session is allowed to run per current rate limiting restrictions.
     * Does not record the cost.
     *
     * @param uid The UID of the process requesting quota.
     * @param profilingType The type of profiling session to check.
     * @param isTriggered Whether this is a triggered profiling request.
     * @param params Optional bundle params.
     * @param shouldLog Whether to emit telemetry events for this rate limiter check. Set to {@code
     *     false} for passive queries where no session quota is consumed, and {@code true} when
     *     evaluating an active profiling request or trigger execution.
     * @return {@link #RATE_LIMIT_RESULT_ALLOWED} if allowed, or a blocked result code otherwise.
     */
    public @RateLimitResult int hasQuota(
            int uid,
            int profilingType,
            boolean isTriggered,
            @Nullable Bundle params,
            boolean shouldLog) {
        if (mRateLimiterDisabled && !isTriggered) {
            return RATE_LIMIT_RESULT_ALLOWED;
        }

        return hasQuota(uid, getCostForProfiling(profilingType, isTriggered), shouldLog);
    }

    /** Record the cost for a profiling request that has been made. */
    public void recordQuota(int uid, int profilingType, boolean isTriggered) {
        recordQuota(uid, getCostForProfiling(profilingType, isTriggered));
    }

    public void maybeUpdateConfigs(DeviceConfig.Properties properties) {
        synchronized (mLock) {
            // If the field is not present in the changed properties then we want the value to stay
            // the same, so use the current value as the default in the properties.get.
            mPersistToDiskFrequency =
                    updateLong(
                            properties,
                            DeviceConfigHelper.PERSIST_TO_DISK_FREQUENCY_MS,
                            mPersistToDiskFrequency,
                            DEFAULT_PERSIST_TO_DISK_FREQUENCY_MS);
            mCostJavaHeapDump =
                    updateInt(
                            properties,
                            DeviceConfigHelper.COST_JAVA_HEAP_DUMP,
                            mCostJavaHeapDump,
                            DEFAULT_COST_PER_SESSION);
            mCostHeapProfile =
                    updateInt(
                            properties,
                            DeviceConfigHelper.COST_HEAP_PROFILE,
                            mCostHeapProfile,
                            DEFAULT_COST_PER_SESSION);
            mCostStackSampling =
                    updateInt(
                            properties,
                            DeviceConfigHelper.COST_STACK_SAMPLING,
                            mCostStackSampling,
                            DEFAULT_COST_PER_SESSION);
            mCostSystemTrace =
                    updateInt(
                            properties,
                            DeviceConfigHelper.COST_SYSTEM_TRACE,
                            mCostSystemTrace,
                            DEFAULT_COST_PER_SESSION);
            mCostSystemTriggeredSystemTrace =
                    updateInt(
                            properties,
                            DeviceConfigHelper.COST_SYSTEM_TRIGGERED_SYSTEM_TRACE,
                            mCostSystemTriggeredSystemTrace,
                            DEFAULT_COST_PER_SYSTEM_TRIGGERED_SESSION);

            List<TimeBucket> timeBuckets = new ArrayList<TimeBucket>(3);
            if (mPastRuns != null && mPastRuns.size() == 3) {
                timeBuckets.add(
                        new TimeBucket(
                                updateLong(
                                        properties,
                                        DeviceConfigHelper.RATE_LIMIT_SHORT_WINDOW_DURATION_MS,
                                        mPastRuns.get(0).getTimeRangeMs(),
                                        DEFAULT_RATE_LIMIT_SHORT_WINDOW_DURATION_MS),
                                updateInt(
                                        properties,
                                        DeviceConfigHelper.MAX_COST_SYSTEM_SHORT_WINDOW,
                                        mPastRuns.get(0).getMaxCost(),
                                        DEFAULT_MAX_COST_SYSTEM_SHORT_WINDOW),
                                updateInt(
                                        properties,
                                        DeviceConfigHelper.MAX_COST_PROCESS_SHORT_WINDOW,
                                        mPastRuns.get(0).getMaxCostPerUid(),
                                        DEFAULT_MAX_COST_PROCESS_SHORT_WINDOW)));
                timeBuckets.add(
                        new TimeBucket(
                                updateLong(
                                        properties,
                                        DeviceConfigHelper.RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS,
                                        mPastRuns.get(1).getTimeRangeMs(),
                                        DEFAULT_RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS),
                                updateInt(
                                        properties,
                                        DeviceConfigHelper.MAX_COST_SYSTEM_MEDIUM_WINDOW,
                                        mPastRuns.get(1).getMaxCost(),
                                        DEFAULT_MAX_COST_SYSTEM_MEDIUM_WINDOW),
                                updateInt(
                                        properties,
                                        DeviceConfigHelper.MAX_COST_PROCESS_MEDIUM_WINDOW,
                                        mPastRuns.get(1).getMaxCostPerUid(),
                                        DEFAULT_MAX_COST_PROCESS_MEDIUM_WINDOW)));
                timeBuckets.add(
                        new TimeBucket(
                                updateLong(
                                        properties,
                                        DeviceConfigHelper.RATE_LIMIT_LONG_WINDOW_DURATION_MS,
                                        mPastRuns.get(2).getTimeRangeMs(),
                                        DEFAULT_RATE_LIMIT_LONG_WINDOW_DURATION_MS),
                                updateInt(
                                        properties,
                                        DeviceConfigHelper.MAX_COST_SYSTEM_LONG_WINDOW,
                                        mPastRuns.get(2).getMaxCost(),
                                        DEFAULT_MAX_COST_SYSTEM_LONG_WINDOW),
                                updateInt(
                                        properties,
                                        DeviceConfigHelper.MAX_COST_PROCESS_LONG_WINDOW,
                                        mPastRuns.get(2).getMaxCostPerUid(),
                                        DEFAULT_MAX_COST_PROCESS_LONG_WINDOW)));
            }

            maybeUpdateConfigs(timeBuckets);
        }
    }

    /** Update the disable rate limiter flag if present in the provided properties. */
    public void maybeUpdateRateLimiterDisabled(DeviceConfig.Properties properties) {
        synchronized (mLock) {
            mRateLimiterDisabled =
                    updateBoolean(
                            properties,
                            DeviceConfigHelper.RATE_LIMITER_DISABLE_PROPERTY,
                            mRateLimiterDisabled,
                            DeviceConfigHelper.DEFAULT_RATE_LIMITER_DISABLE_PROPERTY);
        }
    }

    private int getCostForProfiling(int profilingType, boolean isTriggered) {
        if (isTriggered) {
            return mCostSystemTriggeredSystemTrace;
        }
        return switch (profilingType) {
            case ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP -> mCostJavaHeapDump;
            case ProfilingManager.PROFILING_TYPE_HEAP_PROFILE -> mCostHeapProfile;
            case ProfilingManager.PROFILING_TYPE_STACK_SAMPLING -> mCostStackSampling;
            case ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE -> mCostSystemTrace;
            default -> Integer.MAX_VALUE;
        };
    }
}
