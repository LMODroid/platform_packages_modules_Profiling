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

package android.profiling.test;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.fail;

import com.android.compatibility.common.tradefed.build.CompatibilityBuildHelper;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.CommandResult;
import com.android.tradefed.util.CommandStatus;
import com.android.tradefed.util.RunUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.concurrent.TimeUnit;

/**
 * Host-side tests to validate that the generated Perfetto trace files contain expected data and can
 * be parsed by trace_processor.
 */
@RunWith(DeviceJUnit4ClassRunner.class)
public class ProfilingTraceValidationHostTest extends BaseHostJUnit4Test {

    private static final String TRACE_PROCESSOR_NAME = "trace_processor_shell";
    private static final String HELPER_APP_APK = "CtsProfilingTestApp.apk";
    private static final String HELPER_APP_PACKAGE = "android.profiling.cts.profilingapp";
    private static final String HELPER_APP_ACTIVITY = ".ProfilingTriggerTestActivity";

    // Action constants must be kept in sync with
    // android.profiling.cts.ProfilingTestConstants in CtsProfilingTestApp.
    private static final int ACTION_REGISTER_AND_CPU_LOOP = 11;
    private static final int ACTION_REGISTER_PROFILING_CALLBACK = 6;
    private static final int ACTION_REGISTER_AND_ALLOCATE_LOOP = 12;

    private static final int TRACE_PROCESSOR_TIMEOUT_MS = 30000;
    private static final int POLL_INTERVAL_MS = 1000;
    private static final int POLL_TIMEOUT_MS = 20000;

    private ITestDevice mDevice;
    private String mTraceProcessorPath;

    /** Sets up the device and installs the helper app before each test. */
    @Before
    public void setUp() throws Exception {
        mDevice = getDevice();
        mDevice.enableAdbRoot();

        // Find trace_processor_shell on host
        mTraceProcessorPath = findTestFile(TRACE_PROCESSOR_NAME).getAbsolutePath();

        // Install the helper app
        File apkFile = findTestFile(HELPER_APP_APK);
        mDevice.installPackage(apkFile, true);

        // Disable rate limiting for testing
        mDevice.executeShellV2Command(
                "device_config put profiling_testing rate_limiter.disabled true");

        // Clear queue to ensure clean state
        mDevice.executeShellV2Command("cmd profiling_service clear-queue");
    }

    /** Cleans up the helper app and restores device configuration after each test. */
    @After
    public void tearDown() throws Exception {
        // Force stop the helper app
        mDevice.executeShellV2Command("am force-stop " + HELPER_APP_PACKAGE);

        // Uninstall the helper app
        mDevice.uninstallPackage(HELPER_APP_PACKAGE);

        // Restore rate limiting config
        mDevice.executeShellV2Command(
                "device_config delete profiling_testing rate_limiter.disabled");
    }

