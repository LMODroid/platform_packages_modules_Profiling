/*
 * Copyright (C) 2024 The Android Open Source Project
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

import static android.profiling.cts.ProfilingTestUtils.getDeviceConfig;
import static android.profiling.cts.ProfilingTestUtils.overrideDeviceConfig;
import static android.profiling.cts.ProfilingTestUtils.resetOverriddenConfigs;
import static android.profiling.cts.ProfilingTestUtils.sleep;

import static com.android.dx.mockito.inline.extended.ExtendedMockito.doNothing;
import static com.android.dx.mockito.inline.extended.ExtendedMockito.verify;
import static com.android.profiling.utils.RateLimiterBase.StatsLogger.PROFILING_RATE_LIMITER_RESULT_DENIED_DATA_LOAD_FAILED;
import static com.android.profiling.utils.RateLimiterBase.StatsLogger.UNSPECIFIED_FIELD;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;

import android.annotation.Nullable;
import android.app.ActivityManager;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.AnomalyProfilingManager;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.IProfilingAnomalyCallback;
import android.os.IProfilingResultCallback;
import android.os.Looper;
import android.os.Message;
import android.os.ParcelFileDescriptor;
import android.os.ProfilingManager;
import android.os.ProfilingResult;
import android.os.ProfilingTrigger;
import android.os.ProfilingTriggerValueParcel;
import android.os.TestLooperManager;
import android.os.profiling.Flags;
import android.os.profiling.LoggingHelper;
import android.os.profiling.MemoryAnomalyRateLimiter;
import android.os.profiling.PendingProfilingResultStore;
import android.os.profiling.ProfilingAppTriggers;
import android.os.profiling.ProfilingService;
import android.os.profiling.ProfilingService.TracingState;
import android.os.profiling.ProfilingStatsLog;
import android.os.profiling.ProfilingTriggerData;
import android.os.profiling.RateLimiter;
import android.os.profiling.TraceRedactor;
import android.os.profiling.TracingSession;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.profiling.cts.ProfilingTestUtils;
import android.provider.DeviceConfig;
import android.util.Log;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.SystemUtil;
import com.android.modules.utils.testing.ExtendedMockitoRule;
import com.android.profiling.utils.DeviceConfigHelper;
import com.android.profiling.utils.PerfettoMetadata;
import com.android.profiling.utils.RateLimiterBase;

import com.google.common.truth.Expect;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Tests in this class are for testing the ProfilingService directly without the need to get a
 * reference to the service via the call to getSystemService().
 */
@RunWith(AndroidJUnit4.class)
public final class ProfilingServiceTests {

    private static final String APP_PACKAGE_NAME = "com.android.profiling.mts.tests";
    private static final String NOT_THIS_APP_PACKAGE_NAME = "not.my.application";
    private static final String REQUEST_TAG = "some unique string";

    private static final String PERSIST_TEST_DIR = "testdir";
    private static final String PERSIST_RATE_LIMITER_TEST_FILE = "testfile-ratelimiter";
    private static final String PERSIST_MEMORY_RATE_LIMITER_TEST_FILE =
            "testfile-memory-ratelimiter";
    private static final String PERSIST_QUEUE_TEST_FILE = "testfile-queue";
    private static final String PERSIST_APP_TRIGGERS_TEST_FILE = "testfile-app-triggers";
    private static final String PERSIST_SERVICE_STATE_TEST_FILE = "testfile-service-state";

    // Key most and least significant bits are used to generate a unique key specific to each
    // request. Key is used to pair request back to caller and callbacks so test to keep consistent.
    private static final long KEY_MOST_SIG_BITS = 456L;
    private static final long KEY_LEAST_SIG_BITS = 123L;

    private static final int FAKE_UID = 12345;
    private static final int FAKE_UID_2 = 12346;
    private static final int FAKE_UID_3 = 12347;

    // Stub value for tests when system triggered api is not guaranteed to be enabled so
    // {@link ProfilingTrigger#TRIGGER_TYPE_NONE} cannot be accessed. Value is the same as trigger
    // type none. When cleaning up system triggered flag, remove this value and replace with
    // {@link ProfilingTrigger#TRIGGER_TYPE_NONE}.
    private static final int TRIGGER_TYPE_NONE = 0;

    private static final int RATE_LIMITING_0_HOURS_BETWEEN = 0;

    private static final int DEFAULT_LIMIT_PROCESS_SHORT_WINDOW = 5;
    private static final int DEFAULT_LIMIT_PROCESS_MEDIUM_WINDOW = 20;
    private static final int DEFAULT_LIMIT_PROCESS_LONG_WINDOW = 50;
    private static final int DEFAULT_LIMIT_SYSTEM_SHORT_WINDOW = 10;
    private static final int DEFAULT_LIMIT_SYSTEM_MEDIUM_WINDOW = 50;
    private static final int DEFAULT_LIMIT_SYSTEM_LONG_WINDOW = 100;
    private static final int DEFAULT_PROFILING_RUN_COST = 1;
    private static final int DEFAULT_PERSIST_TO_DISK_FREQUENCY = 0;
    private static final int MINUTE_MS = 60 * 1000;
    private static final int HOUR_MS = 60 * MINUTE_MS;
    private static final int DAY_MS = 24 * HOUR_MS;
    private static final int WEEK_MS = 7 * DAY_MS;

    private static final String NOT_SYSTEM_CALLER_SECURITY_EXCEPTION =
            "Calling system only method from non system process.";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule public final Expect expect = Expect.create();

    @Rule public final TemporaryFolder mTemporaryFolder = new TemporaryFolder();

    @Rule
    public final ExtendedMockitoRule mExtendedMockitoRule =
            new ExtendedMockitoRule.Builder().mockStatic(ProfilingStatsLog.class).build();

    @Mock private Process mActiveTrace;

    private Context mContext = ApplicationProvider.getApplicationContext();
    private Instrumentation mInstrumentation;
    private ProfilingService mSpyProfilingService;
    private ProfilingService mRealProfilingService;
    private RateLimiter mRateLimiter;
    private TraceRedactor mTraceRedactor;
    private MemoryAnomalyRateLimiter mMemoryAnomalyRateLimiter;
    private TestLooperManager mLooperManager;

    static class TestInjector extends RateLimiterBase.Injector {
        // This represents the current time, in a real device this would be the real time, for
        // tests this is an emulated timestamp that we can advance to be able to test long time
        // passing required for refreshing rate limiter quotas.
        long mCurrentTime;

        // Quota is used as a helper in tests, it does not influence the algorithm but makes it
        // simple to track when requests are expected to be successful.
        TestQuota mQuota = new TestQuota();

        public void advanceTime(long millis) {
            mCurrentTime += millis;
        }

        @Override
        public long getCurrentTimeMillis() {
            return mCurrentTime;
        }

        public long getTimeToNextHourMs() {
            return HOUR_MS - (getCurrentTimeMillis() % HOUR_MS);
        }

        void consumeQuota(int total) {
            mQuota.mShort -= total;
            mQuota.mMedium -= total;
            mQuota.mLong -= total;
        }
    }

    @Before
    public void setUp() throws Exception {
        MockitoAnnotations.initMocks(this);
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE_TESTING,
                DeviceConfigHelper.DISABLE_DELETE_TEMPORARY_RESULTS,
                false);
        mInstrumentation = InstrumentationRegistry.getInstrumentation();

        // The cts-tradefed harness enforces SELinux mode. This check is necessary
        // for 'atest' runs which do not provide the same guarantee.
        assumeTrue("SELinux should be in enforcing mode", isSELinuxEnforced());

        mContext = spy(ApplicationProvider.getApplicationContext());
        PackageManager mockPm = spy(mContext.getPackageManager());
        doReturn(mockPm).when(mContext).getPackageManager();
        doReturn(new String[] {APP_PACKAGE_NAME}).when(mockPm).getPackagesForUid(FAKE_UID);
        mRealProfilingService = new ProfilingService(mContext);
        mSpyProfilingService = spy(mRealProfilingService);
        mRateLimiter =
                spy(
                        new RateLimiter(
                                new RateLimiterBase.HandlerCallback() {
                                    @Override
                                    public Handler obtainHandler() {
                                        return null;
                                    }
                                }));
        mRateLimiter.initialize();
        mRealProfilingService.mRateLimiter = mRateLimiter;
        mSpyProfilingService.mRateLimiter = mRateLimiter;
        mMemoryAnomalyRateLimiter =
                spy(
                        new MemoryAnomalyRateLimiter(
                                new RateLimiterBase.HandlerCallback() {
                                    @Override
                                    public Handler obtainHandler() {
                                        return mSpyProfilingService.getHandler();
                                    }
                                }));
        mMemoryAnomalyRateLimiter.initialize();
        mRealProfilingService.mMemoryAnomalyRateLimiter = mMemoryAnomalyRateLimiter;
        mSpyProfilingService.mMemoryAnomalyRateLimiter = mMemoryAnomalyRateLimiter;

        // Override the persist file/directory, for both queue and rate limiter, and instead point
        // to our own file/directory in app storage, since the test app context can't access
        // /data/system
        doReturn(true).when(mRateLimiter).setupPersistDir();
        mRateLimiter.mPersistStoreDir = new File(mContext.getFilesDir(), PERSIST_TEST_DIR);
        mRateLimiter.mPersistStoreDir.mkdir();
        mRateLimiter.mPersistFile =
                new File(mRateLimiter.mPersistStoreDir, PERSIST_RATE_LIMITER_TEST_FILE);
        mRateLimiter.mPersistFile.createNewFile();

        doReturn(true).when(mMemoryAnomalyRateLimiter).setupPersistDir();
        mMemoryAnomalyRateLimiter.mPersistStoreDir = mRateLimiter.mPersistStoreDir;
        mMemoryAnomalyRateLimiter.mPersistFile =
                new File(
                        mMemoryAnomalyRateLimiter.mPersistStoreDir,
                        PERSIST_MEMORY_RATE_LIMITER_TEST_FILE);

        doReturn(true).when(mSpyProfilingService).setupPersistPendingProfilingResultStoreFiles();
        mRealProfilingService.mPersistStoreDir = new File(mContext.getFilesDir(), PERSIST_TEST_DIR);
        mSpyProfilingService.mPersistStoreDir = mRealProfilingService.mPersistStoreDir;

        mRealProfilingService.mPersistResultsFile =
                new File(mRealProfilingService.mPersistStoreDir, PERSIST_QUEUE_TEST_FILE);
        mSpyProfilingService.mPersistResultsFile = mRealProfilingService.mPersistResultsFile;
        mRealProfilingService.mPendingProfilingResultStore =
                new PendingProfilingResultStore(mRealProfilingService.mPersistResultsFile);
        mSpyProfilingService.mPendingProfilingResultStore =
                mRealProfilingService.mPendingProfilingResultStore;

        doReturn(true).when(mSpyProfilingService).setupPersistAppTriggerFiles();
        mRealProfilingService.mPersistAppTriggersFile =
                new File(mRealProfilingService.mPersistStoreDir, PERSIST_APP_TRIGGERS_TEST_FILE);
        mSpyProfilingService.mPersistAppTriggersFile =
                mRealProfilingService.mPersistAppTriggersFile;
        mRealProfilingService.mAppTriggers =
                new ProfilingAppTriggers(mRealProfilingService.mPersistAppTriggersFile);
        mSpyProfilingService.mAppTriggers = mRealProfilingService.mAppTriggers;

        doReturn(true).when(mSpyProfilingService).setupPersistServiceStateFiles();
        mRealProfilingService.mPersistServiceStateFile =
                new File(mRealProfilingService.mPersistStoreDir, PERSIST_SERVICE_STATE_TEST_FILE);
        mSpyProfilingService.mPersistServiceStateFile =
                mRealProfilingService.mPersistServiceStateFile;

        // Since we use mock files we can't rely on the setup call that would typically come from
        // initialization of rate limiter, so trigger setup manually.
        mRateLimiter.setupFromPersistedData();
        mMemoryAnomalyRateLimiter.setupFromPersistedData();

        // Override the temp trace path to a temporary folder in app storage. This is necessary
        // because the test app process doesn't have permissions to write to the default system
        // directory.
        ProfilingService.sTempTracePath =
                mTemporaryFolder.newFolder("profiling").getAbsolutePath() + "/";

        doReturn(true).when(mSpyProfilingService).tempProfileExists(any());
        ProfilingTestUtils.mockProfilingStatsLog();

