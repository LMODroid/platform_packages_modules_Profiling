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

package android.profiling.cts;

import static android.os.ProfilingResult.ERROR_NONE;

import static com.android.dx.mockito.inline.extended.ExtendedMockito.doNothing;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;

import android.os.Bundle;
import android.os.ProfilingResult;
import android.os.ProfilingTrigger;
import android.os.profiling.Flags;
import android.os.profiling.ProfilingStatsLog;

import com.android.compatibility.common.util.SystemUtil;
import com.android.profiling.utils.DeviceConfigHelper;

import com.google.common.truth.Expect;
import com.google.errorprone.annotations.FormatMethod;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

public final class ProfilingTestUtils {
    private static final String TAG = ProfilingTestUtils.class.getSimpleName();

    private static final Map<String, Set<String>> sOverriddenConfigs = new ConcurrentHashMap<>();

    // Wait 2 seconds for profiling to get started and collect some data.
    // TODO: b/376440094 - change to query perfetto and confirm profiling is running.
    public static final int WAIT_TIME_FOR_PROFILING_START_MS = 2 * 1000;

    // LINT.IfChange(output_file_suffix)
    public static final String OUTPUT_FILE_JAVA_HEAP_DUMP_SUFFIX = ".perfetto-java-heap-dump";
    public static final String OUTPUT_FILE_HEAP_PROFILE_SUFFIX = ".perfetto-heap-profile";
    public static final String OUTPUT_FILE_STACK_SAMPLING_SUFFIX = ".perfetto-stack-sample";
    public static final String OUTPUT_FILE_TRACE_SUFFIX = ".perfetto-trace";
    // LINT.ThenChange(
    // /service/java/com/android/os/profiling/ProfilingService.java:output_file_suffix)

    private static final String KEY_DURATION_MS = "KEY_DURATION_MS";

    // Wait for device config to update for 250 milliseconds at a time for up to 12 increments
    // totalling 3 seconds.
    private static final int DEVICE_CONFIG_WAIT_TIME_INCREMENT_MS = 250;
    private static final int DEVICE_CONFIG_WAIT_TIME_INCREMENTS_COUNT = 12;

    private static final int WAIT_FOR_CONDITION_INCREMENT_MS = 100;

    /**
     * An {@link Executor} that runs the submitted runnable immediately on the calling thread.
     * Useful for testing synchronous callbacks.
     */
    public static class ImmediateExecutor implements Executor {
        /**
         * Executes the given command immediately on the calling thread.
         *
         * @param r the runnable task to execute
         */
        @Override
        public void execute(Runnable r) {
            r.run();
        }
    }

    static Bundle getOneSecondDurationParamBundle() {
        Bundle params = new Bundle();
        params.putInt(KEY_DURATION_MS, 1000);
        return params;
    }

    /**
     * Overrides a device config with a new integer value.
     *
     * <p><b>Important:</b> Any test calling this method MUST call {@link #resetOverriddenConfigs()}
     * in its cleanup/tearDown method to avoid leaking configuration overrides across tests.
     */
    public static void overrideDeviceConfig(String namespace, String config, int newValue) {
        overrideDeviceConfig(namespace, config, String.valueOf(newValue));
    }

    /**
     * Overrides a device config with a new boolean value.
     *
     * <p><b>Important:</b> Any test calling this method MUST call {@link #resetOverriddenConfigs()}
     * in its cleanup/tearDown method to avoid leaking configuration overrides across tests.
     */
    public static void overrideDeviceConfig(String namespace, String config, boolean newValue) {
        overrideDeviceConfig(namespace, config, String.valueOf(newValue));
    }

    /**
     * Overrides a device config with a new string value.
     *
     * <p><b>Important:</b> Any test calling this method MUST call {@link #resetOverriddenConfigs()}
     * in its cleanup/tearDown method to avoid leaking configuration overrides across tests.
     */
    public static void overrideDeviceConfig(String namespace, String config, String newValue) {
        executeShellCmdInternal("device_config put %s %s %s", namespace, config, newValue);
        verifyDeviceConfig(namespace, config, newValue);
        sOverriddenConfigs
                .computeIfAbsent(namespace, k -> ConcurrentHashMap.newKeySet())
                .add(config);
    }

    /** Gets the current value of a device config. */
    public static String getDeviceConfig(String namespace, String config) {
        return executeShellCmdInternal("device_config get %s %s", namespace, config);
    }

    /** Deletes a device config override. */
    public static void deleteDeviceConfig(String namespace, String config) {
        executeShellCmdInternal("device_config delete %s %s", namespace, config);
    }