    /** Validates that Java Heap Dump profiling collects expected heap graph objects. */
    @Test
    public void testJavaHeapDumpValidation() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 1,
                        ".perfetto-java-heap-dump",
                        "SELECT count(*) FROM heap_graph_object",
                        ACTION_REGISTER_PROFILING_CALLBACK,
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /** Validates that Heap Profile collects expected heap allocations for the target app. */
    @Test
    public void testHeapProfileValidation() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 2,
                        ".perfetto-heap-profile",
                        "SELECT count(*) FROM heap_profile_allocation",
                        ACTION_REGISTER_AND_ALLOCATE_LOOP,
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /** Validates that Stack Sampling collects expected callstack samples for the target app. */
    @Test
    public void testStackSamplingValidation() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 3,
                        ".perfetto-stack-sample",
                        "SELECT count(*) FROM perf_sample "
                                + "JOIN thread USING (utid) "
                                + "JOIN process USING (upid) "
                                + "WHERE process.name = '"
                                + HELPER_APP_PACKAGE
                                + "'",
                        ACTION_REGISTER_AND_CPU_LOOP,
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /** Validates that System Trace collects expected scheduling slices for the target app. */
    @Test
    public void testSystemTraceValidation() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 4,
                        ".perfetto-trace",
                        "SELECT count(*) FROM sched_slice "
                                + "JOIN thread USING (utid) "
                                + "JOIN process USING (upid) "
                                + "WHERE process.name = '"
                                + HELPER_APP_PACKAGE
                                + "'",
                        ACTION_REGISTER_AND_CPU_LOOP,
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /** Validates System Trace with only SOURCE_ACTIVITY_MANAGER (1). */
    @Test
    public void testSystemTraceValidation_sourceActivityManager() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 4,
                        ".perfetto-trace",
                        "SELECT count(*) FROM ftrace_event",
                        ACTION_REGISTER_AND_CPU_LOOP,
                        " --sources activity_manager",
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /** Validates System Trace with only SOURCE_ANDROID_RUNTIME (2). */
    @Test
    public void testSystemTraceValidation_sourceAndroidRuntime() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 4,
                        ".perfetto-trace",
                        "SELECT count(*) FROM ftrace_event",
                        ACTION_REGISTER_AND_CPU_LOOP,
                        " --sources android_runtime",
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /** Validates System Trace with only SOURCE_BIONIC_LIBRARY (3). */
    @Test
    public void testSystemTraceValidation_sourceBionicLibrary() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 4,
                        ".perfetto-trace",
                        "SELECT count(*) FROM ftrace_event",
                        ACTION_REGISTER_AND_CPU_LOOP,
                        " --sources bionic_library",
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /** Validates System Trace with only SOURCE_BINDER_IPC (4). */
    @Test
    public void testSystemTraceValidation_sourceBinderIpc() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 4,
                        ".perfetto-trace",
                        "SELECT count(*) FROM ftrace_event",
                        ACTION_REGISTER_AND_CPU_LOOP,
                        " --sources binder_ipc",
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /** Validates System Trace with only SOURCE_VIEW_SYSTEM (5). */
    @Test
    public void testSystemTraceValidation_sourceViewSystem() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 4,
                        ".perfetto-trace",
                        "SELECT count(*) FROM ftrace_event",
                        ACTION_REGISTER_AND_CPU_LOOP,
                        " --sources view_system",
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /** Validates System Trace with only SOURCE_INPUT (6). */
    @Test
    public void testSystemTraceValidation_sourceInput() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 4,
                        ".perfetto-trace",
                        "SELECT count(*) FROM ftrace_event",
                        ACTION_REGISTER_AND_CPU_LOOP,
                        " --sources input",
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /** Validates System Trace with only SOURCE_GRAPHICS (7). */
    @Test
    public void testSystemTraceValidation_sourceGraphics() throws Exception {
        int count =
                runValidationTest(
                        /* profilingType= */ 4,
                        ".perfetto-trace",
                        "SELECT count(*) FROM ftrace_event",
                        ACTION_REGISTER_AND_CPU_LOOP,
                        " --sources graphics",
                        this::parseQueryCount);
        assertWithMessage("Query count").that(count).isGreaterThan(0);
    }

    /**
     * Functional interface for parsing the raw standard output of a trace_processor SQL query.
     * Future validation tests must override or implement this interface (via lambdas or method
     * references) to define custom parsing logic for non-count queries (e.g., extracting strings,
     * lists, or timestamps).
     *
     * @param <T> The expected return type after parsing query output.
     */
    private interface QueryResultParser<T> {
        T parse(String stdout) throws Exception;
    }

    /**
     * Executes a full profiling validation workflow: clears app state, launches helper app with
     * specified action, triggers profiling service, pulls generated trace to host, runs SQL query,
     * and delegates output parsing to custom parser.
     *
     * @param profilingType The profiling type ID passed to ProfilingService request-profiling.
     * @param fileSuffix The expected file extension/suffix of the generated Perfetto trace.
     * @param sqlQuery The PerfettoSQL query to run against the collected trace file.
     * @param action The intent action ID passed to helper activity to trigger target workload.
     * @param parser Custom lambda defining how to parse raw trace_processor SQL output.
     * @return The parsed query result of type T.
     */
    private <T> T runValidationTest(
            int profilingType,
            String fileSuffix,
            String sqlQuery,
            int action,
            QueryResultParser<T> parser)
            throws Exception {
        return runValidationTest(profilingType, fileSuffix, sqlQuery, action, "", parser);
    }