        mTraceRedactor = spy(mSpyProfilingService.mTraceRedactor);
        doReturn(new ProfilingTestUtils.ImmediateExecutor())
                .when(mTraceRedactor)
                .getRedactionThreadExecutor();
        mSpyProfilingService.mTraceRedactor = mTraceRedactor;
    }

    @After
    public void cleanup() throws Exception {
        // Reset the temp trace path to default to avoid affecting other tests.
        ProfilingService.sTempTracePath = "/data/misc/perfetto-traces/profiling/";

        // Delete any local persist files.
        if (mRateLimiter != null && mRateLimiter.mPersistFile != null) {
            mRateLimiter.mPersistFile.delete();
        }
        if (mMemoryAnomalyRateLimiter != null && mMemoryAnomalyRateLimiter.mPersistFile != null) {
            mMemoryAnomalyRateLimiter.mPersistFile.delete();
        }
        if (mRateLimiter != null && mSpyProfilingService.mPersistResultsFile != null) {
            // This doesn't really do anything as the 2 file objects point to the same actual file
            // on disk, but just in case that changes try the delete here too.
            mSpyProfilingService.mPersistResultsFile.delete();
        }
        if (mSpyProfilingService != null && mSpyProfilingService.mPersistServiceStateFile != null) {
            mSpyProfilingService.mPersistServiceStateFile.delete();
        }
        if (mLooperManager != null) {
            mLooperManager.release();
            mLooperManager = null;
        }
        if (mSpyProfilingService != null) {
            mSpyProfilingService.shutdown();
            mSpyProfilingService = null;
        }
        mRealProfilingService = null;
        resetOverriddenConfigs();
    }

    /** Test that registering binder callbacks works as expected. */
    @Test
    public void testRegisterResultCallback() {
        ProfilingResultCallback callback = new ProfilingResultCallback();

        // Register callback.
        mSpyProfilingService.registerResultsCallback(true, callback);

        // Confirm callback is registered.
        assertEquals(
                callback, mSpyProfilingService.mResultCallbacks.get(Binder.getCallingUid()).get(0));
    }

    /** Test that only the callback belonging to the requesting uid is triggered. */
    @Test
    public void testRequestProfiling_OnlyRequestingProcessCallbackTriggered() {
        // Mock traces running check to simulate collection running so it fails early.
        doReturn(true).when(mSpyProfilingService).areAnyTracesRunning();

        ProfilingResultCallback callback = new ProfilingResultCallback();
        ProfilingResultCallback mockProcessCallback = new ProfilingResultCallback();

        // Register callback.
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Add other process callback manually to mock uid.
        List<IProfilingResultCallback> callbacks = Arrays.asList(mockProcessCallback);
        mSpyProfilingService.mResultCallbacks.put(FAKE_UID, callbacks);

        // Confirm both callbacks are registered.
        assertEquals(
                callback, mSpyProfilingService.mResultCallbacks.get(Binder.getCallingUid()).get(0));
        assertEquals(
                mockProcessCallback, mSpyProfilingService.mResultCallbacks.get(FAKE_UID).get(0));

        // Kick off request.
        mSpyProfilingService.requestProfiling(
                ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                null,
                REQUEST_TAG,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                APP_PACKAGE_NAME);

        // Confirm callbacks was triggered for callback registered to this process.
        expect.withMessage("callback.mResultSent").that(callback.mResultSent).isTrue();

        // Confirm callbacks was not triggered for callback registered to other process.
        expect.withMessage("mockProcessCallback.mResultSent")
                .that(mockProcessCallback.mResultSent)
                .isFalse();
    }

    /** Test that multiple callbacks belonging to the requesting uid are all triggered. */
    @Test
    public void testRequestProfiling_MultipleCallbackTriggered() {
        // Mock traces running check to simulate collection running so it fails early.
        doReturn(true).when(mSpyProfilingService).areAnyTracesRunning();

        ProfilingResultCallback callbackOne = new ProfilingResultCallback();
        ProfilingResultCallback callbackTwo = new ProfilingResultCallback();

        // Register callbacks.
        mSpyProfilingService.registerResultsCallback(true, callbackOne);
        mSpyProfilingService.registerResultsCallback(true, callbackTwo);

        // Confirm both callbacks are registered.
        assertEquals(
                callbackOne,
                mSpyProfilingService.mResultCallbacks.get(Binder.getCallingUid()).get(0));
        assertEquals(
                callbackTwo,
                mSpyProfilingService.mResultCallbacks.get(Binder.getCallingUid()).get(1));

        // Kick off request.
        mSpyProfilingService.requestProfiling(
                ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                null,
                REQUEST_TAG,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                APP_PACKAGE_NAME);

        // Confirm callbacks was triggered for callback registered to this process.
        expect.withMessage("callbackOne.mResultSent").that(callbackOne.mResultSent).isTrue();
        expect.withMessage("callbackTwo.mResultSent").that(callbackTwo.mResultSent).isTrue();
    }

    /**
     * Test that requesting profiling while another profiling is in progress fails with correct
     * error codes.
     */
    @Test
    public void testRequestProfiling_ProfilingRunning_Fails() {
        // Mock traces running check to simulate collection running.
        doReturn(true).when(mSpyProfilingService).areAnyTracesRunning();

        // Register callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Kick off request.
        mSpyProfilingService.requestProfiling(
                ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                null,
                REQUEST_TAG,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                APP_PACKAGE_NAME);

        // Confirm result matches failure expectation.
        confirmResultCallback(
                callback,
                null,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                ProfilingResult.ERROR_FAILED_PROFILING_IN_PROGRESS,
                REQUEST_TAG,
                false);
    }

    /**
     * Test that requesting profiling with an invalid request byte array fails with correct error
     * codes.
     */
    @Test
    public void testRequestProfiling_InvalidRequest_Fails() {
        // Bypass traces running check, we're not testing that here.
        doReturn(false).when(mSpyProfilingService).areAnyTracesRunning();

        // Register callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Kick off request.
        mSpyProfilingService.requestProfiling(
                -1, null, REQUEST_TAG, KEY_MOST_SIG_BITS, KEY_LEAST_SIG_BITS, APP_PACKAGE_NAME);

        // Confirm result matches failure expectation.
        confirmResultCallback(
                callback,
                null,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                ProfilingResult.ERROR_FAILED_INVALID_REQUEST,
                REQUEST_TAG,
                true);
    }

    /** Test that requesting where we cannot access the package name fails. */
    @Test
    public void testRequestProfiling_PackageNameNotFound_Fails() {
        // Register callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Kick off request.
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.requestProfiling(
                                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                                        null,
                                        REQUEST_TAG,
                                        KEY_MOST_SIG_BITS,
                                        KEY_LEAST_SIG_BITS,
                                        null));
        assertTrue(throwable.getMessage().contains("not associated with calling uid"));
    }

    /** Test that requesting with a package name not associated with the calling uid fails. */
    @Test
    public void testRequestProfiling_PackageNameNotAssociatedWithCaller_Fails() {
        // Register callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Kick off request.
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.requestProfiling(
                                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                                        null,
                                        REQUEST_TAG,
                                        KEY_MOST_SIG_BITS,
                                        KEY_LEAST_SIG_BITS,
                                        NOT_THIS_APP_PACKAGE_NAME));
        assertEquals(getErrorMessageForPackageDoesNotMatchUid(), throwable.getMessage());
    }

    /** Test that failing rate limiting blocks trace from running. */
    @Test
    public void testRequestProfiling_RateLimitBlocked_Fails() {
        // Bypass traces running check, we're not testing that here.
        doReturn(false).when(mSpyProfilingService).areAnyTracesRunning();

        // Mock rate limiter result to simulate failure case.
        doReturn(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_PROCESS)
                .when(mRateLimiter)
                .isProfilingRequestAllowed(anyInt(), anyInt(), eq(false), any());

        // Register callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Kick off request.
        mSpyProfilingService.requestProfiling(
                ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                null,
                REQUEST_TAG,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                APP_PACKAGE_NAME);

        // Confirm result matches failure expectation.
        confirmResultCallback(
                callback,
                null,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                ProfilingResult.ERROR_FAILED_RATE_LIMIT_PROCESS,
                REQUEST_TAG,
                false);
    }

    /** Test that if we can't contact Perfetto, we'll see an error callback. */
    @Test
    public void testRequestProfiling_Allowed_PerfettoPermissions_Fails() {
        // Throw a RuntimeException when we try to query Perfetto for running traces.
        // This implies that we can't contact Perfetto.
        doThrow(RuntimeException.class).when(mSpyProfilingService).areAnyTracesRunning();

        // Register callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Kick off request.
        mSpyProfilingService.requestProfiling(
                ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                null,
                REQUEST_TAG,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                APP_PACKAGE_NAME);

        // Perfetto cannot be run from this context, ensure it was attempted and failed permissions.
        confirmResultCallback(
                callback,
                null,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                ProfilingResult.ERROR_UNKNOWN,
                REQUEST_TAG,
                true);
        assertEquals("Error communicating with perfetto", callback.mError);
    }

    /** Test that requesting profiling successfully starts profiling when allowed. */
    @Test
    public void testRequestProfiling_Allowed_StartsProfiling() {
        // Bypass traces running check.
        doReturn(false).when(mSpyProfilingService).areAnyTracesRunning();

        // Mock rate limiter to allow.
        doReturn(RateLimiter.RATE_LIMIT_RESULT_ALLOWED)
                .when(mRateLimiter)
                .isProfilingRequestAllowed(anyInt(), anyInt(), eq(false), any());

        // Mock startProfilingProcess to avoid running real perfetto command.
        doReturn(mActiveTrace).when(mSpyProfilingService).startProfilingProcess(any(), anyString());
        doReturn(true).when(mActiveTrace).isAlive();

        // Register callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Kick off request.
        mSpyProfilingService.requestProfiling(
                ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                null,
                REQUEST_TAG,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                APP_PACKAGE_NAME);

        // Verify session in active sessions.
        assertWithMessage("mSpyProfilingService.mActiveTracingSessions.size()")
                .that(mSpyProfilingService.mActiveTracingSessions.size())
                .isEqualTo(1);

        TracingSession session = mSpyProfilingService.mActiveTracingSessions.valueAt(0);
        assertEquals(ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP, session.getProfilingType());
        assertEquals(REQUEST_TAG, session.getTag());
        assertEquals(KEY_MOST_SIG_BITS, session.getKeyMostSigBits());
        assertEquals(KEY_LEAST_SIG_BITS, session.getKeyLeastSigBits());
    }

    /** Test that requesting profiling with invalid params fails during start profiling. */
    @Test
    public void testRequestProfiling_Allowed_InvalidParams_Fails() {
        // Bypass traces running check.
        doReturn(false).when(mSpyProfilingService).areAnyTracesRunning();

        // Mock rate limiter to allow.
        doReturn(RateLimiter.RATE_LIMIT_RESULT_ALLOWED)
                .when(mRateLimiter)
                .isProfilingRequestAllowed(anyInt(), anyInt(), eq(false), any());

        // Register callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Add an invalid parameter to bundle.
        Bundle params = new Bundle();
        params.putString("invalid_key", "invalid_value");

        // Kick off request.
        mSpyProfilingService.requestProfiling(
                ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                params,
                REQUEST_TAG,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                APP_PACKAGE_NAME);

        // Confirm result matches failure expectation.
        confirmResultCallback(
                callback,
                null,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                ProfilingResult.ERROR_FAILED_INVALID_REQUEST,
                REQUEST_TAG,
                true);
    }

    /**
     * Test that requesting profiling fails if starting profiling process throws RuntimeException.
     */
    @Test
    public void testRequestProfiling_Allowed_StartProfilingThrows_Fails() {
        // Bypass traces running check.
        doReturn(false).when(mSpyProfilingService).areAnyTracesRunning();

        // Mock rate limiter to allow.
        doReturn(RateLimiter.RATE_LIMIT_RESULT_ALLOWED)
                .when(mRateLimiter)
                .isProfilingRequestAllowed(anyInt(), anyInt(), eq(false), any());

        // Mock startProfilingProcess to throw RuntimeException.
        doThrow(new RuntimeException("Perfetto failed"))
                .when(mSpyProfilingService)
                .startProfilingProcess(any(), anyString());

        // Register callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Kick off request.
        mSpyProfilingService.requestProfiling(
                ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                null,
                REQUEST_TAG,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                APP_PACKAGE_NAME);

        // Confirm result matches failure expectation.
        confirmResultCallback(
                callback,
                null,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                ProfilingResult.ERROR_UNKNOWN,
                REQUEST_TAG,
                true);
        assertEquals("Perfetto error", callback.mError);
    }

    /**
     * Test that calling addProfilingTriggers with a package name not associated with the calling
     * uid fails.
     */
    @Test
    public void testAddProfilingTriggers_PackageNameNotAssociatedWithCaller_Fails() {
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.addProfilingTriggers(
                                        new ArrayList(), NOT_THIS_APP_PACKAGE_NAME));
        assertEquals(getErrorMessageForPackageDoesNotMatchUid(), throwable.getMessage());
    }

    /**
     * Test that calling addAllProfilingTriggers with a package name not associated with the calling
     * uid fails.
     */
    @Test
    public void testAddAllProfilingTriggers_PackageNameNotAssociatedWithCaller_Fails() {
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.addAllProfilingTriggers(
                                        NOT_THIS_APP_PACKAGE_NAME));
        assertEquals(getErrorMessageForPackageDoesNotMatchUid(), throwable.getMessage());
    }

    /**
     * Test that calling removeProfilingTriggers with a package name not associated with the calling
     * uid fails.
     */
    @Test
    public void testRemoveProfilingTriggers_PackageNameNotAssociatedWithCaller_Fails() {
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.removeProfilingTriggers(
                                        new int[ProfilingTrigger.TRIGGER_TYPE_ANR],
                                        NOT_THIS_APP_PACKAGE_NAME));
        assertEquals(getErrorMessageForPackageDoesNotMatchUid(), throwable.getMessage());
    }

    /**
     * Test that calling clearProfilingTriggers with a package name not associated with the calling
     * uid fails.
     */
    @Test
    public void testClearProfilingTriggers_PackageNameNotAssociatedWithCaller_Fails() {
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.clearProfilingTriggers(
                                        NOT_THIS_APP_PACKAGE_NAME));
        assertEquals(getErrorMessageForPackageDoesNotMatchUid(), throwable.getMessage());
    }

    /**
     * Test that calling processTrigger with request running trace trigger and a package name not
     * associated with the calling uid fails.
     */
    @Test
    public void testProcessAppRequestTrigger_PackageNameNotAssociatedWithCaller_Fails() {
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.processTrigger(
                                        FAKE_UID,
                                        NOT_THIS_APP_PACKAGE_NAME,
                                        ProfilingTrigger.TRIGGER_TYPE_APP_REQUEST_RUNNING_TRACE,
                                        null,
                                        null));
        assertEquals(getErrorMessageForPackageDoesNotMatchUid(), throwable.getMessage());
    }

    /**
     * Test that calling processTrigger with trigger other than request running trace trigger and a
     * calling uid not belonging to the system fails.
     */
    @Test
    public void testProcessTrigger_CallerNotSystem_Fails() {
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.processTrigger(
                                        FAKE_UID,
                                        APP_PACKAGE_NAME,
                                        ProfilingTrigger.TRIGGER_TYPE_ANR,
                                        null,
                                        null));
        assertEquals("Calling system only method from non system process.", throwable.getMessage());
    }

    /** Test that checking if any traces are running works when trace is running. */
    @Test
    public void testAreAnyTracesRunning_True() {
        // Ensure no active tracing sessions tracked.
        mSpyProfilingService.mActiveTracingSessions.clear();
        assertFalse(mSpyProfilingService.areAnyTracesRunning());

        // Create a tracing session.
        TracingSession tracingSession =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        123,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);

        // Mock tracing session to be running.
        doReturn(true).when(mActiveTrace).isAlive();

        // Add trace to session and session to ProfilingService tracked sessions.
        tracingSession.setActiveTrace(mActiveTrace);
        mSpyProfilingService.mActiveTracingSessions.put(
                (new UUID(KEY_MOST_SIG_BITS, KEY_LEAST_SIG_BITS)).toString(), tracingSession);

        // Confirm check returns that a trace is running.
        assertTrue(mSpyProfilingService.areAnyTracesRunning());
    }

    /** Test that checking if any traces are running works when trace is not running. */
    @Test
    public void testAreAnyTracesRunning_False() {
        mSpyProfilingService.mActiveTracingSessions.clear();
        assertEquals(0, mSpyProfilingService.mActiveTracingSessions.size());
        assertFalse(mSpyProfilingService.areAnyTracesRunning());

        TracingSession tracingSession =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        123,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        mSpyProfilingService.mActiveTracingSessions.put(
                (new UUID(KEY_MOST_SIG_BITS, KEY_LEAST_SIG_BITS)).toString(), tracingSession);

        // Confirm no traces are running because the 1 we added is not in a running state.
        assertFalse(mSpyProfilingService.areAnyTracesRunning());
    }

    /** Test that cleaning up active traces list works correctly. */
    @Test
    public void testActiveTracesCleanup() {
        mSpyProfilingService.mActiveTracingSessions.clear();
        assertEquals(0, mSpyProfilingService.mActiveTracingSessions.size());
        assertFalse(mSpyProfilingService.areAnyTracesRunning());

        TracingSession tracingSession =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        123,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        mSpyProfilingService.mActiveTracingSessions.put(
                (new UUID(KEY_MOST_SIG_BITS, KEY_LEAST_SIG_BITS)).toString(), tracingSession);

        // Confirm the session was added.
        assertEquals(1, mSpyProfilingService.mActiveTracingSessions.size());

        // Confirm no traces are running because the 1 we added is not in a running state.
        assertFalse(mSpyProfilingService.areAnyTracesRunning());

        // Now run a cleanup of the non running session.
        mSpyProfilingService.cleanupActiveTracingSessions();

        // Confirm the non running session was cleaned up.
        assertEquals(0, mSpyProfilingService.mActiveTracingSessions.size());
    }

    /** Test that request cancel trace does nothing if no trace is running. */
    @Test
    public void testRequestCancel_NotRunning() {
        // Ensure no active tracing sessions tracked.
        mSpyProfilingService.mActiveTracingSessions.clear();
        assertFalse(mSpyProfilingService.areAnyTracesRunning());

        // Register callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Request cancellation.
        mSpyProfilingService.requestCancel(KEY_MOST_SIG_BITS, KEY_LEAST_SIG_BITS);

        // Confirm callback was not triggered with a result because there was no trace to stop.
        assertFalse(callback.mResultSent);
    }

    /**
     * Test that cancelling an active profiling session works correctly when an active session
     * matching the criteria is found.
     */
    @Test
    public void testStopActiveProfiling_Success() {
        doNothing().when(mSpyProfilingService).enforceSystemCaller();
        mSpyProfilingService.mActiveTracingSessions.clear();

        // Set up a TestLooperManager to control the handler thread.
        mLooperManager = setupTestLooper(mSpyProfilingService);

        // Create a running tracing session that matches the criteria
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        ProfilingTrigger.TRIGGER_TYPE_COLD_START);

        mSpyProfilingService.mActiveTracingSessions.put(session.getKey(), session);

        // Call cancelActiveProfiling with matching parameters
        mSpyProfilingService.stopActiveProfiling(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_COLD_START);

        // Run the handler callbacks immediately.
        executePendingMessages();

        // Verify stopProfiling was actually called
        verify(mSpyProfilingService)
                .stopProfiling(
                        eq(session), eq(LoggingHelper.PROFILING_STOPPED_REASON_SYSTEM_REQUESTED));
    }

    /**
     * Test that cancelling an active profiling session does nothing if no matching session is
     * found.
     */
    @Test
    public void testStopActiveProfiling_NoMatchingSession() {
        doNothing().when(mSpyProfilingService).enforceSystemCaller();
        mSpyProfilingService.mActiveTracingSessions.clear();

        // Set up a TestLooperManager to control the handler thread.
        mLooperManager = setupTestLooper(mSpyProfilingService);

        // Add a non-matching session
        TracingSession nonMatchingSession =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        FAKE_UID_2,
                        NOT_THIS_APP_PACKAGE_NAME,
                        "other_tag",
                        KEY_MOST_SIG_BITS + 1,
                        KEY_LEAST_SIG_BITS + 1,
                        ProfilingTrigger.TRIGGER_TYPE_COLD_START);

        mSpyProfilingService.mActiveTracingSessions.put(
                nonMatchingSession.getKey(), nonMatchingSession);

        // Call cancelActiveProfiling with parameters that won't match any active session
        mSpyProfilingService.stopActiveProfiling(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_COLD_START);

        // Run the handler callbacks immediately.
        executePendingMessages();

        // Verify that stopProfiling was never called
        verify(mSpyProfilingService, never()).stopProfiling(any(TracingSession.class), anyInt());
    }

    @Test
    public void testStopActiveProfiling_TriggerTypeUnsupported() {
        doNothing().when(mSpyProfilingService).enforceSystemCaller();

        // Calling cancelActiveProfiling with TRIGGER_TYPE_ANR will be ignored.
        mSpyProfilingService.stopActiveProfiling(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANR);

        // Code returns early, it never calls getHandler.
        verify(mSpyProfilingService, never()).getHandler();
    }

    /**
     * Test that calling cancelActiveProfiling from a non-system caller throws SecurityException.
     */
    @Test
    public void testStopActiveProfiling_CallerNotSystem_Fails() {
        // Do NOT mock enforceSystemCaller to allow it to throw an exception

        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.stopActiveProfiling(
                                        FAKE_UID,
                                        APP_PACKAGE_NAME,
                                        ProfilingTrigger.TRIGGER_TYPE_COLD_START));
        assertEquals(NOT_SYSTEM_CALLER_SECURITY_EXCEPTION, throwable.getMessage());

        // Verify that stopProfiling was never called
        verify(mSpyProfilingService, never()).stopProfiling(any(TracingSession.class), anyInt());
    }

    /** Test that rate limiter correctly persists and restores data. */
    @Test
    public void testRateLimiter_PersistAndRestore() throws Exception {
        overrideRateLimiterDefaults();

        // Remove all records
        long currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsMedium().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsLong().removeOlderThan(currentTimeMillis);

        // Add some records. Since records are being added directly rather than through normal
        // request flow, this will not trigger a persist regardless of persist frequency.
        getRateLimiterPastRunsShort().add(1, 1, currentTimeMillis - 1000);
        getRateLimiterPastRunsMedium().add(1, 1, currentTimeMillis - 1000);
        getRateLimiterPastRunsLong().add(1, 1, currentTimeMillis - 1000);
        getRateLimiterPastRunsMedium().add(2, 1, currentTimeMillis - (60 * 60 * 1000) - 1000);
        getRateLimiterPastRunsLong().add(2, 1, currentTimeMillis - (60 * 60 * 1000) - 1000);
        getRateLimiterPastRunsLong().add(2, 1, currentTimeMillis - (24 * 60 * 60 * 1000) - 1000);

        // Store a copy of the backing data for each type
        RateLimiterBase.CollectionEntry[] shortEntriesOriginal =
                getRateLimiterPastRunsShort().getEntriesCopy();
        RateLimiterBase.CollectionEntry[] mediumEntriesOriginal =
                getRateLimiterPastRunsMedium().getEntriesCopy();
        RateLimiterBase.CollectionEntry[] longEntriesOriginal =
                getRateLimiterPastRunsLong().getEntriesCopy();

        // Confirm collections are correct size.
        assertEquals(1, shortEntriesOriginal.length);
        assertEquals(2, mediumEntriesOriginal.length);
        assertEquals(3, longEntriesOriginal.length);

        // Manually set dirty to true because we modified past runs directly.
        mRateLimiter.mNeedsPersistToDisk = true;

        // Now persist the records to disk
        mRateLimiter.persistToDisk();

        // Remove all records again
        currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsMedium().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsLong().removeOlderThan(currentTimeMillis);

        // Confirm records have been removed
        assertEquals(0, getRateLimiterPastRunsShort().getEntriesCopy().length);
        assertEquals(0, getRateLimiterPastRunsMedium().getEntriesCopy().length);
        assertEquals(0, getRateLimiterPastRunsLong().getEntriesCopy().length);

        // Now load the persisted records from disk using the overridden files we set up earlier.
        mRateLimiter.setupFromPersistedData();

        // Finally, verify the records.
        confirmRateLimiterEntriesEqual(
                shortEntriesOriginal, getRateLimiterPastRunsShort().getEntriesCopy());
        confirmRateLimiterEntriesEqual(
                mediumEntriesOriginal, getRateLimiterPastRunsMedium().getEntriesCopy());
        confirmRateLimiterEntriesEqual(
                longEntriesOriginal, getRateLimiterPastRunsLong().getEntriesCopy());
    }

    /** Test that hasQuota does not record cost. */
    @Test
    public void testRateLimiter_HasQuotaDoesNotRecordCost() throws Exception {
        overrideRateLimiterDefaults();

        long currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);

        assertEquals(0, getRateLimiterPastRunsShort().getEntriesCopy().length);

        // Check quota with shouldLog = false.
        int status =
                mRateLimiter.hasQuota(
                        FAKE_UID,
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        false,
                        null,
                        /* shouldLog= */ false);
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_ALLOWED, status);

        // Verify that no record was added.
        assertEquals(0, getRateLimiterPastRunsShort().getEntriesCopy().length);

        // Verify that no statsd atom was emitted.
        verify(
                () ->
                        ProfilingStatsLog.write(
                                eq(ProfilingStatsLog.PROFILING_RATE_LIMITER_CHECK),
                                anyInt(),
                                anyBoolean(),
                                anyInt(),
                                anyLong(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyBoolean()),
                never());
    }

    /** Test that hasQuota with shouldLog=true emits telemetry. */
    @Test
    public void testRateLimiter_HasQuotaWithLoggingLogsStats() throws Exception {
        overrideRateLimiterDefaults();

        long currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);

        // Check quota with shouldLog = true.
        int status =
                mRateLimiter.hasQuota(
                        FAKE_UID,
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        false,
                        null,
                        /* shouldLog= */ true);
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_ALLOWED, status);

        // Verify that statsd atom was emitted.
        verify(
                () ->
                        ProfilingStatsLog.write(
                                eq(ProfilingStatsLog.PROFILING_RATE_LIMITER_CHECK),
                                anyInt(),
                                anyBoolean(),
                                anyInt(),
                                anyLong(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyBoolean()),
                times(3));
    }

    /** Test that hasQuota when data load is incomplete returns blocked and does not log stats. */
    @Test
    public void testRateLimiter_DataLoadIncomplete_HasQuotaDoesNotLogStats() throws Exception {
        overrideRateLimiterDefaults();

        // Simulate incomplete / failed data loading.
        mRateLimiter.mDataLoaded.set(false);

        // Check quota (shouldLog = false).
        int status =
                mRateLimiter.hasQuota(
                        FAKE_UID,
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        false,
                        null,
                        /* shouldLog= */ false);
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_SYSTEM, status);

        // Verify that no statsd atom was emitted.
        verify(
                () ->
                        ProfilingStatsLog.write(
                                eq(ProfilingStatsLog.PROFILING_RATE_LIMITER_CHECK),
                                anyInt(),
                                anyBoolean(),
                                anyInt(),
                                anyLong(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyBoolean()),
                never());
    }

    /**
     * Test that hasQuota with shouldLog=true when data load is incomplete returns blocked and logs
     * stats.
     */
    @Test
    public void testRateLimiter_DataLoadIncomplete_HasQuotaWithLoggingLogsStats() throws Exception {
        overrideRateLimiterDefaults();

        // Simulate incomplete / failed data loading.
        mRateLimiter.mDataLoaded.set(false);

        // Check quota with shouldLog = true.
        int status =
                mRateLimiter.hasQuota(
                        FAKE_UID,
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        false,
                        null,
                        /* shouldLog= */ true);
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_SYSTEM, status);

        // Verify that statsd atom was emitted with DENIED_DATA_LOAD_FAILED.
        verify(
                () ->
                        ProfilingStatsLog.write(
                                eq(ProfilingStatsLog.PROFILING_RATE_LIMITER_CHECK),
                                eq(FAKE_UID),
                                anyBoolean(),
                                eq(PROFILING_RATE_LIMITER_RESULT_DENIED_DATA_LOAD_FAILED),
                                anyLong(),
                                eq(UNSPECIFIED_FIELD),
                                eq(UNSPECIFIED_FIELD),
                                eq(UNSPECIFIED_FIELD),
                                eq(UNSPECIFIED_FIELD),
                                eq(UNSPECIFIED_FIELD),
                                anyBoolean()),
                times(1));
    }

    /** Test that recordQuota records cost. */
    @Test
    public void testRateLimiter_RecordQuotaRecordsCost() throws Exception {
        overrideRateLimiterDefaults();

        long currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);

        assertEquals(0, getRateLimiterPastRunsShort().getEntriesCopy().length);

        // Record quota.
        mRateLimiter.recordQuota(FAKE_UID, ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP, false);

        // Verify that a record was added.
        assertEquals(1, getRateLimiterPastRunsShort().getEntriesCopy().length);
        assertEquals(FAKE_UID, getRateLimiterPastRunsShort().getEntriesCopy()[0].mUid);
    }

    /**
     * Test that rate limiter handles no persist file correctly.
     *
     * <p>- Test setup ensures records are empty and that no file exists. - Rate limiter is expected
     * to handle no file as a "profiling has never been used" state, resulting in the records
     * remaining empty and data load being marked complete.
     */
    @Test
    public void testRateLimiter_NoPersistFile() throws Exception {
        overrideRateLimiterDefaults();

        // Ensure file doesn't exist
        mRateLimiter.mPersistFile.delete();

        // Remove all records
        long currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsMedium().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsLong().removeOlderThan(currentTimeMillis);

        // Confirm records have been removed
        assertEquals(0, getRateLimiterPastRunsShort().getEntriesCopy().length);
        assertEquals(0, getRateLimiterPastRunsMedium().getEntriesCopy().length);
        assertEquals(0, getRateLimiterPastRunsLong().getEntriesCopy().length);

        // Now load the persisted records from disk using the overridden files we set up earlier.
        mRateLimiter.setupFromPersistedData();

        // Confirm load is marked complete
        assertTrue(mRateLimiter.mDataLoaded.get());

        // Confirm records are still empty
        expect.withMessage("getRateLimiterPastRunsShort().getEntriesCopy().length")
                .that(getRateLimiterPastRunsShort().getEntriesCopy().length)
                .isEqualTo(0);
        expect.withMessage("getRateLimiterPastRunsMedium().getEntriesCopy().length")
                .that(getRateLimiterPastRunsMedium().getEntriesCopy().length)
                .isEqualTo(0);
        expect.withMessage("getRateLimiterPastRunsLong().getEntriesCopy().length")
                .that(getRateLimiterPastRunsLong().getEntriesCopy().length)
                .isEqualTo(0);
    }

    /**
     * Test that rate limiter handles an empty persist file correctly.
     *
     * <ul>
     *   <li>Test setup ensures records are empty and that an empty file exists.
     *   <li>Rate limiter is expected to handle the empty file as a "profiling has never been used"
     *       state, resulting in the records remaining empty and data load being marked complete.
     * </ul>
     */
    @Test
    public void testRateLimiter_EmptyPersistFile() throws Exception {
        overrideRateLimiterDefaults();

        // Ensure file exists and is empty
        mRateLimiter.mPersistFile.delete();
        mRateLimiter.mPersistFile.createNewFile();
        assertTrue(mRateLimiter.mPersistFile.exists());

        // Remove all records
        long currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsMedium().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsLong().removeOlderThan(currentTimeMillis);

        // Confirm records have been removed
        assertEquals(0, getRateLimiterPastRunsShort().getEntriesCopy().length);
        assertEquals(0, getRateLimiterPastRunsMedium().getEntriesCopy().length);
        assertEquals(0, getRateLimiterPastRunsLong().getEntriesCopy().length);

        // Now load the persisted records from disk using the overridden files we set up earlier.
        mRateLimiter.setupFromPersistedData();

        // Confirm load is marked complete
        assertTrue(mRateLimiter.mDataLoaded.get());

        // Confirm records are still empty
        expect.withMessage("getRateLimiterPastRunsShort().getEntriesCopy().length")
                .that(getRateLimiterPastRunsShort().getEntriesCopy().length)
                .isEqualTo(0);
        expect.withMessage("getRateLimiterPastRunsMedium().getEntriesCopy().length")
                .that(getRateLimiterPastRunsMedium().getEntriesCopy().length)
                .isEqualTo(0);
        expect.withMessage("getRateLimiterPastRunsLong().getEntriesCopy().length")
                .that(getRateLimiterPastRunsLong().getEntriesCopy().length)
                .isEqualTo(0);
    }

    /**
     * Test that rate limiter handles a invalid persist file with remediation success correctly.
     *
     * <ul>
     *   <li>Test setup ensures records are empty, that a file with contents not of expected proto
     *       type exists, and that remediation succeeds.
     *   <li>Rate limiter is expected to handle the invalid file contents by attempting remediation
     *       and succeeding, resulting in stub records being added and data load being marked
     *       complete.
     * </ul>
     */
    @Test
    public void testRateLimiter_BadFile_RemediateSuccess() throws Exception {
        overrideRateLimiterDefaults();

        // Ensure file exists and is written with data not matching proto expectation
        mRateLimiter.mPersistFile.delete();
        mRateLimiter.mPersistFile.createNewFile();
        FileOutputStream fileOutputStream = new FileOutputStream(mRateLimiter.mPersistFile);
        fileOutputStream.write("some text that is definitely not a proto".getBytes());
        fileOutputStream.close();

        // Remove all records
        long currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsMedium().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsLong().removeOlderThan(currentTimeMillis);

        // Confirm records have been removed
        assertEquals(0, getRateLimiterPastRunsShort().getEntriesCopy().length);
        assertEquals(0, getRateLimiterPastRunsMedium().getEntriesCopy().length);
        assertEquals(0, getRateLimiterPastRunsLong().getEntriesCopy().length);

        // Now load the persisted records from disk using the overridden files we set up earlier.
        mRateLimiter.setupFromPersistedData();

        // Confirm load is marked complete
        assertTrue(mRateLimiter.mDataLoaded.get());

        // Confirm fake records have been added
        expect.withMessage("getRateLimiterPastRunsShort().getEntriesCopy().length")
                .that(getRateLimiterPastRunsShort().getEntriesCopy().length)
                .isEqualTo(1);
        expect.withMessage("getRateLimiterPastRunsShort().getEntriesCopy()[0].mCost")
                .that(getRateLimiterPastRunsShort().getEntriesCopy()[0].mCost)
                .isEqualTo(Integer.MAX_VALUE);
        expect.withMessage("getRateLimiterPastRunsMedium().getEntriesCopy().length")
                .that(getRateLimiterPastRunsMedium().getEntriesCopy().length)
                .isEqualTo(1);
        expect.withMessage("getRateLimiterPastRunsMedium().getEntriesCopy()[0].mCost")
                .that(getRateLimiterPastRunsMedium().getEntriesCopy()[0].mCost)
                .isEqualTo(Integer.MAX_VALUE);
        expect.withMessage("getRateLimiterPastRunsLong().getEntriesCopy().length")
                .that(getRateLimiterPastRunsLong().getEntriesCopy().length)
                .isEqualTo(1);
        expect.withMessage("getRateLimiterPastRunsLong().getEntriesCopy()[0].mCost")
                .that(getRateLimiterPastRunsLong().getEntriesCopy()[0].mCost)
                .isEqualTo(Integer.MAX_VALUE);
    }

    /**
     * Test that rate limiter handles a invalid persist file with remediation failure correctly.
     *
     * <ul>
     *   <li>Test setup ensures records are empty, that a file with contents not of expected proto
     *       type exists, and that remediation fails.
     *   <li>Rate limiter is expected to handle the invalid file contents by attempting remediation
     *       and failing, resulting in records remaining empty and data load being marked
     *       incomplete.
     * </ul>
     */
    @Test
    public void testRateLimiter_BadFile_RemediateFailure() throws Exception {
        overrideRateLimiterDefaults();

        // Mock failure of handleBadFile.
        doReturn(false).when(mRateLimiter).handleBadFile();

        // Ensure file exists and is written with data not matching proto expectation
        mRateLimiter.mPersistFile.delete();
        mRateLimiter.mPersistFile.createNewFile();
        FileOutputStream fileOutputStream = new FileOutputStream(mRateLimiter.mPersistFile);
        fileOutputStream.write("some text that is definitely not a proto".getBytes());
        fileOutputStream.close();

        // Remove all records
        long currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsMedium().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsLong().removeOlderThan(currentTimeMillis);

        // Confirm records have been removed
        assertEquals(0, getRateLimiterPastRunsShort().getEntriesCopy().length);
        assertEquals(0, getRateLimiterPastRunsMedium().getEntriesCopy().length);
        assertEquals(0, getRateLimiterPastRunsLong().getEntriesCopy().length);

        // Now load the persisted records from disk using the overridden files we set up earlier.
        mRateLimiter.setupFromPersistedData();

        // Confirm load is marked incomplete
        assertFalse(mRateLimiter.mDataLoaded.get());

        // Confirm records are still empty
        expect.withMessage("getRateLimiterPastRunsShort().getEntriesCopy().length")
                .that(getRateLimiterPastRunsShort().getEntriesCopy().length)
                .isEqualTo(0);
        expect.withMessage("getRateLimiterPastRunsMedium().getEntriesCopy().length")
                .that(getRateLimiterPastRunsMedium().getEntriesCopy().length)
                .isEqualTo(0);
        expect.withMessage("getRateLimiterPastRunsLong().getEntriesCopy().length")
                .that(getRateLimiterPastRunsLong().getEntriesCopy().length)
                .isEqualTo(0);
    }

    /** Test that rate limiter check for request allows as expected. */
    @Test
    public void testRateLimiter_RequestAllow() throws Exception {
        overrideRateLimiterDefaults();

        // Send a request for profiling.
        int result =
                mRateLimiter.isProfilingRequestAllowed(
                        FAKE_UID, ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, false, null);

        // Confirm request passes as allowed.
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_ALLOWED, result);

        // Confirm that persist to disk was attempted.
        verify(mRateLimiter, times(1)).maybePersistToDisk();

        // Confirm that statsd atoms were emitted for the check.
        verify(
                () ->
                        ProfilingStatsLog.write(
                                eq(ProfilingStatsLog.PROFILING_RATE_LIMITER_CHECK),
                                anyInt(),
                                anyBoolean(),
                                anyInt(),
                                anyLong(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyInt(),
                                anyBoolean()),
                times(3));
    }

    /**
     * Test that rate limiter check for request denies for process short window limit as expected.
     */
    @Test
    public void testRateLimiter_RequestDeny_ProcessShortWindow() throws Exception {
        overrideRateLimiterDefaults();

        // Add a fake run to the same UID with a cost value equal to the process limit but lower
        // than system limit for this time bucket so that it passes system but fails process.
        getRateLimiterPastRunsShort()
                .add(FAKE_UID, DEFAULT_LIMIT_PROCESS_SHORT_WINDOW, System.currentTimeMillis());

        // Send a request for profiling.
        int result =
                mRateLimiter.isProfilingRequestAllowed(
                        FAKE_UID, ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, false, null);

        // Confirm request is denied with process reason.
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_PROCESS, result);
    }

    /**
     * Test that rate limiter check for request denies for process medium window limit as expected.
     */
    @Test
    public void testRateLimiter_RequestDeny_ProcessMediumWindow() throws Exception {
        overrideRateLimiterDefaults();

        // Add a fake run to the same UID with a cost value equal to the process limit but lower
        // than system limit for this time bucket so that it passes system but fails process.
        getRateLimiterPastRunsMedium()
                .add(FAKE_UID, DEFAULT_LIMIT_PROCESS_MEDIUM_WINDOW, System.currentTimeMillis());

        // Send a request for profiling.
        int result =
                mRateLimiter.isProfilingRequestAllowed(
                        FAKE_UID, ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, false, null);

        // Confirm request is denied with process reason.
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_PROCESS, result);
    }

    /**
     * Test that rate limiter check for request denies for process long window limit as expected.
     */
    @Test
    public void testRateLimiter_RequestDeny_ProcessLongWindow() throws Exception {
        overrideRateLimiterDefaults();

        // Add a fake run to the same UID with a cost value equal to the process limit but lower
        // than system limit for this time bucket so that it passes system but fails process.
        getRateLimiterPastRunsLong()
                .add(FAKE_UID, DEFAULT_LIMIT_PROCESS_LONG_WINDOW, System.currentTimeMillis());

        // Send a request for profiling.
        int result =
                mRateLimiter.isProfilingRequestAllowed(
                        FAKE_UID, ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, false, null);

        // Confirm request is denied with process reason.
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_PROCESS, result);
    }

    /**
     * Test that rate limiter check for request denies for system short window limit as expected.
     */
    @Test
    public void testRateLimiter_RequestDeny_SystemShortWindow() throws Exception {
        overrideRateLimiterDefaults();

        // Add a fake run to a different UID than will be used for the request, with a cost value
        // equal to the system limit for this time bucket.
        getRateLimiterPastRunsShort()
                .add(FAKE_UID_2, DEFAULT_LIMIT_SYSTEM_SHORT_WINDOW, System.currentTimeMillis());

        // Send a request for profiling.
        int result =
                mRateLimiter.isProfilingRequestAllowed(
                        FAKE_UID, ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, false, null);

        // Confirm request is denied with system reason.
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_SYSTEM, result);
    }

    /**
     * Test that rate limiter check for request denies for system medium window limit as expected.
     */
    @Test
    public void testRateLimiter_RequestDeny_SystemMediumWindow() throws Exception {
        overrideRateLimiterDefaults();

        // Add a fake run to a different UID than will be used for the request, with a cost value
        // equal to the system limit for this time bucket.
        getRateLimiterPastRunsMedium()
                .add(FAKE_UID_2, DEFAULT_LIMIT_SYSTEM_MEDIUM_WINDOW, System.currentTimeMillis());

        // Send a request for profiling.
        int result =
                mRateLimiter.isProfilingRequestAllowed(
                        FAKE_UID, ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, false, null);

        // Confirm request is denied with system reason.
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_SYSTEM, result);
    }

    /** Test that rate limiter check for request denies for system long window limit as expected. */
    @Test
    public void testRateLimiter_RequestDeny_SystemLongWindow() throws Exception {
        overrideRateLimiterDefaults();

        // Add a fake run to a different UID than will be used for the request, with a cost value
        // equal to the system limit for this time bucket.
        getRateLimiterPastRunsLong()
                .add(FAKE_UID_2, DEFAULT_LIMIT_SYSTEM_LONG_WINDOW, System.currentTimeMillis());

        // Send a request for profiling.
        int result =
                mRateLimiter.isProfilingRequestAllowed(
                        FAKE_UID, ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, false, null);

        // Confirm request is denied with system reason.
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_SYSTEM, result);
    }

    /** Test that rate limiter check for trigger allows as expected. */
    @Test
    public void testRateLimiter_TriggeredAllow() throws Exception {
        overrideRateLimiterDefaults();

        // Send a request for a trigger.
        int result =
                mRateLimiter.isProfilingRequestAllowed(
                        FAKE_UID, ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, true, null);

        // Confirm request passes as allowed.
        assertEquals(RateLimiter.RATE_LIMIT_RESULT_ALLOWED, result);
    }

    /** Test that rate limiter check for trigger denies when expected. */
    @Test
    public void testRateLimiter_TriggerDeny() throws Exception {
        overrideRateLimiterDefaults();

        // Add a fake run with a high cost value.
        getRateLimiterPastRunsShort().add(FAKE_UID, 1000, System.currentTimeMillis());

        // Send a request for a trigger.
        int result =
                mRateLimiter.isProfilingRequestAllowed(
                        FAKE_UID, ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, true, null);

        // Confirm request does not pass as allowed.
        assertNotEquals(RateLimiter.RATE_LIMIT_RESULT_ALLOWED, result);
    }

    /** Test that default time bucket durations match 1 hour, 1 day, and 7 days. */
    @Test
    public void testRateLimiter_DefaultTimeBucketDurations() throws Exception {
        assertEquals(3, mRateLimiter.mPastRuns.size());
        assertEquals(
                RateLimiter.DEFAULT_RATE_LIMIT_SHORT_WINDOW_DURATION_MS,
                mRateLimiter.mPastRuns.get(0).getTimeRangeMs());
        assertEquals(
                RateLimiter.DEFAULT_RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS,
                mRateLimiter.mPastRuns.get(1).getTimeRangeMs());
        assertEquals(
                RateLimiter.DEFAULT_RATE_LIMIT_LONG_WINDOW_DURATION_MS,
                mRateLimiter.mPastRuns.get(2).getTimeRangeMs());
    }

    /** Test that custom time bucket durations are applied on initialization. */
    @Test
    public void testRateLimiter_Initialization_CustomProperties() throws Exception {
        long customShort = 7 * 24 * 60 * 60 * 1000L; // 1 week
        long customMedium = 14 * 24 * 60 * 60 * 1000L; // 2 weeks
        long customLong = 28 * 24 * 60 * 60 * 1000L; // 4 weeks
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.RATE_LIMIT_SHORT_WINDOW_DURATION_MS,
                String.valueOf(customShort));
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS,
                String.valueOf(customMedium));
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.RATE_LIMIT_LONG_WINDOW_DURATION_MS,
                String.valueOf(customLong));

        RateLimiter customRateLimiter =
                new RateLimiter(
                        new RateLimiterBase.HandlerCallback() {
                            @Override
                            public Handler obtainHandler() {
                                return null;
                            }
                        });
        customRateLimiter.initialize();

        assertEquals(3, customRateLimiter.mPastRuns.size());
        assertEquals(customShort, customRateLimiter.mPastRuns.get(0).getTimeRangeMs());
        assertEquals(customMedium, customRateLimiter.mPastRuns.get(1).getTimeRangeMs());
        assertEquals(customLong, customRateLimiter.mPastRuns.get(2).getTimeRangeMs());
    }

    /** Test that invalid non-ascending durations on initialization fall back to defaults. */
    @Test
    public void testRateLimiter_Initialization_InvalidDurationsFallbackToDefaults()
            throws Exception {
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.RATE_LIMIT_SHORT_WINDOW_DURATION_MS,
                String.valueOf(5000L));
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS,
                String.valueOf(2000L));
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.RATE_LIMIT_LONG_WINDOW_DURATION_MS,
                String.valueOf(1000L));

        RateLimiter customRateLimiter =
                new RateLimiter(
                        new RateLimiterBase.HandlerCallback() {
                            @Override
                            public Handler obtainHandler() {
                                return null;
                            }
                        });
        customRateLimiter.initialize();

        assertEquals(3, customRateLimiter.mPastRuns.size());
        assertEquals(
                RateLimiter.DEFAULT_RATE_LIMIT_SHORT_WINDOW_DURATION_MS,
                customRateLimiter.mPastRuns.get(0).getTimeRangeMs());
        assertEquals(
                RateLimiter.DEFAULT_RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS,
                customRateLimiter.mPastRuns.get(1).getTimeRangeMs());
        assertEquals(
                RateLimiter.DEFAULT_RATE_LIMIT_LONG_WINDOW_DURATION_MS,
                customRateLimiter.mPastRuns.get(2).getTimeRangeMs());
    }

    /** Test that window-based max costs are properly configured on initialization. */
    @Test
    public void testRateLimiter_Initialization_CustomMaxCosts() throws Exception {
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE, DeviceConfigHelper.MAX_COST_SYSTEM_SHORT_WINDOW, 25);
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE, DeviceConfigHelper.MAX_COST_PROCESS_SHORT_WINDOW, 15);
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE, DeviceConfigHelper.MAX_COST_SYSTEM_MEDIUM_WINDOW, 65);
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.MAX_COST_PROCESS_MEDIUM_WINDOW,
                35);
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE, DeviceConfigHelper.MAX_COST_SYSTEM_LONG_WINDOW, 180);
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE, DeviceConfigHelper.MAX_COST_PROCESS_LONG_WINDOW, 45);

        RateLimiter customRateLimiter =
                new RateLimiter(
                        new RateLimiterBase.HandlerCallback() {
                            @Override
                            public Handler obtainHandler() {
                                return null;
                            }
                        });
        customRateLimiter.initialize();

        assertEquals(25, customRateLimiter.mPastRuns.get(0).getMaxCost());
        assertEquals(15, customRateLimiter.mPastRuns.get(0).getMaxCostPerUid());
        assertEquals(65, customRateLimiter.mPastRuns.get(1).getMaxCost());
        assertEquals(35, customRateLimiter.mPastRuns.get(1).getMaxCostPerUid());
        assertEquals(180, customRateLimiter.mPastRuns.get(2).getMaxCost());
        assertEquals(45, customRateLimiter.mPastRuns.get(2).getMaxCostPerUid());
    }

    /** Test that time bucket durations can be dynamically updated via maybeUpdateConfigs. */
    @Test
    public void testRateLimiter_DynamicTimeBucketDurationUpdate() throws Exception {
        Map<String, String> propertiesMap = new HashMap<>();
        long newBucket1Duration = 2 * 60 * 60 * 1000L; // 2 hours
        long newBucket2Duration = 48 * 60 * 60 * 1000L; // 2 days
        long newBucket3Duration = 14 * 24 * 60 * 60 * 1000L; // 14 days
        propertiesMap.put(
                DeviceConfigHelper.RATE_LIMIT_SHORT_WINDOW_DURATION_MS,
                String.valueOf(newBucket1Duration));
        propertiesMap.put(
                DeviceConfigHelper.RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS,
                String.valueOf(newBucket2Duration));
        propertiesMap.put(
                DeviceConfigHelper.RATE_LIMIT_LONG_WINDOW_DURATION_MS,
                String.valueOf(newBucket3Duration));
        DeviceConfig.Properties properties =
                new DeviceConfig.Properties(DeviceConfigHelper.NAMESPACE, propertiesMap);

        mRateLimiter.maybeUpdateConfigs(properties);

        assertEquals(newBucket1Duration, mRateLimiter.mPastRuns.get(0).getTimeRangeMs());
        assertEquals(newBucket2Duration, mRateLimiter.mPastRuns.get(1).getTimeRangeMs());
        assertEquals(newBucket3Duration, mRateLimiter.mPastRuns.get(2).getTimeRangeMs());
    }

    /** Test that out-of-order time bucket duration updates are rejected. */
    @Test
    public void testRateLimiter_DynamicTimeBucketDurationUpdate_InvalidOrderIgnored()
            throws Exception {
        long originalBucket1 = mRateLimiter.mPastRuns.get(0).getTimeRangeMs();
        long originalBucket2 = mRateLimiter.mPastRuns.get(1).getTimeRangeMs();
        long originalBucket3 = mRateLimiter.mPastRuns.get(2).getTimeRangeMs();

        Map<String, String> propertiesMap = new HashMap<>();
        // Bucket 1 duration longer than Bucket 2
        propertiesMap.put(
                DeviceConfigHelper.RATE_LIMIT_SHORT_WINDOW_DURATION_MS,
                String.valueOf(10 * 24 * 60 * 60 * 1000L));
        DeviceConfig.Properties properties =
                new DeviceConfig.Properties(DeviceConfigHelper.NAMESPACE, propertiesMap);

        mRateLimiter.maybeUpdateConfigs(properties);

        // Durations should remain unchanged
        assertEquals(originalBucket1, mRateLimiter.mPastRuns.get(0).getTimeRangeMs());
        assertEquals(originalBucket2, mRateLimiter.mPastRuns.get(1).getTimeRangeMs());
        assertEquals(originalBucket3, mRateLimiter.mPastRuns.get(2).getTimeRangeMs());
    }

    /** Test that reducing time bucket duration via maybeUpdateConfigs cleans up older records. */
    @Test
    public void testRateLimiter_DynamicDurationUpdate_CleansUpOldRecords() throws Exception {
        long currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);

        // Add a record from 30 minutes ago
        getRateLimiterPastRunsShort().add(FAKE_UID, 1, currentTimeMillis - (30 * 60 * 1000L));
        assertEquals(1, getRateLimiterPastRunsShort().getEntriesCopy().length);

        // Update bucket 1 duration to 15 minutes
        Map<String, String> propertiesMap = new HashMap<>();
        propertiesMap.put(
                DeviceConfigHelper.RATE_LIMIT_SHORT_WINDOW_DURATION_MS,
                String.valueOf(15 * 60 * 1000L));
        DeviceConfig.Properties properties =
                new DeviceConfig.Properties(DeviceConfigHelper.NAMESPACE, propertiesMap);

        mRateLimiter.maybeUpdateConfigs(properties);

        assertEquals(15 * 60 * 1000L, mRateLimiter.mPastRuns.get(0).getTimeRangeMs());
        // Record older than 15 minutes should be pruned
        assertEquals(0, getRateLimiterPastRunsShort().getEntriesCopy().length);
    }

    /**
     * Test that expanding time bucket duration repopulates historical records from longest bucket.
     */
    @Test
    public void testRateLimiter_DynamicDurationUpdate_ExpandingBucketRepopulatesRecords()
            throws Exception {
        long currentTimeMillis = System.currentTimeMillis();
        getRateLimiterPastRunsShort().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsMedium().removeOlderThan(currentTimeMillis);
        getRateLimiterPastRunsLong().removeOlderThan(currentTimeMillis);

        // Add an entry from 2 days ago to the week bucket (longest bucket)
        long twoDaysAgo = currentTimeMillis - (2 * 24 * 60 * 60 * 1000L);
        getRateLimiterPastRunsLong().add(FAKE_UID, 5, twoDaysAgo);

        assertEquals(0, getRateLimiterPastRunsShort().getEntriesCopy().length);
        assertEquals(1, getRateLimiterPastRunsLong().getEntriesCopy().length);

        // Expand short bucket from 1 hour to 3 days
        Map<String, String> propertiesMap = new HashMap<>();
        propertiesMap.put(
                DeviceConfigHelper.RATE_LIMIT_SHORT_WINDOW_DURATION_MS,
                String.valueOf(3 * 24 * 60 * 60 * 1000L));
        propertiesMap.put(
                DeviceConfigHelper.RATE_LIMIT_MEDIUM_WINDOW_DURATION_MS,
                String.valueOf(5 * 24 * 60 * 60 * 1000L));
        DeviceConfig.Properties properties =
                new DeviceConfig.Properties(DeviceConfigHelper.NAMESPACE, propertiesMap);

        mRateLimiter.maybeUpdateConfigs(properties);

        // Short bucket was expanded to 3 days, so it should receive the 2-day-old record from week
        // bucket.
        assertEquals(1, getRateLimiterPastRunsShort().getEntriesCopy().length);
        assertEquals(5, getRateLimiterPastRunsShort().getTotalCost());
    }

    @Test
    public void testRateLimiter_ExhaustQuotaAndRefresh() throws Exception {
        // Let's start with a new persist file.
        assertTrue(mRateLimiter.mPersistFile.delete());
        assertTrue(mRateLimiter.mPersistFile.createNewFile());

        TestInjector injector = new TestInjector();
        mRateLimiter.mInjector = injector;
        final int shortQuotaMax = 6;
        final int mediumQuotaMax = 9;
        final int longQuotaMax = 14;
        Runnable overrideRateLimiterDefaults =
                () -> {
                    mRateLimiter.initialize();
                    overrideRateLimiterDefaults(
                            Integer.MAX_VALUE,
                            shortQuotaMax,
                            Integer.MAX_VALUE,
                            mediumQuotaMax,
                            Integer.MAX_VALUE,
                            longQuotaMax,
                            1, // costHeapDump
                            1, // costHeapProfile
                            1, // costStackSampling
                            1, // costSystemTrace
                            1, // costSystemTriggeredSystemProfiling
                            0); // persistToDiskFrequency
                };
        injector.mQuota.mShort = shortQuotaMax;
        injector.mQuota.mMedium = mediumQuotaMax;
        injector.mQuota.mLong = longQuotaMax;
        int totalSuccessRequests = 0;

        assertEquals(0, injector.getCurrentTimeMillis());
        long timeBetweenRequests = MINUTE_MS * 5;

        // Request times R1=(0m),R2=(5m),R3=(10m),R4=(15m),R5=(20m),R6=(25m)
        TestRequestsResult requestsResult =
                performRequests(6, timeBetweenRequests, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;

        // Verify we only have 3 time buckets.
        assertEquals(3, mRateLimiter.mPastRuns.size());

        // Advance any time that was missing to get to the next hour
        injector.advanceTime(injector.getTimeToNextHourMs());
        assertEquals(HOUR_MS, injector.getCurrentTimeMillis());

        assertEquals(6, totalSuccessRequests);

        // We should have consumed all the quota for this short window
        assertEquals(0, injector.mQuota.mShort);

        // Track and assert quotas for simplicity to reason about the test.
        // The source of truth will mostly come from checking the actual successful
        // requests which are the ground truth of what the rate limiter influences.
        assertEquals(3, injector.mQuota.mMedium);
        assertEquals(8, injector.mQuota.mLong);

        injector.advanceTime(1);

        assertEquals(HOUR_MS + 1, injector.getCurrentTimeMillis()); // 1h 1ms

        // Refresh short window quota for R1
        ++injector.mQuota.mShort;

        // Requests times: R7=(1h 1ms)
        requestsResult = performRequests(2, 1, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;
        // only 1 request should have succeeded due to R1 refresh
        assertEquals(1, requestsResult.mSuccessRequests);
        assertEquals(7, totalSuccessRequests);
        assertEquals(2, injector.mQuota.mMedium);

        injector.advanceTime(MINUTE_MS * 25);
        // ----- Elapsed time so far. 1h 25m 3ms.
        assertEquals(HOUR_MS + 25 * MINUTE_MS + 3, injector.getCurrentTimeMillis());

        // we should have refreshed for R2,R3,R4,R5,R6 on the short window.
        injector.mQuota.mShort += 5;

        // Requests times: R8=(1h 25m 1ms) R9=(1h 25m 2ms)
        requestsResult = performRequests(2, MINUTE_MS, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;
        assertEquals(9, totalSuccessRequests); // We now covered the medium window quota
        assertEquals(3, injector.mQuota.mShort);
        assertEquals(0, injector.mQuota.mMedium);

        requestsResult =
                performRequests(10, HOUR_MS, injector, overrideRateLimiterDefaults); // 1h 27m 3ms
        totalSuccessRequests += requestsResult.mSuccessRequests;

        // We elapsed several hours. Refresh short window quota.
        injector.mQuota.mShort = shortQuotaMax;

        // We shouldn't have had any successful request as medium window quota is used
        assertEquals(9, totalSuccessRequests);

        // 11h 27m 3ms.
        assertEquals(11 * HOUR_MS + 27 * MINUTE_MS + 3, injector.getCurrentTimeMillis());

        // We exhausted medium window quota but we still have long window quota
        assertEquals(0, injector.mQuota.mMedium);
        assertEquals(5, injector.mQuota.mLong);

        injector.advanceTime(injector.getTimeToNextHourMs());
        injector.advanceTime(DAY_MS);

        // We advanced a full day, so refresh quotas accordingly
        injector.mQuota.mShort = shortQuotaMax;
        injector.mQuota.mMedium = mediumQuotaMax;

        assertEquals(DAY_MS + 12 * HOUR_MS, injector.getCurrentTimeMillis()); // 1d 12h

        // R10=(1d 12h), R11=(1d 13h), R12=(1d 14h), R13=(1d 15h), R14=(1d 16h)
        requestsResult = performRequests(5, HOUR_MS, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;
        // We advanced 1 hour between each request, we should have refreshed the short window quota.
        injector.mQuota.mShort = shortQuotaMax;

        // We should have succeeded and consumed the rest of the long window quota
        assertEquals(14, totalSuccessRequests);
        assertEquals(DAY_MS + 17 * HOUR_MS, injector.getCurrentTimeMillis()); // 1d 17h

        // Perform requests for the next 5 days every 10 mins
        requestsResult =
                performRequests(24 * 6 * 5, 10 * MINUTE_MS, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;

        // All requests should have failed as it has not yet been a full week since we did the first
        // request.
        assertEquals(14, totalSuccessRequests);
        assertEquals(6 * DAY_MS + 17 * HOUR_MS, injector.getCurrentTimeMillis()); // 6d 17h

        // Next long window quota refresh occurs until the 7 day mark.
        // So we should fail the rest of the attempts for the week.
        // lets make requests every 10 mins for the next 6 hours to verify.
        requestsResult =
                performRequests(6 * 6, 10 * MINUTE_MS, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;

        // Long window quota has not yet refreshed, so no new successes expected.
        assertEquals(14, totalSuccessRequests);
        assertEquals(6 * DAY_MS + 23 * HOUR_MS, injector.getCurrentTimeMillis()); // 6d 23h

        injector.advanceTime(HOUR_MS + DAY_MS);

        // Long window refreshes will happen according to the following schedule:
        // R1-R6 long window refresh at 7d 25m
        // R7 long window refresh at 7d 1h 1ms
        // R8-R9 long window refresh at 7d 1h 25m 2ms
        // R10-R14 long window refresh at 8d 16h

        assertEquals(WEEK_MS + DAY_MS, injector.getCurrentTimeMillis()); // 8d
        injector.mQuota.mShort = shortQuotaMax;
        injector.mQuota.mMedium = mediumQuotaMax;
        // We should have now refreshed R1-R9 for long window quota
        injector.mQuota.mLong += 9;

        // R15=(8d), R16=(8d 10m), R17=(8d 20m), R18=(8d 30m), R19=(8d 40m), R20=(8d 50m)
        requestsResult = performRequests(6, 10 * MINUTE_MS, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;

        // We should be able to spend the entire short window quota given there's long and medium
        // window quota.
        assertEquals(20, totalSuccessRequests);
        assertEquals(3, injector.mQuota.mMedium);
        assertEquals(3, injector.mQuota.mLong);

        injector.advanceTime(HOUR_MS); // refresh short window quota entirely
        injector.mQuota.mShort = shortQuotaMax;

        // 8d 2h
        assertEquals(WEEK_MS + DAY_MS + 2 * HOUR_MS, injector.getCurrentTimeMillis());

        // R21=(8d 2h), R22=(8d 2h 10m), R23=(8d 2h 20m)
        requestsResult = performRequests(6, 10 * MINUTE_MS, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;

        // R1-R9 were refreshed so we should be able to spend the entire short window quota.
        assertEquals(WEEK_MS + DAY_MS + 3 * HOUR_MS, injector.getCurrentTimeMillis()); // 8d 3h
        assertEquals(23, totalSuccessRequests);
        assertEquals(0, injector.mQuota.mMedium);
        assertEquals(0, injector.mQuota.mLong);

        // Next long window refresh will be R10-R14 with R10 refreshed at 8d 12h and R14 refreshed
        // at 8d 16h
        requestsResult = performRequests(3, HOUR_MS, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;

        // No medium nor long window quotas.
        assertEquals(23, totalSuccessRequests);
        assertEquals(0, injector.mQuota.mMedium);
        assertEquals(0, injector.mQuota.mLong);

        // 8d 6h
        assertEquals(WEEK_MS + DAY_MS + 6 * HOUR_MS, injector.getCurrentTimeMillis());

        requestsResult = performRequests(60, MINUTE_MS, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;

        // 8d 7h
        assertEquals(WEEK_MS + DAY_MS + 7 * HOUR_MS, injector.getCurrentTimeMillis());

        // No medium nor long window quotas.
        assertEquals(23, totalSuccessRequests);

        injector.advanceTime(DAY_MS);

        // 9d 7h
        assertEquals(WEEK_MS + 2 * DAY_MS + 7 * HOUR_MS, injector.getCurrentTimeMillis());

        // R10-R14 fully refreshed at 8d 16h
        injector.mQuota.mLong = 5;
        // We progressed a full day, so this quota refreshed
        injector.mQuota.mMedium = mediumQuotaMax;
        injector.mQuota.mShort = shortQuotaMax;
        requestsResult = performRequests(60, MINUTE_MS, injector, overrideRateLimiterDefaults);
        totalSuccessRequests += requestsResult.mSuccessRequests;

        // 9d 8h
        assertEquals(WEEK_MS + 2 * DAY_MS + 8 * HOUR_MS, injector.getCurrentTimeMillis());

        // Verify the long window quota was consumed as there was both medium and short window quota
        assertEquals(28, totalSuccessRequests);
        assertEquals(1, injector.mQuota.mShort);
        assertEquals(4, injector.mQuota.mMedium);
        assertEquals(0, injector.mQuota.mLong);
    }

    @Test
    public void testRateLimiter_verifyLongWindowQuota() throws Exception {
        TestInjector injector = new TestInjector();
        mRateLimiter.mInjector = injector;
        final int shortQuotaMax = 2;
        final int mediumQuotaMax = 3;
        final int longQuotaMax = 5;

        // Avoid writing to disk, otherwise this test would overwhelm the storage system
        // which can cause flakiness due a large amount of read/writes as each rate limiter query
        // would trigger a read and write and our goal is to test the rate limiter algorithm.
        doNothing().when(mRateLimiter).maybePersistToDisk();

        overrideRateLimiterDefaults(
                Integer.MAX_VALUE,
                shortQuotaMax,
                Integer.MAX_VALUE,
                mediumQuotaMax,
                Integer.MAX_VALUE,
                longQuotaMax,
                1, // costHeapDump
                1, // costHeapProfile
                1, // costStackSampling
                1, // costSystemTrace
                1, // costSystemTriggeredSystemProfiling
                0); // persistToDiskFrequency

        // 3 weeks worth of requests, verify we were capped by long window quota
        TestRequestsResult requestsResult =
                performRequests(6 * 24 * 21, 10 * MINUTE_MS, injector, null);
        assertEquals(longQuotaMax * 3, requestsResult.mSuccessRequests);
    }

    @Test
    public void testRateLimiter_verifyMediumWindowQuota() throws Exception {
        TestInjector injector = new TestInjector();
        mRateLimiter.mInjector = injector;
        final int shortQuotaMax = 2;
        final int mediumQuotaMax = 3;
        final int longQuotaMax = Integer.MAX_VALUE;

        // Avoid writing to disk, otherwise this test would overwhelm the storage system
        // which can cause flakiness due a large amount of read/writes as each rate limiter query
        // would trigger a read and write and our goal is to test the rate limiter algorithm.
        doNothing().when(mRateLimiter).maybePersistToDisk();

        overrideRateLimiterDefaults(
                Integer.MAX_VALUE,
                shortQuotaMax,
                Integer.MAX_VALUE,
                mediumQuotaMax,
                Integer.MAX_VALUE,
                longQuotaMax,
                1, // costHeapDump
                1, // costHeapProfile
                1, // costStackSampling
                1, // costSystemTrace
                1, // costSystemTriggeredSystemProfiling
                0); // persistToDiskFrequency

        // Requests every 10 minutes throughout the day for 21 days
        TestRequestsResult requestsResult =
                performRequests(6 * 24 * 21, 10 * MINUTE_MS, injector, null);

        // Given no long window quota, we should have spent the entire medium window quota each day.
        assertEquals(mediumQuotaMax * 21, requestsResult.mSuccessRequests);
    }

    @Test
    public void testRateLimiter_verifyShortWindowQuota() throws Exception {
        TestInjector injector = new TestInjector();
        mRateLimiter.mInjector = injector;

        // Avoid writing to disk, otherwise this test would overwhelm the storage system
        // which can cause flakiness due a large amount of read/writes as each rate limiter query
        // would trigger a read and write and our goal is to test the rate limiter algorithm.
        doNothing().when(mRateLimiter).maybePersistToDisk();

        final int shortQuotaMax = 2;
        final int mediumQuotaMax = Integer.MAX_VALUE;
        final int longQuotaMax = Integer.MAX_VALUE;
        overrideRateLimiterDefaults(
                Integer.MAX_VALUE,
                shortQuotaMax,
                Integer.MAX_VALUE,
                mediumQuotaMax,
                Integer.MAX_VALUE,
                longQuotaMax,
                1, // costHeapDump
                1, // costHeapProfile
                1, // costStackSampling
                1, // costSystemTrace
                1, // costSystemTriggeredSystemProfiling
                0); // persistToDiskFrequency

        // Requests every 10 minutes throughout the day for 21 days
        TestRequestsResult requestsResult =
                performRequests(6 * 24 * 21, 10 * MINUTE_MS, injector, null);

        // Given no long window quota, we should have spent the entire medium window quota each day.
        assertEquals(shortQuotaMax * 24 * 21, requestsResult.mSuccessRequests);
    }

    /**
     * Perform multiple requests and evaluate if they are rate limited, rate limiter entries will be
     * read from disk before each request and written to disk after each request finishes.
     *
     * @param totalRequests number of requests to perform
     * @param timeBetweenRequestsMs time between each request
     * @param injector used mostly for simulating time and inject other test specific behaviors
     * @param runBeforeEachRequest callback to run before making each request.
     * @return request results from the rate limiter
     */
    TestRequestsResult performRequests(
            int totalRequests,
            long timeBetweenRequestsMs,
            TestInjector injector,
            @Nullable Runnable runBeforeEachRequest) {
        int result;
        int allowedRequests = 0;
        for (int i = 0; i < totalRequests; ++i) {
            if (runBeforeEachRequest != null) {
                runBeforeEachRequest.run();
            }

            result =
                    mRateLimiter.isProfilingRequestAllowed(
                            FAKE_UID, ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, true, null);

            if (result == RateLimiter.RATE_LIMIT_RESULT_ALLOWED) {
                ++allowedRequests;
                injector.consumeQuota(1);
                Log.d(
                        "RateLimiterTests",
                        "allowed request "
                                + allowedRequests
                                + " at time: "
                                + injector.getCurrentTimeMillis());
            } else {
                Log.d(
                        "RateLimiterTests",
                        "rate limit " + result + " at time: " + injector.getCurrentTimeMillis());
            }
            injector.advanceTime(timeBetweenRequestsMs);
        }
        TestRequestsResult requestsResult = new TestRequestsResult();
        requestsResult.mSuccessRequests = allowedRequests;
        return requestsResult;
    }

    private static final class TestQuota {
        int mShort;
        int mMedium;
        int mLong;
    }

    private static final class TestRequestsResult {
        int mSuccessRequests;
    }

    /** Test that advancing state in forward direction works as expected. */
    @Test
    public void testSessionState_AdvanceForwardSucceeds() {
        // Create a session with some state.
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.PROFILING_FINISHED);

        // Trigger an advance to a subsequent state.
        mSpyProfilingService.advanceTracingSession(session, TracingState.ERROR_OCCURRED);

        // Ensure it attempts to send a callback to the requester and does not advance.
        verify(mSpyProfilingService, times(1))
                .processTracingSessionResultCallback(any(), eq(false));
    }

    /** Test that advancing state in backwards direction does not work. */
    @Test
    public void testSessionState_AdvanceBackwardsFails() {
        // Override cleanupTracingSession to do nothing or it will call through to
        // advanceTracingSession after cleanup and we need to confirm that advanceTracingSession is
        // not immediately called.
        doNothing().when(mSpyProfilingService).cleanupTracingSession(any(), anyBoolean());

        // Create a session with some state.
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.APPROVED);

        // Attempt to advance to earlier state.
        mSpyProfilingService.advanceTracingSession(session, TracingState.REQUESTED);

        // Ensure service determines something is broken, does not try to advance, and triggers a
        // cleanup.
        verify(mSpyProfilingService, times(1)).cleanupTracingSession(any(), anyBoolean());
    }

    /**
     * Test that advancing state with a null new state and no retries (i.e. not from queue retry)
     * does not work.
     */
    @Test
    public void testSessionState_AdvanceNullFails() {
        // Override cleanupTracingSession to do nothing or it will call through to
        // advanceTracingSession after cleanup and we need to confirm that advanceTracingSession is
        // not immediately called.
        doNothing().when(mSpyProfilingService).cleanupTracingSession(any(), anyBoolean());

        // Create a session with some state.
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.REQUESTED);

        // Make sure retry count is 0 (default value).
        assertEquals(0, session.getRetryCount());

        // Attempt to advance with null new state.
        mSpyProfilingService.advanceTracingSession(session, null);

        // Ensure service determines something is broken, does not try to advance, and triggers a
        // cleanup.
        verify(mSpyProfilingService, times(1)).cleanupTracingSession(any(), anyBoolean());
    }

    /**
     * Test that persisting the queue and then reloading it from disk works correctly, loading the
     * previous queue and all persistable fields.
     */
    @Test
    public void testQueuePersist_PersistAndRestore() {
        // Clear the queue.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // A 2nd fake uid so we can have records belonging to multiple uids.
        int fakeUid2 = FAKE_UID + 1;

        // Create 3 fake sessions with various fields set on each.
        TracingSession session1 =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE,
                        System.currentTimeMillis());
        session1.setProfilingStartTimeMs(System.currentTimeMillis());
        session1.setState(TracingState.PROFILING_FINISHED);

        TracingSession session2 =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session2.setProfilingStartTimeMs(System.currentTimeMillis());
        session2.setState(TracingState.ERROR_OCCURRED);
        session2.setError(ProfilingResult.ERROR_FAILED_POST_PROCESSING, "some error message");

        TracingSession session3 =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        fakeUid2,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session3.setProfilingStartTimeMs(System.currentTimeMillis());
        session3.setState(TracingState.REDACTED);

        // Create 2 session lists.
        List<TracingSession> sessionListUid1 = new ArrayList<TracingSession>();
        List<TracingSession> sessionListUid2 = new ArrayList<TracingSession>();

        // Add 2 sessions to the first list and 1 to the second list.
        sessionListUid1.add(session1);
        sessionListUid1.add(session2);
        sessionListUid2.add(session3);

        // Add each of the lists to the queue.
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, sessionListUid1);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(fakeUid2, sessionListUid2);

        // Trigger a persist.
        mSpyProfilingService.mPendingProfilingResultStore.persistToDisk();

        // Confirm file was written to
        confirmNonEmptyFileExists(mSpyProfilingService.mPersistResultsFile);

        // Clear the queue so we can ensure it is reloaded properly.
        mSpyProfilingService.mPendingProfilingResultStore.clear();
        assertEquals(0, mSpyProfilingService.mPendingProfilingResultStore.size());

        // Load the queue from disk.
        mSpyProfilingService.mPendingProfilingResultStore.loadFromDisk();

        // Finally, verify the loaded contents match the ones that were persisted.
        // First check that the queue contains 2 lists, as added above.
        assertEquals(2, mSpyProfilingService.mPendingProfilingResultStore.size());

        // Now, confirm that there are 2 queued results belonging to the first uid, and 1 belonging
        // to the 2nd uid, as defined above.
        assertEquals(2, mSpyProfilingService.mPendingProfilingResultStore.getCopy(FAKE_UID).size());
        assertEquals(1, mSpyProfilingService.mPendingProfilingResultStore.getCopy(fakeUid2).size());

        confirmTracingSessionsEqual(
                session1,
                mSpyProfilingService.mPendingProfilingResultStore.getCopy(FAKE_UID).get(0));
        confirmTracingSessionsEqual(
                session2,
                mSpyProfilingService.mPendingProfilingResultStore.getCopy(FAKE_UID).get(1));
        confirmTracingSessionsEqual(
                session3,
                mSpyProfilingService.mPendingProfilingResultStore.getCopy(fakeUid2).get(0));
    }

    /**
     * Test that loading queue with no persist file works as intended with no records added and
     * correct methods called.
     */
    @Test
    public void testQueuePersist_NoPersistFile() {
        // Clear the queue.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Ensure the file doesn't exist.
        mSpyProfilingService.mPersistResultsFile.delete();
        assertFalse(mSpyProfilingService.mPersistResultsFile.exists());

        // Load the queue from disk.
        mSpyProfilingService.mPendingProfilingResultStore.loadFromDisk();

        // Ensure queue still empty.
        assertEquals(0, mSpyProfilingService.mPendingProfilingResultStore.size());
    }

    /**
     * Test that loading queue with an empty persist file works as intended with no records added
     * and correct methods called.
     */
    @Test
    public void testQueuePersist_EmptyPersistFile() throws Exception {
        // Clear the queue.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Ensure the file exists and is empty.
        mSpyProfilingService.mPersistResultsFile.delete();
        assertFalse(mSpyProfilingService.mPersistResultsFile.exists());
        mSpyProfilingService.mPersistResultsFile.createNewFile();
        assertTrue(mSpyProfilingService.mPersistResultsFile.exists());
        assertEquals(0L, mSpyProfilingService.mPersistResultsFile.length());

        // Load the queue from disk.
        mSpyProfilingService.mPendingProfilingResultStore.loadFromDisk();

        // Ensure that the queue is still empty and that the file was deleted.
        assertEquals(0, mSpyProfilingService.mPendingProfilingResultStore.size());
        assertFalse(mSpyProfilingService.mPersistResultsFile.exists());
    }

    /**
     * Test that loading queue with a invalid persist file works as intended with no records added
     * and correct methods called.
     */
    @Test
    public void testQueuePersist_BadPersistFile() throws Exception {
        // Clear the queue.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Ensure the file exists and contains some non proto contents.
        mSpyProfilingService.mPersistResultsFile.delete();
        mSpyProfilingService.mPersistResultsFile.createNewFile();
        FileOutputStream fileOutputStream =
                new FileOutputStream(mSpyProfilingService.mPersistResultsFile);
        fileOutputStream.write("some text that is definitely not a proto".getBytes());
        fileOutputStream.close();
        confirmNonEmptyFileExists(mSpyProfilingService.mPersistResultsFile);

        // Load the queue from disk.
        mSpyProfilingService.mPendingProfilingResultStore.loadFromDisk();

        // Ensure that the queue is still empty and that the file was deleted.
        assertEquals(0, mSpyProfilingService.mPendingProfilingResultStore.size());
        assertFalse(mSpyProfilingService.mPersistResultsFile.exists());
    }

    /**
     * Test that persisting queue respects the frequency defined, allowing the persist on the first
     * instance but rejecting the subsequent persist.
     *
     * <p>While this test focuses on queue persist, the logic for respect frequency is shared with
     * triggers so this test covers both.
     */
    @Test
    public void testQueuePersist_RespectFrequency() throws Exception {
        // Override persist frequency to something large.
        updateDeviceConfigAndWaitForChange(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.PERSIST_TO_DISK_FREQUENCY_MS,
                60 * 60 * 1000);

        // Clear the queue.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Populate the queue.
        List<TracingSession> sessionList = new ArrayList<TracingSession>();
        TracingSession session1 =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session1.setProfilingStartTimeMs(System.currentTimeMillis());
        session1.setState(TracingState.PROFILING_FINISHED);
        TracingSession session2 =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session2.setProfilingStartTimeMs(System.currentTimeMillis());
        session2.setState(TracingState.ERROR_OCCURRED);
        session2.setError(ProfilingResult.ERROR_FAILED_POST_PROCESSING, "some error message");

        sessionList.add(session1);
        sessionList.add(session2);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, sessionList);

        // Trigger a persist.
        mSpyProfilingService.maybePersistToDisk();

        // Confirm that it actually persisted.
        assertTrue(mSpyProfilingService.mPersistResultsFile.exists());

        // Delete the file so we can confirm the next call does nothing.
        assertTrue(mSpyProfilingService.mPersistResultsFile.delete());

        // Finally, trigger another persist.
        mSpyProfilingService.maybePersistToDisk();

        // And confirm the persist did not immediately run.
        assertFalse(mSpyProfilingService.mPersistResultsFile.exists());
    }

    /**
     * Test that persists that are scheduled for the future due to a persist having recently
     * occurred, occur at a future time as expected.
     *
     * <p>While this test focuses on queue persist, the logic for scheduling is shared with triggers
     * so this test covers both.
     */
    @Test
    public void testQueuePersist_Scheduling() throws Exception {
        // Override persist frequency to 5 seconds that way we can confirm both that the persist did
        // not happen immediately and that it did eventually happen. This is the time from the first
        // call to maybePersistToDisk until the next call to the same method for the scheduling
        // of the next persist to occur as expected, rather than immediately persisting.
        updateDeviceConfigAndWaitForChange(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.PERSIST_TO_DISK_FREQUENCY_MS,
                5 * 1000);

        // Clear the queue.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Populate the queue.
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setProfilingStartTimeMs(System.currentTimeMillis());
        session.setState(TracingState.PROFILING_FINISHED);

        List<TracingSession> sessionList = new ArrayList<TracingSession>();
        sessionList.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, sessionList);

        // Trigger a persist.
        mSpyProfilingService.maybePersistToDisk();

        // Confirm that it actually persisted.
        assertTrue(mSpyProfilingService.mPersistResultsFile.exists());

        // Delete the file so that we can later use its existence to confirm whether the next
        // persist occurred.
        assertTrue(mSpyProfilingService.mPersistResultsFile.delete());

        mSpyProfilingService.mPendingProfilingResultStore.setNeedsPersistToDisk(true);

        // Trigger another persist.
        mSpyProfilingService.maybePersistToDisk();

        // And confirm the persist did not immediately run.
        assertFalse(mSpyProfilingService.mPersistResultsFile.exists());

        // Wait 1 second longer than the configured delay to be sure the persist had time to finish.
        sleep(6 * 1000);

        // Finally, confirm that the file now exists.
        assertTrue(mSpyProfilingService.mPersistResultsFile.exists());
    }

    /**
     * Test that persisting app triggers and then reloading them from disk works correctly, loading
     * all previous triggers.
     */
    @Test
    public void testAppTriggersPersist_PersistAndRestore() {
        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // Create 3 triggers belonging to 2 uids. Add a last triggered time to one of them.
        ProfilingTriggerData trigger1 =
                new ProfilingTriggerData(
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN,
                        0);
        ProfilingTriggerData trigger2 =
                new ProfilingTriggerData(
                        FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANR, 1);
        trigger2.setLastTriggeredTimeMs(123L);

        ProfilingTriggerData trigger3 =
                new ProfilingTriggerData(
                        FAKE_UID_2,
                        APP_PACKAGE_NAME,
                        ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN,
                        2);

        mSpyProfilingService.mAppTriggers.addTrigger(trigger1);
        mSpyProfilingService.mAppTriggers.addTrigger(trigger2);
        mSpyProfilingService.mAppTriggers.addTrigger(trigger3);

        // Trigger a persist.
        mSpyProfilingService.mAppTriggers.persistToDisk();

        // Confirm file was written to
        confirmNonEmptyFileExists(mSpyProfilingService.mPersistAppTriggersFile);

        // Clear app triggers so we can ensure it is reloaded properly.
        mSpyProfilingService.mAppTriggers.clear();
        assertEquals(0, mSpyProfilingService.mAppTriggers.size());

        // Load app triggers from disk.
        mSpyProfilingService.mAppTriggers.loadFromDisk();

        // Finally, verify the loaded contents match the ones that were persisted.
        confirmProfilingTriggerEquals(
                trigger1,
                getTrigger(
                        APP_PACKAGE_NAME, FAKE_UID, ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN));
        confirmProfilingTriggerEquals(
                trigger2,
                getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTrigger.TRIGGER_TYPE_ANR));
        confirmProfilingTriggerEquals(
                trigger3,
                getTrigger(
                        APP_PACKAGE_NAME,
                        FAKE_UID_2,
                        ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN));
    }

    /**
     * Test that loading app triggers with no persist file works as intended with no triggers added,
     * loaded set to true, and correct methods called.
     */
    @Test
    public void testAppTriggersPersist_NoPersistFile() {
        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // Ensure the file doesn't exist.
        mSpyProfilingService.mPersistAppTriggersFile.delete();
        assertFalse(mSpyProfilingService.mPersistAppTriggersFile.exists());

        // Load app triggers from disk.
        mSpyProfilingService.mAppTriggers.loadFromDisk();

        // Ensure that the triggers are still empty, that loaded was set to true, and that a delete
        // was not attempted as there was no file to delete.
        expect.withMessage("mSpyProfilingService.mAppTriggers.size()")
                .that(mSpyProfilingService.mAppTriggers.size())
                .isEqualTo(0);
        expect.withMessage("mSpyProfilingService.mAppTriggersLoaded")
                .that(mSpyProfilingService.mAppTriggersLoaded)
                .isTrue();
    }

    /**
     * Test that loading app triggers with an empty persist file works as intended with no triggers
     * added, loaded set to true, and correct methods called.
     */
    @Test
    public void testAppTriggersPersist_EmptyPersistFile() throws Exception {
        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // Ensure the file exists and is empty.
        mSpyProfilingService.mPersistAppTriggersFile.delete();
        assertFalse(mSpyProfilingService.mPersistAppTriggersFile.exists());
        mSpyProfilingService.mPersistAppTriggersFile.createNewFile();
        assertTrue(mSpyProfilingService.mPersistAppTriggersFile.exists());
        assertEquals(0L, mSpyProfilingService.mPersistAppTriggersFile.length());

        // Load app triggers from disk.
        mSpyProfilingService.mAppTriggers.loadFromDisk();

        // Ensure that the triggers are still empty, that loaded was set to true, and that the
        // file was deleted.
        expect.withMessage("mSpyProfilingService.mAppTriggers.size()")
                .that(mSpyProfilingService.mAppTriggers.size())
                .isEqualTo(0);
        expect.withMessage("mSpyProfilingService.mAppTriggersLoaded")
                .that(mSpyProfilingService.mAppTriggersLoaded)
                .isTrue();
        assertFalse(mSpyProfilingService.mPersistAppTriggersFile.exists());
    }

    /**
     * Test that loading app triggers with an invalid persist file works as intended with no
     * triggers added, loaded set to true, and correct methods called.
     */
    @Test
    public void testAppTriggersPersist_BadPersistFile() throws Exception {
        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // Ensure the file exists and contains some non proto contents.
        mSpyProfilingService.mPersistAppTriggersFile.delete();
        mSpyProfilingService.mPersistAppTriggersFile.createNewFile();
        FileOutputStream fileOutputStream =
                new FileOutputStream(mSpyProfilingService.mPersistAppTriggersFile);
        fileOutputStream.write("some text that is definitely not a proto".getBytes());
        fileOutputStream.close();
        confirmNonEmptyFileExists(mSpyProfilingService.mPersistAppTriggersFile);

        // Load app triggers from disk.
        mSpyProfilingService.mAppTriggers.loadFromDisk();

        // Ensure that the triggers are still empty, that loaded was set to true, and that the
        // file was deleted.
        expect.withMessage("mSpyProfilingService.mAppTriggers.size()")
                .that(mSpyProfilingService.mAppTriggers.size())
                .isEqualTo(0);
        expect.withMessage("mSpyProfilingService.mAppTriggersLoaded")
                .that(mSpyProfilingService.mAppTriggersLoaded)
                .isTrue();
        assertFalse(mSpyProfilingService.mPersistAppTriggersFile.exists());
    }

    /**
     * Test that attempting to add invalid profiling trigger directly to service throws an
     * appropriate exception.
     */
    @Test
    public void testAddProfilingTriggers_InvalidTriggerType() {
        ProfilingTriggerValueParcel trigger = new ProfilingTriggerValueParcel();
        trigger.triggerType = Integer.MAX_VALUE;

        Throwable throwable =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                mSpyProfilingService.addProfilingTriggers(
                                        List.of(trigger), APP_PACKAGE_NAME));
        assertEquals("Trigger type is not supported", throwable.getMessage());
    }

    /** Test that adding a specific listener does not trigger handling queued results. */
    @Test
    public void testQueuedResult_RequestSpecificListener() {
        // Add a request specific callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        // Confirm handling queued results was not attempted.
        verify(mSpyProfilingService, times(0)).handlePendingResults(anyInt());
    }

    /** Test that adding a general listener does trigger handling queued results. */
    @Test
    public void testQueuedResult_GeneralListenerCallbackRegistered() {
        // Add a general callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(true, callback);

        // Confirm handling queued results was attempted.
        verify(mSpyProfilingService, times(1)).handlePendingResults(anyInt());
    }

    /**
     * Test that notifying of a general listener added to existing callback does trigger handling
     * queued results.
     */
    @Test
    public void testQueuedResult_GeneralListenerAdded() {
        // Notify service that a general listener was added to existing callback.
        mSpyProfilingService.generalListenerAdded();

        // Confirm handling queued results was attempted.
        verify(mSpyProfilingService, times(1)).handlePendingResults(anyInt());
    }

    /** Test that a queued result with an invalid state is discarded with no callback. */
    @Test
    public void testQueuedResult_InvalidState() {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Add an in-progress session to queue with invalid state. PROFILING_STARTED is an
        // invalid state because mPendingProfilingResultStore should only contain sessions that
        // have completed with a result.
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.PROFILING_STARTED);
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, queue);

        // Add a callback directly with fake uid
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(FAKE_UID, Arrays.asList(callback));

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(FAKE_UID);

        // Confirm that the in progress result was deleted without triggering the callback
        expect.withMessage("mSpyProfilingService.mPendingProfilingResultStore.contains(FAKE_UID)")
                .that(mSpyProfilingService.mPendingProfilingResultStore.contains(FAKE_UID))
                .isFalse();
        expect.withMessage("callback.mResultSent").that(callback.mResultSent).isFalse();
    }

    /**
     * Test that a queued result which is over the max retry limit is discarded with no callback.
     */
    @Test
    public void testQueuedResult_OverMaxRetries() throws Exception {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Override the retry count
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE, DeviceConfigHelper.MAX_RESULT_REDELIVERY_COUNT, 3);

        // Add a in progress session to queue with too many retries
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.PROFILING_FINISHED);
        session.setRetryCount(3);
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, queue);

        // Add a callback directly with fake uid
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(FAKE_UID, Arrays.asList(callback));

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(FAKE_UID);

        // Confirm that the in progress result was deleted without triggering the callback
        expect.withMessage("mSpyProfilingService.mPendingProfilingResultStore.contains(FAKE_UID)")
                .that(mSpyProfilingService.mPendingProfilingResultStore.contains(FAKE_UID))
                .isFalse();
        expect.withMessage("callback.mResultSent").that(callback.mResultSent).isFalse();
    }

    /**
     * Test that a queued result for a finished non-trace profiling follows the path to be redacted.
     */
    @Test
    public void testQueuedResult_ProfilingFinished() {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        int uid = Binder.getCallingUid();

        // Add a in progress session to queue with too many retries
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        new Bundle(),
                        uid,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.PROFILING_FINISHED);
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(uid, queue);

        // Add a callback directly with fake uid
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(uid, Arrays.asList(callback));

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(uid);

        // Confirm that the correct path was called. Callback will be for failed post processing
        // because we cannot copy from this context.
        verify(mSpyProfilingService, times(1)).beginMoveFileToAppStorage(any());
        verify(mSpyProfilingService, times(1))
                .processTracingSessionResultCallback(any(), eq(false));
        expect.withMessage("callback.mFileRequested").that(callback.mFileRequested).isTrue();
        expect.withMessage("callback.mResultSent").that(callback.mResultSent).isTrue();
        expect.withMessage("callback.mStatus")
                .that(callback.mStatus)
                .isEqualTo(ProfilingResult.ERROR_FAILED_POST_PROCESSING);
    }

    /**
     * Test that a queued result for a finished profiling session fails if no profile data was
     * produced.
     */
    @Test
    public void testQueuedResult_ProfilingFinished_NoTraceData_Fails() {
        doReturn(false).when(mSpyProfilingService).tempProfileExists(any());

        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        int uid = Binder.getCallingUid();

        // Add a in progress session to queue with too many retries
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_STACK_SAMPLING,
                        new Bundle(),
                        uid,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.PROFILING_FINISHED);
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(uid, queue);

        // Add a profiling result callback
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(uid, Arrays.asList(callback));

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(uid);

        // Confirm that it verifies for temp profile existence
        verify(mSpyProfilingService, times(1)).tempProfileExists(any());

        // Confirm that it informs the user of error due to no profile data
        // being written and that an error message is provided.
        assertEquals(ProfilingResult.ERROR_FAILED_EXECUTING, callback.mStatus);
        assertNotNull(callback.mError);

        verify(mSpyProfilingService, times(0)).beginMoveFileToAppStorage(any());
    }

    /**
     * Test that a queued result for an unredacted trace follows the path to be redacted. It will
     * not actually be redacted because there was no trace run to redact.
     */
    @Test
    public void testQueuedResult_TraceUnredacted() {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Add a in progress session to queue with too many retries
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.PROFILING_FINISHED);
        // Set profiling start time to ensure the session is not cleaned up by being deemed too old.
        session.setProfilingStartTimeMs(System.currentTimeMillis());
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, queue);

        // Add a callback directly with fake uid
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(FAKE_UID, Arrays.asList(callback));

        mSpyProfilingService.handlePendingResults(FAKE_UID);
        verify(mSpyProfilingService, times(1)).handleRedactionRequiredResult(any());
        // Confirm that the correct path was called. Callback will be for failed post processing
        // because we cannot copy from this context.
        expect.withMessage("callback.mResultSent").that(callback.mResultSent).isTrue();
        expect.withMessage("callback.mStatus")
                .that(callback.mStatus)
                .isEqualTo(ProfilingResult.ERROR_FAILED_POST_PROCESSING);
    }

    /** Test that a queued result for an unredacted trace follows the path to be redacted. */
    @Test
    public void testQueuedResult_TraceRedacted() {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        int uid = Binder.getCallingUid();

        // Add a in progress session to queue with state redacted
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        uid,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.REDACTED);
        session.setProfilingStartTimeMs(System.currentTimeMillis());
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(uid, queue);

        // Add a callback directly
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(uid, Arrays.asList(callback));

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(uid);

        // Confirm that the correct path was called.
        verify(mSpyProfilingService, times(1)).beginMoveFileToAppStorage(any());
        verify(mSpyProfilingService, times(1))
                .processTracingSessionResultCallback(any(), eq(false));
        expect.withMessage("callback.mFileRequested").that(callback.mFileRequested).isTrue();
        expect.withMessage("callback.mResultSent").that(callback.mResultSent).isTrue();
        expect.withMessage("callback.mStatus")
                .that(callback.mStatus)
                .isEqualTo(ProfilingResult.ERROR_FAILED_POST_PROCESSING);
    }

    /**
     * Test that a queued result for an unredacted stack sampling session follows the path to be
     * redacted.
     */
    @Test
    public void testQueuedResult_StackSampling_RedactionEnabled() {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        int uid = Binder.getCallingUid();

        // Add a in progress session to queue with state redacted
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_STACK_SAMPLING,
                        new Bundle(),
                        uid,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.REDACTED);
        session.setProfilingStartTimeMs(System.currentTimeMillis());
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(uid, queue);

        // Add a callback directly
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(uid, Arrays.asList(callback));

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(uid);

        // Confirm that the correct path was called.
        verify(mSpyProfilingService, times(1)).beginMoveFileToAppStorage(any());
        verify(mSpyProfilingService, times(1))
                .processTracingSessionResultCallback(any(), eq(false));
        expect.withMessage("callback.mFileRequested").that(callback.mFileRequested).isTrue();
        expect.withMessage("callback.mResultSent").that(callback.mResultSent).isTrue();
        expect.withMessage("callback.mStatus")
                .that(callback.mStatus)
                .isEqualTo(ProfilingResult.ERROR_FAILED_POST_PROCESSING);
    }

    /**
     * Test that a queued result for an already redacted and copied trace successfully triggers a
     * callback.
     *
     * <p>Success callback will be received in this case because there is no attempt to re-copy
     * files which would have failed from this context.
     */
    @Test
    public void testQueuedResult_AlreadyCopied() {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Add a in progress session to queue with too many retries
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.COPIED_FILE);
        session.setError(ProfilingResult.ERROR_NONE);
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, queue);

        // Add a callback directly with fake uid
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(FAKE_UID, Arrays.asList(callback));

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(FAKE_UID);

        // Confirm that the correct path was called and a success callback was received.
        // And does not advance.
        verify(mSpyProfilingService, times(1))
                .processTracingSessionResultCallback(any(), eq(false));
        assertFalse(mSpyProfilingService.mPendingProfilingResultStore.contains(FAKE_UID));
    }

    /**
     * Test that a queued result for a session with state of error occurred correctly progresses to
     * next step of triggering callback.
     */
    @Test
    public void testQueuedResult_ErrorOccurred() {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Add a in progress session to queue with state error occurred
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.ERROR_OCCURRED);
        session.setError(ProfilingResult.ERROR_UNKNOWN);
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, queue);

        // Add a callback directly with fake uid
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(FAKE_UID, Arrays.asList(callback));

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(FAKE_UID);

        // Confirm that the correct path was called and an error callback was received.
        // And does not advance.
        verify(mSpyProfilingService, times(1))
                .processTracingSessionResultCallback(any(), eq(false));
        expect.withMessage("callback.mResultSent").that(callback.mResultSent).isTrue();
        expect.withMessage("callback.mStatus")
                .that(callback.mStatus)
                .isEqualTo(ProfilingResult.ERROR_UNKNOWN);
    }

    /**
     * Test that a queued result for a session with state of notified requester correctly progresses
     * to next step of cleaning up and does not trigger any further callbacks.
     */
    @Test
    public void testQueuedResult_NotifiedRequester() {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Add a in progress session to queue with state notified requester
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.NOTIFIED_REQUESTER);
        session.setError(ProfilingResult.ERROR_NONE);
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, queue);

        // Add a callback directly with fake uid
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(FAKE_UID, Arrays.asList(callback));

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(FAKE_UID);

        // Confirm that the correct path was called.
        verify(mSpyProfilingService, times(1)).cleanupTracingSession(any(), anyBoolean());
        expect.withMessage("mSpyProfilingService.mPendingProfilingResultStore.contains(FAKE_UID)")
                .that(mSpyProfilingService.mPendingProfilingResultStore.contains(FAKE_UID))
                .isFalse();
        expect.withMessage("callback.mResultSent").that(callback.mResultSent).isFalse();
    }

    /**
     * Test that a queued result that was started longer than max queue time ago is successfully
     * cleaned up when the queue is triggered for a different uid.
     */
    @Test
    public void testQueuedResult_Cleanup() {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Add a in progress session to queue that was started more than max duration ago.
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.COPIED_FILE);
        session.setProfilingStartTimeMs(
                System.currentTimeMillis()
                        - 1000
                        - ProfilingService.PROFILING_RESULT_MAX_RETAINED_DURATION_MS);
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, queue);

        int fakeUid2 = FAKE_UID + 1;

        // Add a callback directly with a different fake uid
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(fakeUid2, Arrays.asList(callback));

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(fakeUid2);

        // Confirm the old result was cleaned up.
        assertEquals(0, mSpyProfilingService.mPendingProfilingResultStore.size());
    }

    /**
     * Test that a queued result with state of CLEANED_UP is successfully removed from the queue
     * when handlePendingResults is called.
     */
    @Test
    public void testQueuedResult_CleanedUpStateRemoved() {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Add a session in CLEANED_UP state.
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.CLEANED_UP);
        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, queue);

        // Verify it was put in queue.
        assertEquals(1, mSpyProfilingService.mPendingProfilingResultStore.size());

        // Trigger handle queued results
        mSpyProfilingService.handlePendingResults(FAKE_UID);

        // Confirm that the CLEANED_UP result was removed.
        assertFalse(mSpyProfilingService.mPendingProfilingResultStore.contains(FAKE_UID));
    }

    /**
     * Test that clearPendingProfilingResultStore works correctly, clearing queue and deleting
     * files.
     */
    @Test
    public void testClearQueue() throws Exception {
        // Clear all existing queued results.
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        int uid = Binder.getCallingUid();

        // Add a session to queue
        List<TracingSession> queue = new ArrayList<TracingSession>();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        new Bundle(),
                        uid,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.PROFILING_FINISHED);

        queue.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(uid, queue);

        // Verify queue is not empty
        assertEquals(1, mSpyProfilingService.mPendingProfilingResultStore.size());

        // Persist queue to disk first to ensure file exists.
        mSpyProfilingService.mPendingProfilingResultStore.persistToDisk();
        assertTrue(mSpyProfilingService.mPersistResultsFile.exists());

        // Trigger clearPendingProfilingResultStore
        mSpyProfilingService.clearPendingProfilingResultStore();

        // Confirm that the queue is empty
        assertEquals(0, mSpyProfilingService.mPendingProfilingResultStore.size());

        // Confirm file was deleted
        assertFalse(mSpyProfilingService.mPersistResultsFile.exists());
    }

    @SuppressWarnings("GuardedBy") // Suppress warning for mSpyProfilingService lock.
    @Test
    public void testTemporaryDirectoryCleanup_inActiveSession() throws Exception {
        // Setup the temporary directory in app storage so we can access it from this context. Make
        // sure it exists and is empty.
        File directory = new File(mContext.getFilesDir().getPath());
        directory.delete();
        directory.mkdirs();
        assertTrue(directory.isDirectory());

        // Create 3 files, 1 to be tracked and 2 not to be tracked
        File trackedFile = createAndConfirmFileExists(directory, "tracked_active_file");
        File untrackedFile1 = createAndConfirmFileExists(directory, "untracked_file_1");
        File untrackedFile2 = createAndConfirmFileExists(directory, "untracked_file_2");

        // Add the tracked file to active sessions
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setFileName(trackedFile.getName());
        mSpyProfilingService.mActiveTracingSessions.put(session.getKey(), session);
        assertEquals(1, mSpyProfilingService.mActiveTracingSessions.size());

        // Now trigger the cleanup
        mSpyProfilingService.cleanupTemporaryDirectoryLocked(directory.getPath());

        // Finally, confirm that the 1 tracked file is still present and that the 2 non-tracked
        // files were deleted.
        confirmNonEmptyFileExists(trackedFile);
        expect.withMessage("untrackedFile1.exists()").that(untrackedFile1.exists()).isFalse();
        expect.withMessage("untrackedFile2.exists()").that(untrackedFile2.exists()).isFalse();
    }

    @SuppressWarnings("GuardedBy") // Suppress warning for mSpyProfilingService lock.
    @Test
    public void testTemporaryDirectoryCleanup_inQueuedSession() throws Exception {
        // Setup the temporary directory in app storage so we can access it from this context. Make
        // sure it exists and is empty.
        File directory = new File(mContext.getFilesDir().getPath());
        directory.delete();
        directory.mkdirs();
        assertTrue(directory.isDirectory());

        // Create 5 files, 3 to be tracked and 2 not to be tracked
        File trackedFile1 = createAndConfirmFileExists(directory, "tracked_queued_file_1");
        File trackedFile2 = createAndConfirmFileExists(directory, "tracked_queued_file_2");
        File trackedFile3 = createAndConfirmFileExists(directory, "tracked_queued_file_3");
        File untrackedFile1 = createAndConfirmFileExists(directory, "untracked_file_1");
        File untrackedFile2 = createAndConfirmFileExists(directory, "untracked_file_2");

        // Add the 3 tracked files to active sessions, 2 under 1 uid and 1 under another.
        int fakeUid2 = FAKE_UID + 1;
        // Create the fake sessions and set their filenames.
        TracingSession session1 =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session1.setRedactedFileName(trackedFile1.getName());
        TracingSession session2 =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        new Bundle(),
                        fakeUid2,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session2.setFileName(trackedFile2.getName());
        TracingSession session3 =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        new Bundle(),
                        fakeUid2,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_LEAST_SIG_BITS,
                        KEY_MOST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session3.setFileName(trackedFile3.getName());
        // Put 1 session in one list.
        List<TracingSession> sessionList1 = new ArrayList<TracingSession>(Arrays.asList(session1));
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, sessionList1);
        // Put 2 sessions in the other list.
        List<TracingSession> sessionList2 =
                new ArrayList<TracingSession>(Arrays.asList(session2, session3));
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(fakeUid2, sessionList2);

        // Make sure all lists have been added.
        assertEquals(2, mSpyProfilingService.mPendingProfilingResultStore.size());

        // Now trigger the cleanup
        mSpyProfilingService.cleanupTemporaryDirectoryLocked(directory.getPath());

        // Finally, confirm that the 3 tracked files are still present and that the 2 non-tracked
        // files were deleted.
        confirmNonEmptyFileExists(trackedFile1);
        confirmNonEmptyFileExists(trackedFile2);
        confirmNonEmptyFileExists(trackedFile3);
        expect.withMessage("untrackedFile1.exists()").that(untrackedFile1.exists()).isFalse();
        expect.withMessage("untrackedFile2.exists()").that(untrackedFile2.exists()).isFalse();
    }

    /** Test that result callbacks are correctly cleaned up when new callbacks are added. */
    @Test
    public void testResultCallbacksCleanup() throws Exception {
        mSpyProfilingService.mResultCallbacks.clear();

        // Create 4 callbacks and mock binder dead in 2 of them.
        ProfilingResultCallback callbackAlive1 = new ProfilingResultCallback();
        ProfilingResultCallback callbackAlive2 = new ProfilingResultCallback();
        ProfilingResultCallback callbackDead1 = spy(new ProfilingResultCallback());
        doReturn(false).when(callbackDead1).isBinderAlive();
        ProfilingResultCallback callbackDead2 = spy(new ProfilingResultCallback());
        doReturn(false).when(callbackDead2).isBinderAlive();

        // Register alive callback and confirm it's retained.
        mSpyProfilingService.registerResultsCallback(true, callbackAlive1);
        assertEquals(1, mSpyProfilingService.mResultCallbacks.get(Binder.getCallingUid()).size());

        // Register dead callback. Cleanup is not performed on just added callback so expect 2
        // callbacks to be present.
        mSpyProfilingService.registerResultsCallback(true, callbackDead1);
        assertEquals(2, mSpyProfilingService.mResultCallbacks.get(Binder.getCallingUid()).size());

        // Register another dead callback. Cleanup is expected to remove the first dead callback and
        // leave the new one so size should still be 2.
        mSpyProfilingService.registerResultsCallback(true, callbackDead2);
        assertEquals(2, mSpyProfilingService.mResultCallbacks.get(Binder.getCallingUid()).size());

        // Register another alive callback. Cleanup should now remove the 2nd dead callback leaving
        // the 2 alive callbacks in place.
        mSpyProfilingService.registerResultsCallback(true, callbackAlive2);
        assertEquals(2, mSpyProfilingService.mResultCallbacks.get(Binder.getCallingUid()).size());
    }

    /**
     * Test that adding triggers adds to the correct process and overwrites with new results when
     * the same trigger, uid, and process name are used.
     */
    @Test
    public void testAddTriggers() throws Exception {
        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // Now add several triggers:
        // First add 2 different triggers to the same uid/package
        mSpyProfilingService.addTrigger(
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN,
                RATE_LIMITING_0_HOURS_BETWEEN);
        mSpyProfilingService.addTrigger(
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_ANR,
                RATE_LIMITING_0_HOURS_BETWEEN);
        // And add one to another uid with the same package name.
        mSpyProfilingService.addTrigger(
                FAKE_UID_2,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_ANR,
                RATE_LIMITING_0_HOURS_BETWEEN);

        // Confirm they are represented correctly.
        assertEquals(2, getTriggerCount(APP_PACKAGE_NAME, FAKE_UID));
        assertEquals(1, getTriggerCount(APP_PACKAGE_NAME, FAKE_UID_2));
        confirmProfilingTriggerEquals(
                getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTrigger.TRIGGER_TYPE_ANR),
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_ANR,
                0);
        confirmProfilingTriggerEquals(
                getTrigger(APP_PACKAGE_NAME, FAKE_UID_2, ProfilingTrigger.TRIGGER_TYPE_ANR),
                FAKE_UID_2,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_ANR,
                0);

        // Now add a repeated trigger with 1 field changed.
        mSpyProfilingService.addTrigger(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANR, 100);

        // Confirm the new value is set.
        assertEquals(
                100,
                getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTrigger.TRIGGER_TYPE_ANR)
                        .getRateLimitingPeriodHours());
    }

    /** Test that app level rate limiting works correctly in the allow case. */
    @Test
    public void testProcessTrigger_appLevelRateLimit_allow() throws Exception {
        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // Override the system rate limiter to always pass, we're not testing that here.
        doReturn(RateLimiter.RATE_LIMIT_RESULT_ALLOWED)
                .when(mRateLimiter)
                .isProfilingRequestAllowed(anyInt(), anyInt(), eq(true), any());

        // And setup some mocks.
        mSpyProfilingService.mSystemTriggeredTraceUniqueSessionName = "something_non_null";
        doReturn(true).when(mActiveTrace).isAlive();
        mSpyProfilingService.mSystemTriggeredTraceProcess = mActiveTrace;

        // Setup some rate limiting values. Since this is an allow test, set the last run to be 1
        // hour more than the rate limiting period.
        int rateLimitingPeriodHours = 10;
        long fakeLastTriggerTimeMs =
                System.currentTimeMillis() - ((rateLimitingPeriodHours + 1) * 60L * 60L * 1000L);

        // Add the trigger we'll use.
        mSpyProfilingService.addTrigger(
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_ANR,
                rateLimitingPeriodHours);

        // Set the last run time.
        getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTrigger.TRIGGER_TYPE_ANR)
                .setLastTriggeredTimeMs(fakeLastTriggerTimeMs);

        // Now process the trigger.
        mSpyProfilingService.processTriggerInternal(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANR, null, null);

        // Get the new trigger time and make sure it's later than the fake one, indicating it ran.
        long newTriggerTime =
                getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTrigger.TRIGGER_TYPE_ANR)
                        .getLastTriggeredTimeMs();
        assertTrue(newTriggerTime > fakeLastTriggerTimeMs);
    }

    /** Test that app level rate limiting works correctly in the deny case. */
    @Test
    public void testProcessTrigger_appLevelRateLimit_deny() throws Exception {
        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // Override the system rate limiter to always pass, we're not testing that here.
        doReturn(RateLimiter.RATE_LIMIT_RESULT_ALLOWED)
                .when(mRateLimiter)
                .isProfilingRequestAllowed(anyInt(), anyInt(), eq(true), any());

        // And setup some mocks.
        mSpyProfilingService.mSystemTriggeredTraceUniqueSessionName = "something_non_null";
        doReturn(true).when(mActiveTrace).isAlive();
        mSpyProfilingService.mSystemTriggeredTraceProcess = mActiveTrace;

        // Setup some rate limiting values. Since this is a deny test, set the last run to be 1 hour
        // less than the rate limiting period.
        int rateLimitingPeriodHours = 10;
        long fakeLastTriggerTimeMs =
                System.currentTimeMillis() - ((rateLimitingPeriodHours - 1) * 60L * 60L * 1000L);

        // Add the trigger we'll use,
        mSpyProfilingService.addTrigger(
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_ANR,
                rateLimitingPeriodHours);

        // Set the last run time.
        getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTrigger.TRIGGER_TYPE_ANR)
                .setLastTriggeredTimeMs(fakeLastTriggerTimeMs);

        // Now process the trigger.
        mSpyProfilingService.processTriggerInternal(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANR, null, null);

        // Get the new trigger time and make sure it's equal to the fake one, indicating it did not
        // run.
        long newTriggerTime =
                getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTrigger.TRIGGER_TYPE_ANR)
                        .getLastTriggeredTimeMs();
        assertEquals(fakeLastTriggerTimeMs, newTriggerTime);
    }

    /** Test that system level rate limiting works correctly in the allow case. */
    @Test
    public void testProcessTrigger_systemLevelRateLimit_allow() throws Exception {
        overrideRateLimiterDefaults();

        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // And setup some mocks.
        mSpyProfilingService.mSystemTriggeredTraceUniqueSessionName = "something_non_null";
        doReturn(true).when(mActiveTrace).isAlive();
        mSpyProfilingService.mSystemTriggeredTraceProcess = mActiveTrace;

        // Add the trigger we'll use.
        mSpyProfilingService.addTrigger(
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN,
                /*Set to 0 as we're not testing rate limiting here.*/
                RATE_LIMITING_0_HOURS_BETWEEN);

        // Now process the trigger.
        mSpyProfilingService.processTriggerInternal(
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN,
                null,
                null);

        // Get the new trigger time and make sure it's later than 0, indicating it ran.
        long newTriggerTime =
                getTrigger(
                                APP_PACKAGE_NAME,
                                FAKE_UID,
                                ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN)
                        .getLastTriggeredTimeMs();
        assertTrue(newTriggerTime > 0);
    }

    /** Test that system level rate limiting works correctly in the deny case. */
    @Test
    public void testProcessTrigger_systemLevelRateLimit_deny() throws Exception {
        overrideRateLimiterDefaults();

        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // And setup some mocks.
        mSpyProfilingService.mSystemTriggeredTraceUniqueSessionName = "something_non_null";
        doReturn(true).when(mActiveTrace).isAlive();
        mSpyProfilingService.mSystemTriggeredTraceProcess = mActiveTrace;

        // Add record with high cost to rate limiter so that it won't allow future runs.
        getRateLimiterPastRunsShort().add(FAKE_UID, 1000, System.currentTimeMillis());

        // Wait 1 ms to ensure time has ticked and avoid potential flake.
        sleep(1);

        // Add the trigger we'll use,
        mSpyProfilingService.addTrigger(
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN,
                /*Set to 0 as we're not testing rate limiting here.*/
                RATE_LIMITING_0_HOURS_BETWEEN);

        // Now process the trigger.
        mSpyProfilingService.processTriggerInternal(
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN,
                null,
                null);

        // Get the new trigger time and make sure it's equal to 0, indicating it did not run.
        long newTriggerTime =
                getTrigger(
                                APP_PACKAGE_NAME,
                                FAKE_UID,
                                ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN)
                        .getLastTriggeredTimeMs();
        assertEquals(0, newTriggerTime);
    }

    /**
     * Test that scheduling for system triggered profiling trace start works correctly, configuring
     * run delay for correct amount of time.
     */
    @Test
    public void testSystemTriggeredProfiling_Scheduling() throws Exception {
        // Override system triggered trace start values so that the trace will be attempted to be
        // started within the test duration. If these values are changed, make sure to update the
        // additional delay below as well.
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MIN_PERIOD_SECONDS,
                3);
        updateDeviceConfigAndWaitForChange(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MAX_PERIOD_SECONDS,
                4);

        // Cancel the already scheduled future and set to null, if applicable.
        if (mSpyProfilingService.mStartSystemTriggeredTraceScheduledFuture != null) {
            mSpyProfilingService.mStartSystemTriggeredTraceScheduledFuture.cancel(true);
            mSpyProfilingService.mStartSystemTriggeredTraceScheduledFuture = null;
        }

        // Schedule a start of system triggered trace.
        mSpyProfilingService.scheduleNextSystemTriggeredTraceStart(
                false /* isInitialBootScheduled */);

        // Confirm the future is scheduled and that an attempt to start the trace has not occurred
        // yet.
        assertNotNull(mSpyProfilingService.mStartSystemTriggeredTraceScheduledFuture);
        assertFalse(mSpyProfilingService.mStartSystemTriggeredTraceScheduledFuture.isDone());
        verify(mSpyProfilingService, times(0)).startSystemTriggeredTrace();

        // Wait for 2 seconds longer than the scheduled future delay so that the future can execute
        // once, but not twice. 2 seconds is selected as the extra delay because it is less than 3
        // which is set as min for period above, but also the highest value possible to give time to
        // execute.
        long delay =
                mSpyProfilingService.mStartSystemTriggeredTraceScheduledFuture.getDelay(
                        TimeUnit.SECONDS);
        sleep((delay + 2L) * 1000L);

        // Finally, confirm that the future ran by confirming that an attempt to start the trace was
        // made. We don't confirm that it actually started as we can't actually start the trace from
        // this context.
        verify(mSpyProfilingService, times(1)).startSystemTriggeredTrace();
    }

    /** Test that persisting and loading background trace start timestamp works correctly. */
    @Test
    @SuppressWarnings("GuardedBy") // Suppress warning for mSpyProfilingService lock.
    public void testBackgroundTracePersistence_PersistAndLoad() {
        long testTimestamp = 1700000000000L;
        mSpyProfilingService.mLastStartedSystemTriggeredTraceMs = testTimestamp;

        assertWithMessage("persistServiceStateToDisk()")
                .that(mSpyProfilingService.persistServiceStateToDisk())
                .isTrue();

        mSpyProfilingService.mLastStartedSystemTriggeredTraceMs = 0;
        mSpyProfilingService.loadServiceStateFromDisk();

        assertWithMessage("mLastStartedSystemTriggeredTraceMs")
                .that(mSpyProfilingService.mLastStartedSystemTriggeredTraceMs)
                .isEqualTo(testTimestamp);
    }

    /**
     * Test that initial scheduling after boot subtracts elapsed delta since last background trace
     * run.
     */
    @Test
    @SuppressWarnings("GuardedBy") // Suppress warning for mSpyProfilingService lock.
    public void testSystemTriggeredProfiling_InitialScheduleSubtractsElapsedDelta()
            throws Exception {
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MIN_PERIOD_SECONDS,
                100);
        updateDeviceConfigAndWaitForChange(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MAX_PERIOD_SECONDS,
                100);

        ScheduledExecutorService mockExecutor = mock(ScheduledExecutorService.class);
        ScheduledFuture<?> mockFuture = mock(ScheduledFuture.class);
        doReturn(mockFuture)
                .when(mockExecutor)
                .schedule(any(Runnable.class), anyLong(), eq(TimeUnit.SECONDS));
        mSpyProfilingService.mScheduledExecutorService = mockExecutor;

        // Simulate a trace that started 30 seconds ago.
        mSpyProfilingService.mLastStartedSystemTriggeredTraceMs =
                System.currentTimeMillis() - 30_000L;

        mSpyProfilingService.scheduleNextSystemTriggeredTraceStart(
                true /* isInitialBootScheduled */);

        ArgumentCaptor<Long> delayCaptor = ArgumentCaptor.forClass(Long.class);
        var unused =
                verify(mockExecutor)
                        .schedule(any(Runnable.class), delayCaptor.capture(), eq(TimeUnit.SECONDS));

        // Delay should be exactly 70 seconds (100 - 30).
        assertWithMessage("scheduled delay in seconds").that(delayCaptor.getValue()).isEqualTo(70L);
    }

    /**
     * Test that initial scheduling when elapsed time exceeds configured period results in 0 delay.
     */
    @Test
    @SuppressWarnings("GuardedBy") // Suppress warning for mSpyProfilingService lock.
    public void testSystemTriggeredProfiling_InitialScheduleElapsedExceedsPeriod_RunsImmediately()
            throws Exception {
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MIN_PERIOD_SECONDS,
                100);
        updateDeviceConfigAndWaitForChange(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MAX_PERIOD_SECONDS,
                100);

        ScheduledExecutorService mockExecutor = mock(ScheduledExecutorService.class);
        ScheduledFuture<?> mockFuture = mock(ScheduledFuture.class);
        doReturn(mockFuture)
                .when(mockExecutor)
                .schedule(any(Runnable.class), anyLong(), eq(TimeUnit.SECONDS));
        mSpyProfilingService.mScheduledExecutorService = mockExecutor;

        // Simulate a trace that started 150 seconds ago (longer than the 100s period).
        mSpyProfilingService.mLastStartedSystemTriggeredTraceMs =
                System.currentTimeMillis() - 150_000L;

        mSpyProfilingService.scheduleNextSystemTriggeredTraceStart(
                true /* isInitialBootScheduled */);

        ArgumentCaptor<Long> delayCaptor = ArgumentCaptor.forClass(Long.class);
        var unused =
                verify(mockExecutor)
                        .schedule(any(Runnable.class), delayCaptor.capture(), eq(TimeUnit.SECONDS));

        assertWithMessage("scheduled delay in seconds").that(delayCaptor.getValue()).isEqualTo(0L);
    }

    /** Test that subsequent scheduling runs do not subtract delta and use the full period. */
    @Test
    @SuppressWarnings("GuardedBy") // Suppress warning for mSpyProfilingService lock.
    public void testSystemTriggeredProfiling_SubsequentScheduleUsesFullPeriod() throws Exception {
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MIN_PERIOD_SECONDS,
                100);
        updateDeviceConfigAndWaitForChange(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MAX_PERIOD_SECONDS,
                100);

        ScheduledExecutorService mockExecutor = mock(ScheduledExecutorService.class);
        ScheduledFuture<?> mockFuture = mock(ScheduledFuture.class);
        doReturn(mockFuture)
                .when(mockExecutor)
                .schedule(any(Runnable.class), anyLong(), eq(TimeUnit.SECONDS));
        mSpyProfilingService.mScheduledExecutorService = mockExecutor;

        mSpyProfilingService.mLastStartedSystemTriggeredTraceMs =
                System.currentTimeMillis() - 30_000L;

        mSpyProfilingService.scheduleNextSystemTriggeredTraceStart(
                false /* isInitialBootScheduled */);

        ArgumentCaptor<Long> delayCaptor = ArgumentCaptor.forClass(Long.class);
        var unused =
                verify(mockExecutor)
                        .schedule(any(Runnable.class), delayCaptor.capture(), eq(TimeUnit.SECONDS));

        assertWithMessage("scheduled delay in seconds")
                .that(delayCaptor.getValue())
                .isEqualTo(100L);
    }

    /** Test that initial schedule with no previous run timestamp uses the full period. */
    @Test
    @SuppressWarnings("GuardedBy") // Suppress warning for mSpyProfilingService lock.
    public void testSystemTriggeredProfiling_InitialScheduleNeverRun_UsesFullPeriod()
            throws Exception {
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MIN_PERIOD_SECONDS,
                100);
        updateDeviceConfigAndWaitForChange(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MAX_PERIOD_SECONDS,
                100);

        ScheduledExecutorService mockExecutor = mock(ScheduledExecutorService.class);
        ScheduledFuture<?> mockFuture = mock(ScheduledFuture.class);
        doReturn(mockFuture)
                .when(mockExecutor)
                .schedule(any(Runnable.class), anyLong(), eq(TimeUnit.SECONDS));
        mSpyProfilingService.mScheduledExecutorService = mockExecutor;

        mSpyProfilingService.mLastStartedSystemTriggeredTraceMs = 0;

        mSpyProfilingService.scheduleNextSystemTriggeredTraceStart(
                true /* isInitialBootScheduled */);

        ArgumentCaptor<Long> delayCaptor = ArgumentCaptor.forClass(Long.class);
        var unused =
                verify(mockExecutor)
                        .schedule(any(Runnable.class), delayCaptor.capture(), eq(TimeUnit.SECONDS));

        assertWithMessage("scheduled delay in seconds")
                .that(delayCaptor.getValue())
                .isEqualTo(100L);
    }

    /** Test that initial schedule with clock moving backwards (clock skew) uses the full period. */
    @Test
    @SuppressWarnings("GuardedBy") // Suppress warning for mSpyProfilingService lock.
    public void testSystemTriggeredProfiling_InitialScheduleClockSkew_UsesFullPeriod()
            throws Exception {
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MIN_PERIOD_SECONDS,
                100);
        updateDeviceConfigAndWaitForChange(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.SYSTEM_TRIGGERED_TRACE_MAX_PERIOD_SECONDS,
                100);

        ScheduledExecutorService mockExecutor = mock(ScheduledExecutorService.class);
        ScheduledFuture<?> mockFuture = mock(ScheduledFuture.class);
        doReturn(mockFuture)
                .when(mockExecutor)
                .schedule(any(Runnable.class), anyLong(), eq(TimeUnit.SECONDS));
        mSpyProfilingService.mScheduledExecutorService = mockExecutor;

        // Timestamp in the future (simulating clock rolled back).
        mSpyProfilingService.mLastStartedSystemTriggeredTraceMs =
                System.currentTimeMillis() + 60_000L;

        mSpyProfilingService.scheduleNextSystemTriggeredTraceStart(
                true /* isInitialBootScheduled */);

        ArgumentCaptor<Long> delayCaptor = ArgumentCaptor.forClass(Long.class);
        var unused =
                verify(mockExecutor)
                        .schedule(any(Runnable.class), delayCaptor.capture(), eq(TimeUnit.SECONDS));

        assertWithMessage("scheduled delay in seconds")
                .that(delayCaptor.getValue())
                .isEqualTo(100L);
    }

    /**
     * Test that the all trigger type works correctly, not impacting or being impacted by adding
     * individual triggers.
     */
    @Test
    public void testSystemTriggeredProfiling_AddTriggerAll() throws Exception {
        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // Add a trigger.
        mSpyProfilingService.addTrigger(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_KILL_RECENTS, 0);

        // Verify that the trigger is added.
        assertTrue(
                getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTrigger.TRIGGER_TYPE_KILL_RECENTS)
                        != null);

        // Add all profiling triggers.
        mSpyProfilingService.addTrigger(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTriggerData.TRIGGER_ALL, 0);

        // Verify that the all trigger was added and that previously registered one remained.
        assertEquals(2, getTriggerCount(APP_PACKAGE_NAME, FAKE_UID));
        assertTrue(
                getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTriggerData.TRIGGER_ALL) != null);
        assertTrue(
                getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTrigger.TRIGGER_TYPE_KILL_RECENTS)
                        != null);

        // Add another trigger.
        mSpyProfilingService.addTrigger(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_KILL_TASK_MANAGER, 0);

        // Verify that the new trigger was added, and that the previously present all and specific
        // triggers remain.
        expect.withMessage("getTriggerCount(APP_PACKAGE_NAME," + " FAKE_UID)")
                .that(getTriggerCount(APP_PACKAGE_NAME, FAKE_UID))
                .isEqualTo(3);
        expect.withMessage(
                        "mSpyProfilingService .mAppTriggers .get(APP_PACKAGE_NAME, FAKE_UID)"
                                + " .contains(ProfilingTriggerData.TRIGGER_ALL)")
                .that(
                        getTrigger(APP_PACKAGE_NAME, FAKE_UID, ProfilingTriggerData.TRIGGER_ALL)
                                != null)
                .isTrue();
        expect.withMessage(
                        "mSpyProfilingService .mAppTriggers .get(APP_PACKAGE_NAME, FAKE_UID)"
                                + " .contains(ProfilingTrigger.TRIGGER_TYPE_KILL_TASK_MANAGER)")
                .that(
                        getTrigger(
                                        APP_PACKAGE_NAME,
                                        FAKE_UID,
                                        ProfilingTrigger.TRIGGER_TYPE_KILL_TASK_MANAGER)
                                != null)
                .isTrue();
        expect.withMessage(
                        "mSpyProfilingService .mAppTriggers .get(APP_PACKAGE_NAME, FAKE_UID)"
                                + " .contains(ProfilingTrigger.TRIGGER_TYPE_KILL_RECENTS)")
                .that(
                        getTrigger(
                                        APP_PACKAGE_NAME,
                                        FAKE_UID,
                                        ProfilingTrigger.TRIGGER_TYPE_KILL_RECENTS)
                                != null)
                .isTrue();
    }

    /**
     * Test that getTriggerDataObject returns the correct object for different states. See method
     * javadoc for more details.
     */
    @Test
    public void testSystemTriggeredProfiling_GetTriggerDataObject() throws Exception {
        // First, clear the data structure.
        mSpyProfilingService.mAppTriggers.clear();

        // Get the trigger object for any trigger type.
        ProfilingTriggerData trigger =
                mSpyProfilingService.getTriggerDataObject(
                        FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_KILL_FORCE_STOP);

        // Verify that the trigger object is null.
        assertNull(trigger);

        // Add all profiling triggers.
        mSpyProfilingService.addTrigger(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTriggerData.TRIGGER_ALL, 0);

        // Get the trigger object for any trigger type.
        trigger =
                mSpyProfilingService.getTriggerDataObject(
                        FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_KILL_FORCE_STOP);

        // Verify that the all triggers object is returned.
        assertEquals(ProfilingTriggerData.TRIGGER_ALL, trigger.getTriggerType());

        // Now add a specific trigger.
        mSpyProfilingService.addTrigger(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_KILL_FORCE_STOP, 0);

        // Get the trigger object for the added trigger type.
        trigger =
                mSpyProfilingService.getTriggerDataObject(
                        FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_KILL_FORCE_STOP);

        // Verify that the correct specific trigger type object is returned, and not the all
        // triggers object is not returned.
        assertNotEquals(ProfilingTriggerData.TRIGGER_ALL, trigger.getTriggerType());
        assertEquals(ProfilingTrigger.TRIGGER_TYPE_KILL_FORCE_STOP, trigger.getTriggerType());

        // Get the trigger object for a different not added trigger type.
        trigger =
                mSpyProfilingService.getTriggerDataObject(
                        FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_KILL_RECENTS);

        // Verify that the all triggers object is returned.
        assertEquals(ProfilingTriggerData.TRIGGER_ALL, trigger.getTriggerType());
    }

    @Test
    public void testStartSystemTriggeredTrace_debugPackageName() {
        // First, clear any existing triggers.
        mSpyProfilingService.mAppTriggers.clear();
        assertWithMessage("mSpyProfilingService.mAppTriggers.size()")
                .that(mSpyProfilingService.mAppTriggers.size())
                .isEqualTo(0);

        // Set the debug package name directly.
        mSpyProfilingService.handleDebugPackageChangeLocked(APP_PACKAGE_NAME);

        // Confirm the startSystemTriggeredTrace was called and started the actual profiling
        // process.
        verify(mSpyProfilingService, times(1)).startSystemTriggeredTrace();
        verify(mSpyProfilingService, times(1)).startProfilingProcess(any(), anyString());
    }

    @Test
    public void testStartSystemTriggeredTrace_nullDebugPackageName() {
        // First, clear any existing triggers.
        mSpyProfilingService.mAppTriggers.clear();
        assertWithMessage("mSpyProfilingService.mAppTriggers.size()")
                .that(mSpyProfilingService.mAppTriggers.size())
                .isEqualTo(0);

        // Set the null debug package name directly.
        mSpyProfilingService.handleDebugPackageChangeLocked(/* newDebugPackageName */ null);

        // Confirm the startSystemTriggeredTrace and startProfilingProcess were not called.
        verify(mSpyProfilingService, never()).startSystemTriggeredTrace();
        verify(mSpyProfilingService, never()).startProfilingProcess(any(), anyString());
    }

    @Test
    public void testStartSystemTriggeredTrace_OnlyNonTraceTriggers_NotStarted() {
        // First, clear any existing triggers.
        mSpyProfilingService.mAppTriggers.clear();
        assertWithMessage("mSpyProfilingService.mAppTriggers.size()")
                .that(mSpyProfilingService.mAppTriggers.size())
                .isEqualTo(0);

        // Add a trigger that does NOT use background system trace (e.g., OOM).
        ProfilingTriggerData triggerData =
                new ProfilingTriggerData(
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        ProfilingTrigger.TRIGGER_TYPE_OOM,
                        0 /* rateLimitingPeriodHours */);
        mSpyProfilingService.addTrigger(triggerData, false /* maybePersist */);

        // Call startSystemTriggeredTrace directly.
        mSpyProfilingService.startSystemTriggeredTrace();

        // Confirm that startProfilingProcess was never called.
        verify(mSpyProfilingService, never()).startProfilingProcess(any(), anyString());

        // Verify that the expected state was logged.
        verify(
                () ->
                        ProfilingStatsLog.write(
                                eq(ProfilingStatsLog.PROFILING_BACKGROUND_TRACE_STATE),
                                eq(LoggingHelper
                                    .BACKGROUND_TRACE_STATE_NOT_STARTED_NO_TRIGGERS_REGISTERED)));
    }

    @Test
    public void testStartSystemTriggeredTrace_MixedTriggers_Started() {
        // First, clear any existing triggers.
        mSpyProfilingService.mAppTriggers.clear();
        assertWithMessage("mSpyProfilingService.mAppTriggers.size()")
                .that(mSpyProfilingService.mAppTriggers.size())
                .isEqualTo(0);

        // Add a trigger that does NOT use background system trace (e.g., OOM).
        ProfilingTriggerData triggerData1 =
                new ProfilingTriggerData(
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        ProfilingTrigger.TRIGGER_TYPE_OOM,
                        0 /* rateLimitingPeriodHours */);
        // Add a trigger that DOES use background system trace (e.g., ANR).
        ProfilingTriggerData triggerData2 =
                new ProfilingTriggerData(
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        ProfilingTrigger.TRIGGER_TYPE_ANR,
                        0 /* rateLimitingPeriodHours */);
        mSpyProfilingService.addTrigger(triggerData1, false /* maybePersist */);
        mSpyProfilingService.addTrigger(triggerData2, false /* maybePersist */);

        // Call startSystemTriggeredTrace directly.
        mSpyProfilingService.startSystemTriggeredTrace();

        // Confirm that startProfilingProcess was called.
        verify(mSpyProfilingService, times(1)).startProfilingProcess(any(), anyString());
    }

    @Test
    public void testStartSystemTriggeredTrace_AppHasQuota_Started() {
        // First, clear any existing triggers.
        mSpyProfilingService.mAppTriggers.clear();

        // Add a trigger that DOES use background system trace (e.g., ANR).
        ProfilingTriggerData triggerData =
                new ProfilingTriggerData(
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        ProfilingTrigger.TRIGGER_TYPE_ANR,
                        0 /* rateLimitingPeriodHours */);
        mSpyProfilingService.addTrigger(triggerData, false /* maybePersist */);

        // Stub hasQuota to return ALLOWED
        doReturn(RateLimiter.RATE_LIMIT_RESULT_ALLOWED)
                .when(mRateLimiter)
                .hasQuota(
                        eq(FAKE_UID),
                        eq(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE),
                        eq(true),
                        any(),
                        anyBoolean());

        // Call startSystemTriggeredTrace directly.
        mSpyProfilingService.startSystemTriggeredTrace();

        // Confirm that startProfilingProcess was called.
        verify(mSpyProfilingService, times(1)).startProfilingProcess(any(), anyString());
    }

    @Test
    public void testStartSystemTriggeredTrace_NoAppHasQuota_NotStarted() {
        // First, clear any existing triggers.
        mSpyProfilingService.mAppTriggers.clear();

        // Add a trigger that DOES use background system trace (e.g., ANR).
        ProfilingTriggerData triggerData =
                new ProfilingTriggerData(
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        ProfilingTrigger.TRIGGER_TYPE_ANR,
                        0 /* rateLimitingPeriodHours */);
        mSpyProfilingService.addTrigger(triggerData, false /* maybePersist */);

        // Stub hasQuota to return BLOCKED
        doReturn(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_PROCESS)
                .when(mRateLimiter)
                .hasQuota(
                        eq(FAKE_UID),
                        eq(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE),
                        eq(true),
                        any(),
                        anyBoolean());

        // Call startSystemTriggeredTrace directly.
        mSpyProfilingService.startSystemTriggeredTrace();

        // Confirm that startProfilingProcess was never called.
        verify(mSpyProfilingService, never()).startProfilingProcess(any(), anyString());

        // Verify that the expected state was logged.
        verify(
                () ->
                        ProfilingStatsLog.write(
                                eq(ProfilingStatsLog.PROFILING_BACKGROUND_TRACE_STATE),
                                eq(
                                        LoggingHelper
                                                .BACKGROUND_TRACE_STATE_NOT_STARTED_NO_RATE_LIMITING_QUOTA)));
    }

    @SuppressWarnings("GuardedBy") // Suppress warning for mSpyProfilingService lock.
    @Test
    public void testCheckAndEndSystemTriggeredTraceIfNoEligibleApps_NoQuota_Stopped()
            throws Exception {
        // Setup: Start a system triggered trace (mocking the process)
        mSpyProfilingService.mSystemTriggeredTraceProcess = mActiveTrace;
        doReturn(true).when(mActiveTrace).isAlive();

        // Setup triggers so it has something to check
        mSpyProfilingService.mAppTriggers.clear();
        ProfilingTriggerData triggerData =
                new ProfilingTriggerData(
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        ProfilingTrigger.TRIGGER_TYPE_ANR,
                        0 /* rateLimitingPeriodHours */);
        mSpyProfilingService.addTrigger(triggerData, false /* maybePersist */);

        // Stub hasQuota to return BLOCKED (quota ran out)
        doReturn(RateLimiter.RATE_LIMIT_RESULT_BLOCKED_PROCESS)
                .when(mRateLimiter)
                .hasQuota(
                        eq(FAKE_UID),
                        eq(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE),
                        eq(true),
                        any(),
                        anyBoolean());

        // Ensure debug package is null
        mSpyProfilingService.handleDebugPackageChangeLocked(null);

        // Create a TracingSession to pass to advanceTracingSession
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);

        // Stub startProfilingProcess to avoid running real perfetto command
        doReturn(mActiveTrace).when(mSpyProfilingService).startProfilingProcess(any(), anyString());

        // Call advanceTracingSession with APPROVED state
        mSpyProfilingService.advanceTracingSession(session, TracingState.APPROVED);

        // Verify that the trace was stopped (process destroyed and field set to null)
        verify(mActiveTrace, times(1)).destroyForcibly();
        assertWithMessage("mSpyProfilingService.mSystemTriggeredTraceProcess")
                .that(mSpyProfilingService.mSystemTriggeredTraceProcess)
                .isNull();

        // Verify that the expected state was logged.
        verify(
                () ->
                        ProfilingStatsLog.write(
                                eq(ProfilingStatsLog.PROFILING_BACKGROUND_TRACE_STATE),
                                eq(LoggingHelper.BACKGROUND_TRACE_STATE_STOPPED)));
    }

    @Test
    public void testIsTriggerRegistered_failSecurityException() {
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.isTriggerRegistered(
                                        FAKE_UID,
                                        APP_PACKAGE_NAME,
                                        ProfilingTrigger.TRIGGER_TYPE_ANOMALY));
        assertWithMessage("throwable").that(throwable).isNotNull();
        assertWithMessage("throwable.getMessage()")
                .that(throwable.getMessage())
                .isEqualTo(NOT_SYSTEM_CALLER_SECURITY_EXCEPTION);

        throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.isTriggerRegistered(
                                        FAKE_UID,
                                        APP_PACKAGE_NAME,
                                        ProfilingTrigger.TRIGGER_TYPE_APP_COMPAT));
        assertWithMessage("throwable").that(throwable).isNotNull();
        assertWithMessage("throwable.getMessage()")
                .that(throwable.getMessage())
                .isEqualTo(NOT_SYSTEM_CALLER_SECURITY_EXCEPTION);
    }

    @Test
    public void testRegisterAnomalyCallbacks_failSecurityException() {
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () -> mSpyProfilingService.registerAnomalyCallback(null));
        assertWithMessage("throwable").that(throwable).isNotNull();
        assertWithMessage("throwable.getMessage()")
                .that(throwable.getMessage())
                .isEqualTo(NOT_SYSTEM_CALLER_SECURITY_EXCEPTION);
    }

    @Test
    public void testSendAnomalyProfile_failSecurityException() {
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.sendAnomalyProfile(
                                        0L,
                                        0L,
                                        FAKE_UID,
                                        APP_PACKAGE_NAME,
                                        ProfilingTrigger.TRIGGER_TYPE_ANOMALY,
                                        null,
                                        "filename"));
        assertWithMessage("throwable").that(throwable).isNotNull();
        assertWithMessage("throwable.getMessage()")
                .that(throwable.getMessage())
                .isEqualTo(NOT_SYSTEM_CALLER_SECURITY_EXCEPTION);

        throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.sendAnomalyProfile(
                                        0L,
                                        0L,
                                        FAKE_UID,
                                        APP_PACKAGE_NAME,
                                        ProfilingTrigger.TRIGGER_TYPE_APP_COMPAT,
                                        null,
                                        "filename"));
        assertWithMessage("throwable").that(throwable).isNotNull();
        assertWithMessage("throwable.getMessage()")
                .that(throwable.getMessage())
                .isEqualTo(NOT_SYSTEM_CALLER_SECURITY_EXCEPTION);
    }

    /**
     * Test that sendAnomalyProfile correctly sets the profiling start time in the session and moves
     * the session to queue.
     */
    @Test
    public void testSendAnomalyProfile_setsStartTime() {
        doNothing().when(mSpyProfilingService).enforceSystemCaller();
        mSpyProfilingService.mPendingProfilingResultStore.clear();

        // Set up a TestLooperManager to control the handler thread.
        mLooperManager = setupTestLooper(mSpyProfilingService);

        String fileName = "some_file_name";

        // Call sendAnomalyProfile.
        mSpyProfilingService.sendAnomalyProfile(
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_ANOMALY,
                REQUEST_TAG,
                fileName);

        // Run the handler callbacks.
        executePendingMessages();

        // Verify that the session was added to the queue and has a non-zero start time.
        List<TracingSession> queuedSessions =
                mSpyProfilingService.mPendingProfilingResultStore.getCopy(FAKE_UID);
        assertWithMessage("queuedSessions").that(queuedSessions).isNotNull();
        assertWithMessage("queuedSessions").that(queuedSessions).hasSize(1);
        TracingSession session = queuedSessions.get(0);
        expect.withMessage("session.getProfilingStartTimeMs()")
                .that(session.getProfilingStartTimeMs())
                .isAtLeast(1L);
        expect.withMessage("session.getFileName()").that(session.getFileName()).isEqualTo(fileName);
    }

    @Test
    public void testSendAnomalyProfile_invalidFileName_throwsIllegalArgumentException() {
        doNothing().when(mSpyProfilingService).enforceSystemCaller();

        List<String> invalidFileNames =
                List.of(
                        "",
                        "../../../../data/system/packages.xml",
                        "../../../../data/system/packages.list",
                        "../test.perfetto-trace",
                        "foo/bar.perfetto-trace",
                        "/data/system/packages.xml",
                        "\\data\\system\\test",
                        "..",
                        ".");

        for (String invalidFileName : invalidFileNames) {
            Throwable throwable =
                    assertThrows(
                            IllegalArgumentException.class,
                            () ->
                                    mSpyProfilingService.sendAnomalyProfile(
                                            KEY_MOST_SIG_BITS,
                                            KEY_LEAST_SIG_BITS,
                                            FAKE_UID,
                                            APP_PACKAGE_NAME,
                                            ProfilingTrigger.TRIGGER_TYPE_ANOMALY,
                                            REQUEST_TAG,
                                            invalidFileName));
            assertWithMessage("throwable for " + invalidFileName).that(throwable).isNotNull();
        }
    }

    @Test
    public void testSendAnomalyProfile_nullFileName_throwsIllegalArgumentException() {
        doNothing().when(mSpyProfilingService).enforceSystemCaller();

        Throwable throwable =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                mSpyProfilingService.sendAnomalyProfile(
                                        KEY_MOST_SIG_BITS,
                                        KEY_LEAST_SIG_BITS,
                                        FAKE_UID,
                                        APP_PACKAGE_NAME,
                                        ProfilingTrigger.TRIGGER_TYPE_ANOMALY,
                                        REQUEST_TAG,
                                        null));
        assertWithMessage("throwable").that(throwable).isNotNull();
    }

    @Test
    public void testCollectAnomalyProfile_failSecurityException() {
        Throwable throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.collectAnomalyProfile(
                                        0L,
                                        0L,
                                        FAKE_UID,
                                        APP_PACKAGE_NAME,
                                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                                        ProfilingTrigger.TRIGGER_TYPE_ANOMALY,
                                        true,
                                        null,
                                        null));
        assertWithMessage("throwable").that(throwable).isNotNull();
        assertWithMessage("throwable.getMessage()")
                .that(throwable.getMessage())
                .isEqualTo(NOT_SYSTEM_CALLER_SECURITY_EXCEPTION);

        throwable =
                assertThrows(
                        SecurityException.class,
                        () ->
                                mSpyProfilingService.collectAnomalyProfile(
                                        0L,
                                        0L,
                                        FAKE_UID,
                                        APP_PACKAGE_NAME,
                                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                                        ProfilingTrigger.TRIGGER_TYPE_APP_COMPAT,
                                        true,
                                        null,
                                        null));
        assertWithMessage("throwable").that(throwable).isNotNull();
        assertWithMessage("throwable.getMessage()")
                .that(throwable.getMessage())
                .isEqualTo(NOT_SYSTEM_CALLER_SECURITY_EXCEPTION);
    }

    /**
     * Test that the binder_spam anomaly type is correctly logged with the corresponding
     * LoggingHelper anomaly tag and trigger type enum values.
     */
    @Test
    public void testBinderSpamAnomaly_correctlyTagged() {
        doNothing().when(mSpyProfilingService).enforceSystemCaller();

        mSpyProfilingService.mPendingProfilingResultStore.clear();
        mLooperManager = setupTestLooper(mSpyProfilingService);

        mSpyProfilingService.collectAnomalyProfile(
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                FAKE_UID,
                APP_PACKAGE_NAME,
                AnomalyProfilingManager.PROFILING_TYPE_SYSTEM_TRACE_ONGOING,
                ProfilingTrigger.TRIGGER_TYPE_ANOMALY,
                false,
                "binder_spam",
                null);

        executePendingMessages();

        verify(
                () ->
                        ProfilingStatsLog.write(
                                eq(android.os.profiling.ProfilingStatsLog.PROFILING_TRIGGER_SENT),
                                eq(FAKE_UID),
                                eq(9), // Mapping from LoggingHelper.java:trigger_types
                                anyInt(),
                                eq(LoggingHelper.PROFILING_TAG_ANOMALY_BINDER_SPAM)));
    }

    /**
     * Test that the memory limit anomaly trigger path executes correctly, calling the right rate
     * limiter and proceeding with the session.
     */
    @Test
    public void testMemoryLimiterAnomaly_execution() {
        // Register for anomaly trigger.
        mSpyProfilingService.addTrigger(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANOMALY, 0);

        // Call processTriggerInternal with anomaly trigger type and null tag.
        mSpyProfilingService.processTriggerInternal(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANOMALY, null, null);

        // Verify that the correct rate limiter was called.
        verify(mMemoryAnomalyRateLimiter, times(1)).isProfilingRequestAllowed(eq(FAKE_UID));
        verify(mRateLimiter, never())
                .isProfilingRequestAllowed(eq(FAKE_UID), anyInt(), anyBoolean(), any());

        // The rate limiter instance is created for the test so it should pass with not overrides,
        // verify that the session was approved for processing and that the tag was correctly set.
        ArgumentCaptor<TracingSession> sessionCaptor =
                ArgumentCaptor.forClass(TracingSession.class);
        verify(mSpyProfilingService, times(1))
                .advanceTracingSession(sessionCaptor.capture(), eq(TracingState.APPROVED));
        assertEquals("memory_limit", sessionCaptor.getValue().getTag());
    }

    /** Test that the memory limit anomaly rate limiter works as expected. */
    @Test
    public void testMemoryLimiterAnomalyRateLimiter() {
        // Override the defaults for predictable testing.
        overrideMemoryAnomalyRateLimiterDefaults(/* systemQuantity= */ 2, /* processQuantity= */ 1);

        // Check that the first request for a given uid passes.
        assertEquals(
                MemoryAnomalyRateLimiter.RATE_LIMIT_RESULT_ALLOWED,
                mMemoryAnomalyRateLimiter.isProfilingRequestAllowed(FAKE_UID));

        // Check that the second request for that same uid fails process rate limiting.
        assertEquals(
                MemoryAnomalyRateLimiter.RATE_LIMIT_RESULT_BLOCKED_PROCESS,
                mMemoryAnomalyRateLimiter.isProfilingRequestAllowed(FAKE_UID));

        // Check that the first request for another uid passes.
        assertEquals(
                MemoryAnomalyRateLimiter.RATE_LIMIT_RESULT_ALLOWED,
                mMemoryAnomalyRateLimiter.isProfilingRequestAllowed(FAKE_UID_2));

        // Check that the first request for a third uid fails system rate limiting.
        assertEquals(
                MemoryAnomalyRateLimiter.RATE_LIMIT_RESULT_BLOCKED_SYSTEM,
                mMemoryAnomalyRateLimiter.isProfilingRequestAllowed(FAKE_UID_3));

        // Test overriding again.
        overrideMemoryAnomalyRateLimiterDefaults(/* systemQuantity= */ 4, /* processQuantity= */ 2);

        // Second request for FAKE_UID should now pass. Note that the total system cost is now 3.
        assertEquals(
                MemoryAnomalyRateLimiter.RATE_LIMIT_RESULT_ALLOWED,
                mMemoryAnomalyRateLimiter.isProfilingRequestAllowed(FAKE_UID));

        // Third request for FAKE_UID should now fail. The system limit was set to 4 to ensure
        // it does not fail system rate limiting before hitting process rate limiting.
        assertEquals(
                MemoryAnomalyRateLimiter.RATE_LIMIT_RESULT_BLOCKED_PROCESS,
                mMemoryAnomalyRateLimiter.isProfilingRequestAllowed(FAKE_UID));
    }

    /** Test that the memory limit anomaly result is bundled with metadata. */
    @Test
    public void testMemoryLimiterAnomaly_bundling() throws Exception {
        // Create a session for memory limit anomaly.
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        "memory_limit",
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        ProfilingTrigger.TRIGGER_TYPE_ANOMALY);

        String fileName = "test_heap_dump.perfetto-java-heap-dump";
        // By manually setting the filename in the session and populating the file on disk,
        // we bypass the actual trace collection process and can skip directly to
        // the PROFILING_FINISHED processing logic.
        session.setFileName(fileName);
        session.setState(TracingState.PROFILING_STARTED);

        // Create the mock result file.
        File resultFile = new File(ProfilingService.sTempTracePath + fileName);
        resultFile.createNewFile();
        try (FileOutputStream fos = new FileOutputStream(resultFile)) {
            fos.write("dummy heap dump".getBytes());
        }

        // Add callback.
        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.mResultCallbacks.put(FAKE_UID, Arrays.asList(callback));

        // Advance session to PROFILING_FINISHED.
        mSpyProfilingService.advanceTracingSession(session, TracingState.PROFILING_FINISHED);

        // Verify that the file was bundled.
        String expectedZipName = fileName + PerfettoMetadata.ZIP_FILE_SUFFIX;
        assertEquals(expectedZipName, session.getFileName());

        File zipFile = new File(ProfilingService.sTempTracePath + expectedZipName);
        assertTrue("Zip file should exist", zipFile.exists());

        // Verify ZIP contents.
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(zipFile)) {
            assertNotNull(zip.getEntry(fileName));
            java.util.zip.ZipEntry metadataEntry =
                    zip.getEntry(PerfettoMetadata.METADATA_FILE_NAME);
            assertNotNull(metadataEntry);

            // Verify metadata file contents.
            try (InputStream is = zip.getInputStream(metadataEntry)) {
                String metadataString = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                JSONObject root = new JSONObject(metadataString);
                JSONObject metadata = root.getJSONObject(PerfettoMetadata.ROOT_KEY);
                JSONArray regions = metadata.getJSONArray(PerfettoMetadata.REGIONS_OF_INTEREST_KEY);
                assertEquals(1, regions.length());

                JSONObject region = regions.getJSONObject(0);
                JSONObject targetFocus = region.getJSONObject(PerfettoMetadata.TARGET_FOCUS_KEY);
                expect.withMessage("FAKE_UID")
                        .that(FAKE_UID)
                        .isEqualTo(targetFocus.getInt(PerfettoMetadata.UID_KEY));
                expect.withMessage("APP_PACKAGE_NAME")
                        .that(APP_PACKAGE_NAME)
                        .isEqualTo(targetFocus.getString(PerfettoMetadata.PACKAGE_NAME_KEY));
                expect.withMessage("\"memory_limit\"")
                        .that("memory_limit")
                        .isEqualTo(region.getString(PerfettoMetadata.HIGHLIGHT_REASON_KEY));
                assertNotNull(region.getJSONObject(PerfettoMetadata.ANOMALY_DETAILS_KEY));
            }
        }

        // Verify original file was deleted.
        assertFalse("Original file should be deleted", resultFile.exists());
    }

    @Test
    public void testTracingStateOf_invalidValues() {
        expect.withMessage("State 0").that(TracingState.of(0)).isNull();
        expect.withMessage("State -1").that(TracingState.of(-1)).isNull();
        expect.withMessage("State OOB")
                .that(TracingState.of(TracingState.values().length + 1))
                .isNull();
    }

    /**
     * Test that cleanupTemporaryDirectoryLocked respects mKeepResultInTempDir when cleaning up
     * temporary files.
     */
    @SuppressWarnings("GuardedBy") // Suppress warning for mSpyProfilingService lock.
    @Test
    public void testCleanupTemporaryDirectory_keepResultInTempDir() throws Exception {
        // Setup a temporary directory and file
        File directory = mTemporaryFolder.newFolder("testing_namespace");
        File file = new File(directory, "test_file.txt");
        expect.withMessage("File creation").that(file.createNewFile()).isTrue();
        expect.withMessage("File existence").that(file.exists()).isTrue();

        // Enable keeping results in temp dir directly
        mSpyProfilingService.mKeepResultInTempDir = true;

        // Now call cleanup, file should NOT be deleted because mKeepResultInTempDir is true
        mSpyProfilingService.cleanupTemporaryDirectoryLocked(directory.getPath());
        expect.withMessage("File should be retained").that(file.exists()).isTrue();

        // Disable keeping results in temp dir directly
        mSpyProfilingService.mKeepResultInTempDir = false;

        // Now call cleanup, file SHOULD be deleted
        mSpyProfilingService.cleanupTemporaryDirectoryLocked(directory.getPath());
        expect.withMessage("File should be deleted").that(file.exists()).isFalse();
    }

    @Test
    public void testAddAllProfilingTriggers_Success() {
        mSpyProfilingService.addAllProfilingTriggers(APP_PACKAGE_NAME);
        expect.withMessage("Triggers should be registered")
                .that(getTriggerCount(APP_PACKAGE_NAME, Binder.getCallingUid()))
                .isGreaterThan(0);
        expect.withMessage("TRIGGER_ALL should be present")
                .that(
                        getTrigger(
                                APP_PACKAGE_NAME,
                                Binder.getCallingUid(),
                                ProfilingTriggerData.TRIGGER_ALL))
                .isNotNull();
    }

    @Test
    public void testRemoveProfilingTriggers_Success() {
        // First add some triggers
        mSpyProfilingService.addAllProfilingTriggers(APP_PACKAGE_NAME);
        // Remove it
        mSpyProfilingService.removeProfilingTriggers(
                new int[] {ProfilingTriggerData.TRIGGER_ALL}, APP_PACKAGE_NAME);
        expect.withMessage("Triggers should be removed")
                .that(getTriggerCount(APP_PACKAGE_NAME, Binder.getCallingUid()))
                .isEqualTo(0);
    }

    @Test
    public void testClearProfilingTriggers_Success() {
        mSpyProfilingService.addAllProfilingTriggers(APP_PACKAGE_NAME);
        mSpyProfilingService.clearProfilingTriggers(APP_PACKAGE_NAME);
        expect.withMessage("Triggers should be cleared")
                .that(getTriggerCount(APP_PACKAGE_NAME, Binder.getCallingUid()))
                .isEqualTo(0);
    }

    @Test
    public void testIsTriggerRegistered_Success() {
        doNothing().when(mSpyProfilingService).enforceSystemCaller();
        // Add a trigger first
        mSpyProfilingService.addTrigger(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANR, 0);
        expect.withMessage("Trigger should be registered")
                .that(
                        mSpyProfilingService.isTriggerRegistered(
                                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANR))
                .isTrue();
        expect.withMessage("Different trigger should not be registered")
                .that(
                        mSpyProfilingService.isTriggerRegistered(
                                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_OOM))
                .isFalse();
    }

    @Test
    public void testAnomalyDetectorCallbackIntegration_NoRedaction() throws Exception {
        doNothing().when(mSpyProfilingService).enforceSystemCaller();

        IProfilingAnomalyCallback mockCallback = mock(IProfilingAnomalyCallback.class);
        IBinder mockBinder = mock(IBinder.class);
        doReturn(mockBinder).when(mockCallback).asBinder();
        doReturn(true).when(mockBinder).isBinderAlive();

        mSpyProfilingService.registerAnomalyCallback(mockCallback);

        // JAVA_HEAP_DUMP does not need redaction
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        "anomaly_tag",
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        ProfilingTrigger.TRIGGER_TYPE_ANOMALY);
        session.setReturnToAnomalyDetectorOnly(true);
        session.setFileName("test.perfetto-java-heap-dump");

        // Advance to PROFILING_FINISHED
        mSpyProfilingService.advanceTracingSession(session, TracingState.PROFILING_FINISHED);

        // Verify callback was called
        verify(mockCallback)
                .sendResult(
                        anyString(), // resultFile path
                        eq(KEY_MOST_SIG_BITS),
                        eq(KEY_LEAST_SIG_BITS),
                        eq(FAKE_UID),
                        eq(ProfilingResult.ERROR_NONE),
                        eq("anomaly_tag"),
                        eq(ProfilingTrigger.TRIGGER_TYPE_ANOMALY));
    }

    @Test
    public void testAnomalyDetectorCallbackIntegration_RedactionRequired() throws Exception {
        doNothing().when(mSpyProfilingService).enforceSystemCaller();

        IProfilingAnomalyCallback mockCallback = mock(IProfilingAnomalyCallback.class);
        IBinder mockBinder = mock(IBinder.class);
        doReturn(mockBinder).when(mockCallback).asBinder();
        doReturn(true).when(mockBinder).isBinderAlive();

        mSpyProfilingService.registerAnomalyCallback(mockCallback);

        // SYSTEM_TRACE needs redaction
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        "anomaly_tag",
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        ProfilingTrigger.TRIGGER_TYPE_ANOMALY);
        session.setReturnToAnomalyDetectorOnly(true);
        session.setFileName("test.perfetto-trace-unredacted");
        session.setRedactedFileName(
                "test.perfetto-trace"); // It will use redacted file name if redaction finished

        // Advance to REDACTED
        mSpyProfilingService.advanceTracingSession(session, TracingState.REDACTED);

        // Verify callback was called
        verify(mockCallback)
                .sendResult(
                        anyString(), // resultFile path
                        eq(KEY_MOST_SIG_BITS),
                        eq(KEY_LEAST_SIG_BITS),
                        eq(FAKE_UID),
                        eq(ProfilingResult.ERROR_NONE),
                        eq("anomaly_tag"),
                        eq(ProfilingTrigger.TRIGGER_TYPE_ANOMALY));
    }

    @Test
    public void testAdvanceTracingSession_Approved_SystemTrace() throws Exception {
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        "tag",
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        ProfilingTrigger.TRIGGER_TYPE_ANOMALY);

        // Stub startProfilingProcess to avoid real work
        doReturn(mActiveTrace).when(mSpyProfilingService).startProfilingProcess(any(), anyString());

        mSpyProfilingService.advanceTracingSession(session, TracingState.APPROVED);

        // Verify redacted file name was set
        expect.withMessage("Redacted file name should be set")
                .that(session.getRedactedFileName())
                .isNotNull();
        expect.withMessage("Redacted file name should end with expected suffix")
                .that(session.getRedactedFileName().endsWith(".perfetto-trace"))
                .isTrue();

        // Verify file name was set
        expect.withMessage("File name should be set").that(session.getFileName()).isNotNull();
        expect.withMessage("File name should end with expected suffix")
                .that(session.getFileName().endsWith(".perfetto-trace-unredacted"))
                .isTrue();
    }

    @Test
    public void testReceiveFileDescriptor_CopyFails_CallsDeleteBadCopiedFile() throws Exception {
        int uid = Binder.getCallingUid();

        // Create a session
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        new Bundle(),
                        uid,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);

        String fileName = "test_copy_fail.perfetto-java-heap-dump";
        session.setFileName(fileName);

        List<TracingSession> queued = new ArrayList<>();
        queued.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(uid, queued);

        // Create the file in temp dir so we pass the existence check
        File tempFile = new File(ProfilingService.sTempTracePath + fileName);
        expect.withMessage("Temp file should be created").that(tempFile.createNewFile()).isTrue();
        FileOutputStream fos = new FileOutputStream(tempFile);
        fos.write("some data".getBytes());
        fos.close();

        // Add a mock callback to verify deleteFile
        IProfilingResultCallback mockCallback = mock(IProfilingResultCallback.class);
        IBinder mockBinder = mock(IBinder.class);
        doReturn(mockBinder).when(mockCallback).asBinder();
        doReturn(true).when(mockBinder).isBinderAlive();
        mSpyProfilingService.mResultCallbacks.put(uid, Arrays.asList(mockCallback));

        // Create a broken pipe PFD
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        ParcelFileDescriptor readEnd = pipe[0];
        ParcelFileDescriptor writeEnd = pipe[1];
        readEnd.close(); // Close read end to cause write failure in FileUtils.copy

        // Call receiveFileDescriptor with writeEnd
        mSpyProfilingService.receiveFileDescriptor(writeEnd, KEY_MOST_SIG_BITS, KEY_LEAST_SIG_BITS);

        // Verify deleteFile was called on callback
        verify(mockCallback).deleteFile(eq(ProfilingManager.OUTPUT_FILE_RELATIVE_PATH + fileName));

        // Cleanup
        writeEnd.close();
        tempFile.delete();
    }

    private File createAndConfirmFileExists(File directory, String fileName) throws Exception {
        File file = new File(directory, fileName);
        file.createNewFile();
        FileOutputStream fileOutputStream = new FileOutputStream(file);
        fileOutputStream.write("some stub text".getBytes());
        fileOutputStream.close();
        confirmNonEmptyFileExists(file);
        return file;
    }

    private void confirmNonEmptyFileExists(File file) {
        assertTrue(file.exists());
        assertTrue(file.length() > 0L);
    }

    private void overrideRateLimiterDefaults() throws Exception {
        // Update DeviceConfig defaults to general high enough limits, cost of 1, and persist
        // frequency 0.
        overrideRateLimiterDefaults(
                DEFAULT_LIMIT_SYSTEM_SHORT_WINDOW,
                DEFAULT_LIMIT_PROCESS_SHORT_WINDOW,
                DEFAULT_LIMIT_SYSTEM_MEDIUM_WINDOW,
                DEFAULT_LIMIT_PROCESS_MEDIUM_WINDOW,
                DEFAULT_LIMIT_SYSTEM_LONG_WINDOW,
                DEFAULT_LIMIT_PROCESS_LONG_WINDOW,
                DEFAULT_PROFILING_RUN_COST,
                DEFAULT_PROFILING_RUN_COST,
                DEFAULT_PROFILING_RUN_COST,
                DEFAULT_PROFILING_RUN_COST,
                DEFAULT_PROFILING_RUN_COST,
                DEFAULT_PERSIST_TO_DISK_FREQUENCY);
    }

    private void overrideRateLimiterDefaults(
            int systemShort,
            int processShort,
            int systemMedium,
            int processMedium,
            int systemLong,
            int processLong,
            int costHeapDump,
            int costHeapProfile,
            int costStackSampling,
            int costSystemTrace,
            int costSystemTriggeredSystemProfiling,
            int persistToDiskFrequency) {
        getRateLimiterPastRunsShort().maybeUpdateMaxCosts(systemShort, processShort);
        getRateLimiterPastRunsMedium().maybeUpdateMaxCosts(systemMedium, processMedium);
        getRateLimiterPastRunsLong().maybeUpdateMaxCosts(systemLong, processLong);
        mRateLimiter.mCostJavaHeapDump = costHeapDump;
        mRateLimiter.mCostHeapProfile = costHeapProfile;
        mRateLimiter.mCostStackSampling = costStackSampling;
        mRateLimiter.mCostSystemTrace = costSystemTrace;
        mRateLimiter.mCostSystemTriggeredSystemTrace = costSystemTriggeredSystemProfiling;
        mRateLimiter.mPersistToDiskFrequency = persistToDiskFrequency;
    }

    private void overrideMemoryAnomalyRateLimiterDefaults(int systemQuantity, int processQuantity) {
        mMemoryAnomalyRateLimiter.setMaxCosts(systemQuantity, processQuantity);
    }

    private void confirmRateLimiterEntriesEqual(
            RateLimiterBase.CollectionEntry[] collectionOne,
            RateLimiterBase.CollectionEntry[] collectionTwo) {
        assertEquals(collectionOne.length, collectionTwo.length);
        for (int i = 0; i < collectionOne.length; i++) {
            expect.withMessage("collectionOne[i].mUid")
                    .that(collectionOne[i].mUid)
                    .isEqualTo(collectionTwo[i].mUid);
            expect.withMessage("collectionOne[i].mCost")
                    .that(collectionOne[i].mCost)
                    .isEqualTo(collectionTwo[i].mCost);
            expect.withMessage("collectionOne[i].mTimestamp")
                    .that(collectionOne[i].mTimestamp)
                    .isEqualTo(collectionTwo[i].mTimestamp);
        }
    }

    // LINT.IfChange(equals)
    private void confirmTracingSessionsEqual(TracingSession s1, TracingSession s2) {
        expect.withMessage("s1.getProfilingType()")
                .that(s1.getProfilingType())
                .isEqualTo(s2.getProfilingType());
        expect.withMessage("s1.getUid()").that(s1.getUid()).isEqualTo(s2.getUid());
        expect.withMessage("s1.getPackageName()")
                .that(s1.getPackageName())
                .isEqualTo(s2.getPackageName());
        expect.withMessage("s1.getTag()").that(s1.getTag()).isEqualTo(s2.getTag());
        expect.withMessage("s1.getKeyMostSigBits()")
                .that(s1.getKeyMostSigBits())
                .isEqualTo(s2.getKeyMostSigBits());
        expect.withMessage("s1.getKeyLeastSigBits()")
                .that(s1.getKeyLeastSigBits())
                .isEqualTo(s2.getKeyLeastSigBits());
        expect.withMessage("s1.getFileName()").that(s1.getFileName()).isEqualTo(s2.getFileName());
        expect.withMessage("s1.getRedactedFileName()")
                .that(s1.getRedactedFileName())
                .isEqualTo(s2.getRedactedFileName());
        expect.withMessage("s1.getState().getValue()")
                .that(s1.getState().getValue())
                .isEqualTo(s2.getState().getValue());
        expect.withMessage("s1.getRetryCount()")
                .that(s1.getRetryCount())
                .isEqualTo(s2.getRetryCount());
        expect.withMessage("s1.getErrorMessage()")
                .that(s1.getErrorMessage())
                .isEqualTo(s2.getErrorMessage());
        expect.withMessage("s1.getErrorStatus()")
                .that(s1.getErrorStatus())
                .isEqualTo(s2.getErrorStatus());
        expect.withMessage("s1.getTriggerType()")
                .that(s1.getTriggerType())
                .isEqualTo(s2.getTriggerType());
        expect.withMessage("s1.getProfilingStartTimeMs()")
                .that(s1.getProfilingStartTimeMs())
                .isEqualTo(s2.getProfilingStartTimeMs());
        expect.withMessage("s1.getProfilingRequestTimeMs()")
                .that(s1.getProfilingRequestTimeMs())
                .isEqualTo(s2.getProfilingRequestTimeMs());
    }

    // LINT.ThenChange(/service/proto/android/os/queue.proto:proto)

    // LINT.IfChange(trigger_equals)
    private void confirmProfilingTriggerEquals(
            ProfilingTriggerData t1,
            int uid,
            String packageName,
            int triggerType,
            int rateLimitingPeriodHours) {
        confirmProfilingTriggerEquals(
                t1,
                new ProfilingTriggerData(uid, packageName, triggerType, rateLimitingPeriodHours));
    }

    private void confirmProfilingTriggerEquals(ProfilingTriggerData t1, ProfilingTriggerData t2) {
        expect.withMessage("t1.getUid()").that(t1.getUid()).isEqualTo(t2.getUid());
        expect.withMessage("t1.getPackageName()")
                .that(t1.getPackageName())
                .isEqualTo(t2.getPackageName());
        expect.withMessage("t1.getTriggerType()")
                .that(t1.getTriggerType())
                .isEqualTo(t2.getTriggerType());
        expect.withMessage("t1.getRateLimitingPeriodHours()")
                .that(t1.getRateLimitingPeriodHours())
                .isEqualTo(t2.getRateLimitingPeriodHours());
        expect.withMessage("t1.getLastTriggeredTimeMs()")
                .that(t1.getLastTriggeredTimeMs())
                .isEqualTo(t2.getLastTriggeredTimeMs());
    }

    // LINT.ThenChange(/service/proto/android/os/trigger.proto:proto)

    /** Confirm that all fields returned by callback match expectation. */
    private void confirmResultCallback(
            ProfilingResultCallback callback,
            String resultFile,
            long keyMostSigBits,
            long keyLeastSigBits,
            int status,
            String tag,
            boolean errorExpected) {
        expect.withMessage("callback.mResultFile").that(callback.mResultFile).isEqualTo(resultFile);
        expect.withMessage("callback.mKeyMostSigBits")
                .that(callback.mKeyMostSigBits)
                .isEqualTo(keyMostSigBits);
        expect.withMessage("callback.mKeyLeastSigBits")
                .that(callback.mKeyLeastSigBits)
                .isEqualTo(keyLeastSigBits);
        expect.withMessage("callback.mStatus").that(callback.mStatus).isEqualTo(status);
        expect.withMessage("callback.mTag").that(callback.mTag).isEqualTo(tag);

        if (errorExpected) {
            expect.withMessage("callback.mError").that(callback.mError).isNotNull();
        } else {
            expect.withMessage("callback.mError").that(callback.mError).isNull();
        }
    }

    /**
     * Update the provided device config value and wait for up to 2 seconds, checking every 100ms,
     * for the value change to take effect.
     */
    private void updateDeviceConfigAndWaitForChange(String namespace, String config, int newValue)
            throws Exception {
        overrideDeviceConfig(namespace, config, newValue);
        for (int i = 0; i < 20; i++) {
            sleep(100);
            String s = getDeviceConfig(namespace, config);
            try {
                int val = Integer.parseInt(s.trim());
                if (val == newValue) {
                    return;
                }
            } catch (NumberFormatException e) {
                // Ignore and continue.
            }
        }
        fail("DeviceConfig value never updated to match expected value.");
    }

    /** Generate the error message for package name does not belong to calling UID. */
    private String getErrorMessageForPackageDoesNotMatchUid() {
        return "Package name "
                + NOT_THIS_APP_PACKAGE_NAME
                + " not associated with calling uid: "
                + Binder.getCallingUid();
    }

    private boolean isSELinuxEnforced() throws Exception {
        return SystemUtil.runShellCommand(mInstrumentation, "getenforce")
                .trim()
                .equals("Enforcing");
    }

    /**
     * Sets up the TestLooperManager and forces the service to use the Main Looper for its Handler.
     * This allows the test to pause and execute Runnable deterministically.
     *
     * @param spyProfilingService The Mockito spy of the ProfilingService.
     * @return The TestLooperManager controlling the execution.
     */
    private TestLooperManager setupTestLooper(ProfilingService spyProfilingService) {
        Looper mainLooper = Looper.getMainLooper();
        Handler testHandler = new Handler(mainLooper);
        doReturn(testHandler).when(spyProfilingService).getHandler();

        return mInstrumentation.acquireLooperManager(mainLooper);
    }

    /** Drains the TestLooperManager queue, executing all pending Runnables immediately. */
    private void executePendingMessages() {
        for (Message msg = mLooperManager.poll(); msg != null && msg.getTarget() != null; ) {
            mLooperManager.execute(msg);
            mLooperManager.recycle(msg);
        }
    }

    /**
     * Test that notifyResultDelivered advances the state from COPIED_FILE to NOTIFIED_REQUESTER.
     */
    @Test
    public void testNotifyResultDelivered_CopiedFile_AdvancesState() {
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.COPIED_FILE);

        int uid = Binder.getCallingUid();
        List<TracingSession> sessions = new ArrayList<>();
        sessions.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(uid, sessions);

        mSpyProfilingService.notifyResultDelivered(KEY_MOST_SIG_BITS, KEY_LEAST_SIG_BITS);

        // Verify state advanced
        verify(mSpyProfilingService)
                .advanceTracingSession(session, TracingState.NOTIFIED_REQUESTER);
    }

    /**
     * Test that notifyResultDelivered advances the state from ERROR_OCCURRED to NOTIFIED_REQUESTER.
     */
    @Test
    public void testNotifyResultDelivered_ErrorOccurred_AdvancesState() {
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.ERROR_OCCURRED);

        int uid = Binder.getCallingUid();
        List<TracingSession> sessions = new ArrayList<>();
        sessions.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(uid, sessions);

        mSpyProfilingService.notifyResultDelivered(KEY_MOST_SIG_BITS, KEY_LEAST_SIG_BITS);

        // Verify state advanced
        verify(mSpyProfilingService)
                .advanceTracingSession(session, TracingState.NOTIFIED_REQUESTER);
    }

    /** Test that notifyResultDelivered does NOT advance the state if not in correct state. */
    @Test
    public void testNotifyResultDelivered_WrongState_DoesNotAdvance() {
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        new Bundle(),
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        session.setState(TracingState.REQUESTED);

        int uid = Binder.getCallingUid();
        List<TracingSession> sessions = new ArrayList<>();
        sessions.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(uid, sessions);

        mSpyProfilingService.notifyResultDelivered(KEY_MOST_SIG_BITS, KEY_LEAST_SIG_BITS);

        // Verify state did NOT advance
        verify(mSpyProfilingService, never()).advanceTracingSession(any(), any());
    }

    @Test
    public void testProcessTrigger_GeneratesKey() {
        // Setup rate limiter to allow.
        doReturn(RateLimiter.RATE_LIMIT_RESULT_ALLOWED)
                .when(mRateLimiter)
                .isProfilingRequestAllowed(anyInt(), anyInt(), anyBoolean(), any());

        // Mock startProfilingProcess to succeed.
        doReturn(12345)
                .when(mSpyProfilingService)
                .getRunningPidForPackageAndUid(anyInt(), anyString());
        doReturn(mActiveTrace).when(mSpyProfilingService).startProfilingProcess(any(), anyString());
        doReturn(true).when(mActiveTrace).isAlive();

        mSpyProfilingService.addTrigger(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_OOM, 0);

        mSpyProfilingService.processTriggerInternal(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_OOM, null, null);

        // Verify session in active sessions.
        assertWithMessage("mSpyProfilingService.mActiveTracingSessions.size()")
                .that(mSpyProfilingService.mActiveTracingSessions.size())
                .isEqualTo(1);
        TracingSession session = mSpyProfilingService.mActiveTracingSessions.valueAt(0);

        // Verify key is not 0L.
        expect.withMessage("session.getKeyMostSigBits()")
                .that(session.getKeyMostSigBits())
                .isNotEqualTo(0L);
        expect.withMessage("session.getKeyLeastSigBits()")
                .that(session.getKeyLeastSigBits())
                .isNotEqualTo(0L);
        expect.withMessage("session.getTargetPid()").that(session.getTargetPid()).isEqualTo(12345);
    }

    @Test
    public void testPackageFullyRemovedBroadcast_cleansUpResultsAndTriggers() throws Exception {
        ArgumentCaptor<BroadcastReceiver> receiverCaptor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        ArgumentCaptor<IntentFilter> filterCaptor = ArgumentCaptor.forClass(IntentFilter.class);
        verify(mContext, times(2))
                .registerReceiver(receiverCaptor.capture(), filterCaptor.capture(), any(), any());

        List<IntentFilter> filters = filterCaptor.getAllValues();
        List<BroadcastReceiver> receivers = receiverCaptor.getAllValues();

        BroadcastReceiver receiver = null;
        for (int i = 0; i < filters.size(); i++) {
            if (filters.get(i).hasAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)) {
                receiver = receivers.get(i);
                break;
            }
        }
        assertNotNull(receiver);

        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        List<TracingSession> queued = new ArrayList<>();
        queued.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, queued);

        mSpyProfilingService.mAppTriggers.addTrigger(
                new ProfilingTriggerData(FAKE_UID, APP_PACKAGE_NAME, 1, 0));

        assertWithMessage(
                        "Before broadcast:"
                            + " mSpyProfilingService.mPendingProfilingResultStore.size()")
                .that(mSpyProfilingService.mPendingProfilingResultStore.size())
                .isEqualTo(1);

        Intent intent = new Intent(Intent.ACTION_PACKAGE_FULLY_REMOVED);
        intent.setData(android.net.Uri.parse("package:" + APP_PACKAGE_NAME));
        intent.putExtra(Intent.EXTRA_UID, FAKE_UID);
        receiver.onReceive(mContext, intent);

        expect.withMessage("mSpyProfilingService.mPendingProfilingResultStore.size()")
                .that(mSpyProfilingService.mPendingProfilingResultStore.size())
                .isEqualTo(0);
        expect.withMessage("getTriggerCount(APP_PACKAGE_NAME," + " FAKE_UID)")
                .that(getTriggerCount(APP_PACKAGE_NAME, FAKE_UID))
                .isEqualTo(0);
    }

    @Test
    public void testReceiveFileDescriptor_packageMismatch_dropsSession() throws Exception {
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        Binder.getCallingUid(),
                        NOT_THIS_APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        List<TracingSession> queued = new ArrayList<>();
        queued.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(
                Binder.getCallingUid(), queued);

        mSpyProfilingService.receiveFileDescriptor(null, KEY_MOST_SIG_BITS, KEY_LEAST_SIG_BITS);

        List<TracingSession> remaining =
                mSpyProfilingService.mPendingProfilingResultStore.getCopy(Binder.getCallingUid());
        assertWithMessage("remaining").that(remaining).isNull();
    }

    @Test
    public void testHandleQueuedResults_packageMismatch_dropsSession() throws Exception {
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        Binder.getCallingUid(),
                        NOT_THIS_APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        List<TracingSession> queued = new ArrayList<>();
        queued.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(
                Binder.getCallingUid(), queued);

        mSpyProfilingService.handlePendingResults(Binder.getCallingUid());

        List<TracingSession> remaining =
                mSpyProfilingService.mPendingProfilingResultStore.getCopy(Binder.getCallingUid());
        assertWithMessage("remaining").that(remaining).isNull();
    }

    /**
     * Test that when an application's binder dies, its registered callbacks are removed and all
     * active profiling sessions for that UID are stopped.
     */
    @Test
    public void testBinderDeath_cleansUpCallbacksAndStopsProfiling() throws Exception {
        int uid = Binder.getCallingUid();
        IProfilingResultCallback mockCallback = mock(IProfilingResultCallback.class);
        IBinder mockBinder = mock(IBinder.class);

        doReturn(mockBinder).when(mockCallback).asBinder();

        // Register the callback which should link a death recipient to the binder
        mSpyProfilingService.mResultCallbacks.clear();
        mSpyProfilingService.registerResultsCallback(true, mockCallback);

        // Capture the registered DeathRecipient
        ArgumentCaptor<IBinder.DeathRecipient> deathRecipientCaptor =
                ArgumentCaptor.forClass(IBinder.DeathRecipient.class);
        verify(mockBinder).linkToDeath(deathRecipientCaptor.capture(), eq(0));

        IBinder.DeathRecipient deathRecipient = deathRecipientCaptor.getValue();
        assertWithMessage("Death recipient should not be null").that(deathRecipient).isNotNull();

        // Confirm callback is registered initially
        assertWithMessage("Initial callback count should be 1")
                .that(mSpyProfilingService.mResultCallbacks.get(uid).size())
                .isEqualTo(1);

        // Add an active session for the UID to verify stopProfiling is called
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        uid,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        mSpyProfilingService.mActiveTracingSessions.put(session.getKey(), session);

        // Simulate binder death
        deathRecipient.binderDied(mockBinder);

        // Verify callbacks are removed for the UID
        assertWithMessage("Callbacks should be removed for the UID after binder death")
                .that(mSpyProfilingService.mResultCallbacks.get(uid))
                .isNull();

        // Verify that profiling is stopped for the UID with the correct reason
        verify(mSpyProfilingService)
                .stopProfiling(eq(session), eq(LoggingHelper.PROFILING_STOPPED_REASON_APP_DIED));
    }

    private RateLimiterBase.EntryGroupWrapper getRateLimiterPastRunsShort() {
        return mRateLimiter.mPastRuns.get(0);
    }

    private RateLimiterBase.EntryGroupWrapper getRateLimiterPastRunsMedium() {
        return mRateLimiter.mPastRuns.get(1);
    }

    private RateLimiterBase.EntryGroupWrapper getRateLimiterPastRunsLong() {
        return mRateLimiter.mPastRuns.get(2);
    }

    public class ProfilingResultCallback extends IProfilingResultCallback.Stub {
        boolean mResultSent = false;
        boolean mFileRequested = false;
        public String mResultFile;
        public long mKeyMostSigBits;
        public long mKeyLeastSigBits;
        public int mStatus;
        public String mTag;
        public String mError;
        public int mTriggerType;

        @Override
        public void sendResult(
                String resultFile,
                long keyMostSigBits,
                long keyLeastSigBits,
                int status,
                String tag,
                String error,
                int triggerType) {
            mResultSent = true;
            mResultFile = resultFile;
            mKeyMostSigBits = keyMostSigBits;
            mKeyLeastSigBits = keyLeastSigBits;
            mStatus = status;
            mTag = tag;
            mError = error;
            mTriggerType = triggerType;

            mSpyProfilingService.notifyResultDelivered(keyMostSigBits, keyLeastSigBits);
        }

        @Override
        public void generateFile(
                String filePathAbsolute,
                String fileName,
                long keyMostSigBits,
                long keyLeastSigBits) {
            mFileRequested = true;

            // To properly mock the flow for copy, pass null back to service via
            // receiveFileDescriptor. This will then fail at the copy step and the test will receive
            // a callback. In actual use and end-to-end testing via {@link ProfilingFrameworkTests},
            // this would be done by creating a real file in {@link ProfilingManager}. If we simply
            // ignored this call then the test flow would not progress past the beginning of copy
            // attempt.
            mSpyProfilingService.receiveFileDescriptor(null, keyMostSigBits, keyLeastSigBits);
        }

        @Override
        public void deleteFile(String filePathAndName) {
            // Ignore
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_PROFILING_26Q4)
    public void testDumpsys_flagEnabled() throws Exception {
        // Mock permission check on context to return GRANTED
        doReturn(PackageManager.PERMISSION_GRANTED)
                .when(mContext)
                .checkCallingOrSelfPermission(android.Manifest.permission.DUMP);

        // Add some dummy events to buffers to verify they print
        mSpyProfilingService.mTriggersReceivedBuffer.add(
                new android.os.profiling.DumpsysEvents.TriggerEvent(
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        ProfilingTrigger.TRIGGER_TYPE_ANR,
                        "APPROVED",
                        "Passed rate limiting"));

        mSpyProfilingService.mProfilingRequestsBuffer.add(
                new android.os.profiling.DumpsysEvents.RequestEvent(
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        "SUCCESS",
                        "Completed successfully"));

        java.io.StringWriter sw = new java.io.StringWriter();
        java.io.PrintWriter pw = new java.io.PrintWriter(sw);
        mSpyProfilingService.dump(null, pw, new String[0]);
        pw.flush();

        String output = sw.toString();

        assertWithMessage("dumpsys output")
                .that(output)
                .contains("PROFILING SERVICE (dumpsys profiling_service)");
        assertWithMessage("dumpsys output").that(output).contains("SERVICE CONFIGURATION & STATUS");
        assertWithMessage("dumpsys output")
                .that(output)
                .contains("RECENT TRIGGER EVENTS & DECISIONS");
        assertWithMessage("dumpsys output").that(output).contains("ANR");
        assertWithMessage("dumpsys output").that(output).contains("APPROVED");
        assertWithMessage("dumpsys output")
                .that(output)
                .contains("RECENT PROFILING REQUESTS & RESULTS");
        assertWithMessage("dumpsys output").that(output).contains("JAVA_HEAP_DUMP");
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_PROFILING_26Q4)
    public void testDumpsys_flagDisabled() throws Exception {
        // Mock permission check on context to return GRANTED
        doReturn(PackageManager.PERMISSION_GRANTED)
                .when(mContext)
                .checkCallingOrSelfPermission(android.Manifest.permission.DUMP);

        java.io.StringWriter sw = new java.io.StringWriter();
        java.io.PrintWriter pw = new java.io.PrintWriter(sw);
        mSpyProfilingService.dump(null, pw, new String[0]);
        pw.flush();

        String output = sw.toString();

        assertWithMessage("dumpsys output")
                .that(output)
                .contains("Profiling service diagnostics are disabled");
        assertWithMessage("dumpsys output")
                .that(output)
                .doesNotContain("PROFILING SERVICE (dumpsys profiling_service)");
    }

    @Test
    public void testShutdownPersistsData() throws Exception {
        // Populate fake queue data
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        List<TracingSession> sessions = new ArrayList<>();
        sessions.add(session);
        mSpyProfilingService.mPendingProfilingResultStore.addSessions(FAKE_UID, sessions);

        // Populate fake trigger data
        ProfilingTriggerData trigger =
                new ProfilingTriggerData(
                        FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANR, 0);
        mSpyProfilingService.mAppTriggers.addTrigger(trigger);

        File queueFile = mSpyProfilingService.mPersistResultsFile;
        File triggersFile = mSpyProfilingService.mPersistAppTriggersFile;

        queueFile.delete();
        triggersFile.delete();

        assertFalse(queueFile.exists());
        assertFalse(triggersFile.exists());

        // Capture the receiver
        ArgumentCaptor<BroadcastReceiver> receiverCaptor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        ArgumentCaptor<IntentFilter> filterCaptor = ArgumentCaptor.forClass(IntentFilter.class);
        verify(mContext, times(2))
                .registerReceiver(receiverCaptor.capture(), filterCaptor.capture(), any(), any());

        List<IntentFilter> filters = filterCaptor.getAllValues();
        List<BroadcastReceiver> receivers = receiverCaptor.getAllValues();

        BroadcastReceiver shutdownReceiver = null;
        for (int i = 0; i < filters.size(); i++) {
            if (filters.get(i).hasAction(Intent.ACTION_SHUTDOWN)) {
                shutdownReceiver = receivers.get(i);
                break;
            }
        }
        assertNotNull(shutdownReceiver);

        // Trigger shutdown
        Intent shutdownIntent = new Intent(Intent.ACTION_SHUTDOWN);
        shutdownReceiver.onReceive(mContext, shutdownIntent);

        // Verify files were created
        assertTrue(queueFile.exists());
        assertTrue(triggersFile.exists());

        // Verify rate limiters were persisted
        verify(mRateLimiter, times(1)).persistToDisk();
        verify(mMemoryAnomalyRateLimiter, times(1)).persistToDisk();

        // Cleanup
        queueFile.delete();
        triggersFile.delete();
    }

    @Test
    public void testQueuePersist_RateLimiting() {
        mSpyProfilingService.mPendingProfilingResultStore.clear();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        mSpyProfilingService.mPendingProfilingResultStore.addSession(FAKE_UID, session);

        mSpyProfilingService.maybePersistToDisk();
        assertTrue(mSpyProfilingService.mPersistResultsFile.exists());
        assertTrue(mSpyProfilingService.mPersistResultsFile.delete());

        mSpyProfilingService.mPendingProfilingResultStore.setNeedsPersistToDisk(true);
        mSpyProfilingService.maybePersistToDisk();
        assertFalse(mSpyProfilingService.mPersistResultsFile.exists());
    }

    @Test
    public void testQueuePersist_Scheduled() throws Exception {
        // Override persist frequency to 1 second.
        updateDeviceConfigAndWaitForChange(
                DeviceConfigHelper.NAMESPACE,
                DeviceConfigHelper.PERSIST_TO_DISK_FREQUENCY_MS,
                1000);

        mSpyProfilingService.mPendingProfilingResultStore.clear();
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        mSpyProfilingService.mPendingProfilingResultStore.addSession(FAKE_UID, session);

        mSpyProfilingService.maybePersistToDisk();
        assertTrue(mSpyProfilingService.mPersistResultsFile.exists());
        assertTrue(mSpyProfilingService.mPersistResultsFile.delete());

        mSpyProfilingService.mPendingProfilingResultStore.setNeedsPersistToDisk(true);
        mSpyProfilingService.maybePersistToDisk();
        assertFalse(mSpyProfilingService.mPersistResultsFile.exists());

        // Wait for the scheduled persist to run
        try {
            Thread.sleep(1500);
        } catch (InterruptedException e) {
            // Ignore.
        }

        assertTrue(mSpyProfilingService.mPersistResultsFile.exists());
    }

    @Test
    public void testShutdownDoesNotPersistUndirtyData() throws Exception {
        // Populate fake queue data (directly, so mNeedsPersistToDisk remains false)
        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);
        mSpyProfilingService.mPendingProfilingResultStore.addSession(FAKE_UID, session);
        mSpyProfilingService.mPendingProfilingResultStore.setNeedsPersistToDisk(false);

        // Populate fake trigger data (directly, so mNeedsPersistToDisk remains false)
        ProfilingTriggerData trigger =
                new ProfilingTriggerData(
                        FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_ANR, 0);
        mSpyProfilingService.mAppTriggers.addTrigger(trigger);
        mSpyProfilingService.mAppTriggers.setNeedsPersistToDisk(false);

        File queueFile = mSpyProfilingService.mPersistResultsFile;
        File triggersFile = mSpyProfilingService.mPersistAppTriggersFile;

        queueFile.delete();
        triggersFile.delete();

        assertFalse(queueFile.exists());
        assertFalse(triggersFile.exists());

        // Capture the receiver
        ArgumentCaptor<BroadcastReceiver> receiverCaptor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        ArgumentCaptor<IntentFilter> filterCaptor = ArgumentCaptor.forClass(IntentFilter.class);
        verify(mContext, times(2))
                .registerReceiver(receiverCaptor.capture(), filterCaptor.capture(), any(), any());

        List<IntentFilter> filters = filterCaptor.getAllValues();
        List<BroadcastReceiver> receivers = receiverCaptor.getAllValues();

        BroadcastReceiver shutdownReceiver = null;
        for (int i = 0; i < filters.size(); i++) {
            if (filters.get(i).hasAction(Intent.ACTION_SHUTDOWN)) {
                shutdownReceiver = receivers.get(i);
                break;
            }
        }
        assertNotNull(shutdownReceiver);

        // Trigger shutdown
        Intent shutdownIntent = new Intent(Intent.ACTION_SHUTDOWN);
        shutdownReceiver.onReceive(mContext, shutdownIntent);

        // Verify files were NOT created because they were not dirty
        assertFalse(queueFile.exists());
        assertFalse(triggersFile.exists());
    }

    @Test
    public void testRateLimiterPersistToDisk_dirtyCheck() throws Exception {
        File file = mRateLimiter.mPersistFile;
        file.delete();
        assertFalse(file.exists());

        // 1. Call persistToDisk when NOT dirty
        mRateLimiter.persistToDisk();
        assertFalse(file.exists());

        // 2. Set needsPersistToDisk to true directly
        mRateLimiter.mNeedsPersistToDisk = true;

        // 3. Call persistToDisk when needsPersistToDisk is true
        mRateLimiter.persistToDisk();
        // It should create the file
        assertTrue(file.exists());
        // And reset needsPersistToDisk to false
        assertFalse(mRateLimiter.mNeedsPersistToDisk);
    }

    private ProfilingTriggerData getTrigger(String packageName, int uid, int triggerType) {
        return mSpyProfilingService.mAppTriggers.getTrigger(packageName, uid, triggerType);
    }

    private int getTriggerCount(String packageName, int uid) {
        return mSpyProfilingService.mAppTriggers.getTriggerCount(packageName, uid);
    }

    @Test
    public void testGetRunningPidForPackageAndUid_matchingProcessName() {
        ActivityManager mockAm = mock(ActivityManager.class);
        doReturn(mockAm).when(mContext).getSystemService(ActivityManager.class);

        ActivityManager.RunningAppProcessInfo proc1 = new ActivityManager.RunningAppProcessInfo();
        proc1.pid = 9876;
        proc1.uid = FAKE_UID;
        proc1.processName = APP_PACKAGE_NAME;
        proc1.pkgList = new String[] {APP_PACKAGE_NAME};

        ActivityManager.RunningAppProcessInfo proc2 = new ActivityManager.RunningAppProcessInfo();
        proc2.pid = 5432;
        proc2.uid = FAKE_UID_2;
        proc2.processName = APP_PACKAGE_NAME;
        proc2.pkgList = new String[] {APP_PACKAGE_NAME};

        doReturn(Arrays.asList(proc2, proc1)).when(mockAm).getRunningAppProcesses();

        int pid = mSpyProfilingService.getRunningPidForPackageAndUid(FAKE_UID, APP_PACKAGE_NAME);
        assertEquals(9876, pid);
    }

    @Test
    public void testGetRunningPidForPackageAndUid_fallbackPkgList() {
        ActivityManager mockAm = mock(ActivityManager.class);
        doReturn(mockAm).when(mContext).getSystemService(ActivityManager.class);

        ActivityManager.RunningAppProcessInfo proc = new ActivityManager.RunningAppProcessInfo();
        proc.pid = 1122;
        proc.uid = FAKE_UID;
        proc.processName = APP_PACKAGE_NAME + ":remote";
        proc.pkgList = new String[] {APP_PACKAGE_NAME};

        doReturn(Arrays.asList(proc)).when(mockAm).getRunningAppProcesses();

        int pid = mSpyProfilingService.getRunningPidForPackageAndUid(FAKE_UID, APP_PACKAGE_NAME);
        assertEquals(1122, pid);
    }

    @Test
    public void testGetRunningPidForPackageAndUid_noMatch_returnsZero() {
        ActivityManager mockAm = mock(ActivityManager.class);
        doReturn(mockAm).when(mContext).getSystemService(ActivityManager.class);

        ActivityManager.RunningAppProcessInfo proc = new ActivityManager.RunningAppProcessInfo();
        proc.pid = 1122;
        proc.uid = FAKE_UID_2;
        proc.processName = APP_PACKAGE_NAME;
        proc.pkgList = new String[] {APP_PACKAGE_NAME};

        doReturn(Arrays.asList(proc)).when(mockAm).getRunningAppProcesses();

        int pid = mSpyProfilingService.getRunningPidForPackageAndUid(FAKE_UID, APP_PACKAGE_NAME);
        assertEquals(0, pid);
    }

    @Test
    public void testStartProfiling_noRunningProcess_javaHeapDump_failsFast() {
        ActivityManager mockAm = mock(ActivityManager.class);
        doReturn(mockAm).when(mContext).getSystemService(ActivityManager.class);
        doReturn(new ArrayList<ActivityManager.RunningAppProcessInfo>())
                .when(mockAm)
                .getRunningAppProcesses();

        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);

        mSpyProfilingService.advanceTracingSession(session, TracingState.APPROVED);

        assertEquals(TracingState.ERROR_OCCURRED, session.getState());
        assertEquals(ProfilingResult.ERROR_FAILED_INVALID_REQUEST, session.getErrorStatus());
    }

    @Test
    public void testStartProfiling_noRunningProcess_heapProfile_failsFast() {
        ActivityManager mockAm = mock(ActivityManager.class);
        doReturn(mockAm).when(mContext).getSystemService(ActivityManager.class);
        doReturn(new ArrayList<ActivityManager.RunningAppProcessInfo>())
                .when(mockAm)
                .getRunningAppProcesses();

        ProfilingResultCallback callback = new ProfilingResultCallback();
        mSpyProfilingService.registerResultsCallback(false, callback);

        TracingSession session =
                new TracingSession(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        null,
                        FAKE_UID,
                        APP_PACKAGE_NAME,
                        REQUEST_TAG,
                        KEY_MOST_SIG_BITS,
                        KEY_LEAST_SIG_BITS,
                        TRIGGER_TYPE_NONE);

        mSpyProfilingService.advanceTracingSession(session, TracingState.APPROVED);

        assertEquals(TracingState.ERROR_OCCURRED, session.getState());
        assertEquals(ProfilingResult.ERROR_FAILED_INVALID_REQUEST, session.getErrorStatus());
    }

    @Test
    public void testRequestProfilingInternal_withTargetPid_setsTargetPidOnSession() {
        int fakeTargetPid = 4321;
        doReturn(RateLimiter.RATE_LIMIT_RESULT_ALLOWED)
                .when(mRateLimiter)
                .isProfilingRequestAllowed(anyInt(), anyInt(), anyBoolean(), any());
        doReturn(mActiveTrace).when(mSpyProfilingService).startProfilingProcess(any(), anyString());
        doReturn(true).when(mActiveTrace).isAlive();

        mSpyProfilingService.requestProfilingInternal(
                ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                null,
                REQUEST_TAG,
                KEY_MOST_SIG_BITS,
                KEY_LEAST_SIG_BITS,
                APP_PACKAGE_NAME,
                FAKE_UID,
                fakeTargetPid,
                System.currentTimeMillis());

        assertWithMessage("active sessions")
                .that(mSpyProfilingService.mActiveTracingSessions.size())
                .isEqualTo(1);
        TracingSession session = mSpyProfilingService.mActiveTracingSessions.valueAt(0);
        assertEquals(fakeTargetPid, session.getTargetPid());
    }

    @Test
    public void testProcessTrigger_oom_capturesTargetPid() {
        int fakeOomPid = 6789;
        doReturn(RateLimiter.RATE_LIMIT_RESULT_ALLOWED)
                .when(mRateLimiter)
                .isProfilingRequestAllowed(anyInt(), anyInt(), anyBoolean(), any());
        doReturn(mActiveTrace).when(mSpyProfilingService).startProfilingProcess(any(), anyString());
        doReturn(true).when(mActiveTrace).isAlive();

        mSpyProfilingService.addTrigger(
                FAKE_UID, APP_PACKAGE_NAME, ProfilingTrigger.TRIGGER_TYPE_OOM, 0);

        mSpyProfilingService.processTriggerInternal(
                FAKE_UID,
                APP_PACKAGE_NAME,
                ProfilingTrigger.TRIGGER_TYPE_OOM,
                null,
                fakeOomPid,
                null);

        assertWithMessage("active sessions")
                .that(mSpyProfilingService.mActiveTracingSessions.size())
                .isEqualTo(1);
        TracingSession session = mSpyProfilingService.mActiveTracingSessions.valueAt(0);
        assertEquals(fakeOomPid, session.getTargetPid());
    }
}