    /**
     * Overrides the rate limiter to the provided value and wait long enough for the update to be
     * picked up.
     */
    public static void overrideRateLimiter(boolean disable) {
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE_TESTING,
                DeviceConfigHelper.RATE_LIMITER_DISABLE_PROPERTY,
                disable);
    }

    /**
     * Overrides the system caller enforcement within ProfilingService allowing the test app to make
     * calls which are reserved for the system.
     */
    public static void overrideSystemCallerEnforcement() {
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE_TESTING,
                DeviceConfigHelper.DISABLE_SYSTEM_CALLER_ENFORCEMENT,
                true);
    }

    /**
     * Reset all profiling device configs that were overridden during the test.
     *
     * <p>This should be called in the cleanup/tearDown method of any test which modified device
     * config values via {@code overrideDeviceConfig}. It will dynamically revert only the configs
     * that were tracked as modified during the test run.
     */
    public static void resetOverriddenConfigs() {
        synchronized (sOverriddenConfigs) {
            for (Map.Entry<String, Set<String>> entry : sOverriddenConfigs.entrySet()) {
                String namespace = entry.getKey();
                for (String config : entry.getValue()) {
                    deleteDeviceConfig(namespace, config);
                }
            }
            sOverriddenConfigs.clear();
        }
    }

    /** Sleeps for the given number of milliseconds. */
    public static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            // Do nothing.
        }
    }

    /**
     * Helper to execute shell commands.
     *
     * @param command The command to execute.
     * @param args The arguments to the command.
     * @return The output of the command.
     */
    @FormatMethod
    public static String executeShellCmd(String command, Object... args) {
        String formattedCommand = String.format(command, args).trim();
        if (formattedCommand.startsWith("device_config")) {
            throw new IllegalArgumentException(
                    "Direct device_config commands are not allowed. "
                            + "Use overrideDeviceConfig or resetOverriddenConfigs instead.");
        }
        return executeShellCmdInternal(command, args);
    }

    @FormatMethod
    private static String executeShellCmdInternal(String command, Object... args) {
        return SystemUtil.runShellCommand(String.format(command, args));
    }

    /**
     * Starts a system-triggered trace by setting the DeviceConfig for the test app package.
     *
     * <p>It will wait for a short period to ensure the trace is started.
     *
     * @param packageName The package name for which to trigger the trace.
     */
    public static void startSystemTriggeredTraceForTesting(String packageName) {
        // ProfilingService listens for changes to this config via an OnPropertiesChangedListener
        // and will start a system-triggered trace for the package name provided.
        overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE_TESTING,
                DeviceConfigHelper.SYSTEM_TRIGGERED_DEBUG_PACKAGE_NAME,
                packageName);

        // Wait a bit so the trace can get started and actually collect something.
        sleep(WAIT_TIME_FOR_PROFILING_START_MS);
    }

    /**
     * Asserts that the given {@link ProfilingResult} is valid and matches the expected values.
     *
     * @param expect The {@link Expect} instance to use for assertions.
     * @param result The {@link ProfilingResult} to assert.
     * @param expectedFileSuffix The expected file suffix of the result file path.
     * @param expectedTriggerType The expected trigger type of the profiling result.
     */
    public static void assertProfilingResultSuccess(
            Expect expect,
            ProfilingResult result,
            String expectedFileSuffix,
            int expectedTriggerType) {
        assertWithMessage("result").that(result).isNotNull();
        expect.withMessage("result.getErrorCode()")
                .that(result.getErrorCode())
                .isEqualTo(ERROR_NONE);
        expect.withMessage("result.getResultFilePath()")
                .that(result.getResultFilePath())
                .isNotNull();
        expect.withMessage("result.getResultFilePath()")
                .that(result.getResultFilePath())
                .contains(expectedFileSuffix);
        if (expectedTriggerType != ProfilingTrigger.TRIGGER_TYPE_NONE) {
            expect.withMessage("result.getResultFilePath() should contain trigger type")
                    .that(result.getResultFilePath())
                    .contains("trigger-type-" + expectedTriggerType);
        }
        expect.withMessage("result.getTriggerType()")
                .that(result.getTriggerType())
                .isEqualTo(expectedTriggerType);

        if (ProfilingTrigger.isAnomalyTriggerType(expectedTriggerType)) {
            // Anomaly trigger types do not respect Profiling rate limiting, so the rate limiter
            // disabled message would not be relevant and is therefore not added.
            expect.withMessage("result.getErrorMessage()").that(result.getErrorMessage()).isNull();
        } else if (Flags.addRateLimiterDisabledToResult()) {
            expect.withMessage("result.getErrorMessage()")
                    .that(result.getErrorMessage())
                    .isNotNull();
        } else {
            expect.withMessage("result.getErrorMessage()").that(result.getErrorMessage()).isNull();
        }
    }

    private static void verifyDeviceConfig(
            String namespace, String property, String expectedValue) {
        for (int i = 0; i < DEVICE_CONFIG_WAIT_TIME_INCREMENTS_COUNT; i++) {
            String output = getDeviceConfig(namespace, property);
            if (output != null && output.trim().equals(expectedValue)) {
                return;
            } else {
                sleep(DEVICE_CONFIG_WAIT_TIME_INCREMENT_MS);
            }
        }
    }

    /** Returns true if the process with the given package name is alive. */
    public static boolean isProcessAlive(String packageName) {
        return !executeShellCmd("pidof %s", packageName).trim().isEmpty();
    }

    /**
     * Waits until the given condition is true or the timeout is reached.
     *
     * @param condition The condition to check.
     * @param timeoutMs The maximum time to wait in milliseconds.
     * @param failIfTimedOut Whether to fail test if the timeout is reached without the condition
     *     passing.
     */
    public static void waitForCondition(
            BooleanSupplier condition, int timeoutMs, boolean failIfTimedOut) {
        waitForCondition(condition, timeoutMs, WAIT_FOR_CONDITION_INCREMENT_MS, failIfTimedOut);
    }

    /**
     * Waits until the given condition is true or the timeout is reached.
     *
     * @param condition The condition to check.
     * @param timeoutMs The maximum time to wait in milliseconds.
     * @param frequencyMs The frequency to check the condition in milliseconds.
     * @param failIfTimedOut Whether to fail test if the timeout is reached without the condition
     *     passing.
     */
    public static void waitForCondition(
            BooleanSupplier condition, int timeoutMs, int frequencyMs, boolean failIfTimedOut) {
        assertWithMessage("frequencyMs").that(frequencyMs).isNotEqualTo(0);

        int numIncrements = timeoutMs / frequencyMs;
        for (int i = 0; i < numIncrements; i++) {
            if (condition.getAsBoolean()) {
                return;
            }
            sleep(frequencyMs);
        }

        if (failIfTimedOut && !condition.getAsBoolean()) {
            fail("Test timed out waiting for condition to be met.");
        }
    }

    /**
     * Mocks {@link ProfilingStatsLog#write} to do nothing for all common signatures.
     *
     * <p><b>Note:</b> The calling test class MUST initialize static mocking for {@link
     * ProfilingStatsLog} via {@link com.android.modules.utils.testing.ExtendedMockitoRule} prior to
     * invoking this helper.
     */
    public static void mockProfilingStatsLog() {
        doNothing().when(() -> ProfilingStatsLog.write(anyInt(), anyInt()));
        doNothing().when(() -> ProfilingStatsLog.write(anyInt(), anyInt(), anyInt()));
        doNothing().when(() -> ProfilingStatsLog.write(anyInt(), anyInt(), anyInt(), anyBoolean()));
        doNothing().when(() -> ProfilingStatsLog.write(anyInt(), anyInt(), anyInt(), anyInt()));
        doNothing()
                .when(
                        () ->
                                ProfilingStatsLog.write(
                                        anyInt(), anyInt(), anyInt(), anyInt(), anyInt()));
        doNothing()
                .when(
                        () ->
                                ProfilingStatsLog.write(
                                        anyInt(),
                                        anyInt(),
                                        anyInt(),
                                        anyBoolean(),
                                        anyInt(),
                                        anyBoolean()));
        doNothing()
                .when(
                        () ->
                                ProfilingStatsLog.write(
                                        anyInt(), anyInt(), anyInt(), anyInt(), anyInt(),
                                        anyLong()));
        doNothing()
                .when(
                        () ->
                                ProfilingStatsLog.write(
                                        anyInt(),
                                        anyInt(),
                                        anyBoolean(),
                                        anyInt(),
                                        anyLong(),
                                        anyInt(),
                                        anyInt(),
                                        anyInt(),
                                        anyInt(),
                                        anyInt(),
                                        anyBoolean()));
    }

    /** Clear the queue of completed profiling results. */
    public static void clearQueue() {
        executeShellCmd("cmd profiling_service clear-queue");
    }
}