    /**
     * Executes a full profiling validation workflow: clears app state, launches helper app with
     * specified action, triggers profiling service with optional extra arguments, pulls generated
     * trace to host, runs SQL query, and delegates output parsing to custom parser.
     *
     * @param profilingType The profiling type ID passed to ProfilingService request-profiling.
     * @param fileSuffix The expected file extension/suffix of the generated Perfetto trace.
     * @param sqlQuery The PerfettoSQL query to run against the collected trace file.
     * @param action The intent action ID passed to helper activity to trigger target workload.
     * @param extraArgs Extra shell command arguments (e.g. {@code --sources activity_manager}).
     * @param parser Custom lambda defining how to parse raw trace_processor SQL output.
     * @return The parsed query result of type T.
     */
    private <T> T runValidationTest(
            int profilingType,
            String fileSuffix,
            String sqlQuery,
            int action,
            String extraArgs,
            QueryResultParser<T> parser)
            throws Exception {
        // Clear app data to ensure clean profiling directory
        mDevice.executeShellV2Command("pm clear " + HELPER_APP_PACKAGE);

        // Start helper app activity with the specified action
        String startCmd =
                String.format(
                        "am start -W -n %s/%s --ei action %d",
                        HELPER_APP_PACKAGE, HELPER_APP_ACTIVITY, action);
        CommandResult startResult = mDevice.executeShellV2Command(startCmd);
        assertWithMessage("Start status")
                .that(startResult.getStatus())
                .isEqualTo(CommandStatus.SUCCESS);

        // Wait a bit to ensure process is running and action is active
        TimeUnit.SECONDS.sleep(2);

        // Trigger profiling via ProfilingService shell command
        // Java heap dump (type 1) does not support duration parameter
        String durationArg = (profilingType == 1) ? "" : " --duration 5000";
        String requestCmd =
                String.format(
                        "cmd profiling_service request-profiling %d %s%s%s",
                        profilingType, HELPER_APP_PACKAGE, durationArg, extraArgs);
        CommandResult requestResult = mDevice.executeShellV2Command(requestCmd);
        assertWithMessage("Request status")
                .that(requestResult.getStatus())
                .isEqualTo(CommandStatus.SUCCESS);

        String traceFileName = null;
        File hostTraceFile = null;
        try {
            // Poll the app's profiling directory for the generated trace file
            traceFileName = waitForTraceFile(fileSuffix);
            assertWithMessage("Trace file").that(traceFileName).isNotNull();

            // Pull the trace file to host
            String remoteTracePath =
                    "/data/user/0/" + HELPER_APP_PACKAGE + "/files/profiling/" + traceFileName;

            hostTraceFile = mDevice.pullFile(remoteTracePath);
            assertWithMessage("Host file").that(hostTraceFile).isNotNull();

            // Validate the trace file using trace_processor_shell
            T result = executeAndParseQuery(hostTraceFile.getAbsolutePath(), sqlQuery, parser);

            // Cleanup trace file on host on success
            if (hostTraceFile.exists()) {
                hostTraceFile.delete();
            }
            return result;
        } catch (Throwable t) {
            if (hostTraceFile != null && hostTraceFile.exists()) {
                System.err.println(
                        "Test failed. Preserving host trace file at: "
                                + hostTraceFile.getAbsolutePath());
            }
            throw t;
        }
    }

    private String waitForTraceFile(String suffix) throws Exception {
        long limit = System.currentTimeMillis() + POLL_TIMEOUT_MS;
        String listCmd = String.format("run-as %s ls files/profiling", HELPER_APP_PACKAGE);

        while (System.currentTimeMillis() < limit) {
            CommandResult result = mDevice.executeShellV2Command(listCmd);
            if (result.getStatus() == CommandStatus.SUCCESS) {
                String stdout = result.getStdout().trim();
                if (!stdout.isEmpty()) {
                    for (String file : stdout.split("\\s+")) {
                        if (file.endsWith(suffix)) {
                            return file;
                        }
                    }
                }
            }
            TimeUnit.MILLISECONDS.sleep(POLL_INTERVAL_MS);
        }
        return null;
    }

    private <T> T executeAndParseQuery(
            String hostTracePath, String query, QueryResultParser<T> parser) throws Exception {
        CommandResult res =
                new RunUtil()
                        .runTimedCmd(
                                TRACE_PROCESSOR_TIMEOUT_MS,
                                mTraceProcessorPath,
                                "query",
                                hostTracePath,
                                query);

        if (res.getStatus() != CommandStatus.SUCCESS) {
            fail("Failure running trace_processor_shell: " + res.getStderr());
        }

        String stdout = res.getStdout().trim();
        return parser.parse(stdout);
    }

    private int parseQueryCount(String stdout) {
        // Expected output format:
        // column 0 = count(*)
        // "count(*)"
        // <number>
        String[] lines = stdout.split("\\R");
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("column") || line.startsWith("\"")) {
                continue;
            }
            try {
                return Integer.parseInt(line);
            } catch (NumberFormatException e) {
                // Ignore, keep looking
            }
        }
        fail("Failed to parse count from trace_processor output:\n" + stdout);
        return 0;
    }

    private File findTestFile(String name) {
        try {
            return (new CompatibilityBuildHelper(getBuild())).getTestFile(name);
        } catch (FileNotFoundException e) {
            throw new AssertionError("Missing test file: " + name, e);
        }
    }
}
