/*
 * Copyright (C) 2025 The Android Open Source Project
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

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertThrows;

import android.os.Bundle;
import android.os.ProfilingManager;
import android.os.profiling.Configs;
import android.os.profiling.Flags;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.profiling.cts.ProfilingTestUtils;
import android.provider.DeviceConfig;

import androidx.test.runner.AndroidJUnit4;

import com.android.profiling.utils.DeviceConfigHelper;

import com.google.common.truth.Expect;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import perfetto.protos.FtraceConfigOuterClass.FtraceConfig;
import perfetto.protos.PerfEventConfigOuterClass.PerfEventConfig;
import perfetto.protos.PerfEventsOuterClass.PerfEvents;
import perfetto.protos.TraceConfigOuterClass.TraceConfig;

import java.util.HashMap;
import java.util.Map;

@RunWith(AndroidJUnit4.class)
public final class ConfigsTests {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule public final Expect expect = Expect.create();

    private static final String PACKAGE_NAME = "com.android.test";
    private static final int FILE_PROCESSING_DELAY_MS = 2000;
    private static final int HEAPPROFD_SHMEM_SIZE_BYTES = 8388608; // 8MB
    private static final int PROFILING_TYPE_INVALID = 999;
    private static final int MAX_PROFILING_TIME_BUFFER_MS = 10 * 1000;
    private static final int TARGET_PID = 12345;
    public static final int INVALID_POLICY = 999;

    @Before
    public void setUp() {
        resetConfigsToDefaults();
    }

    @After
    public void tearDown() {
        ProfilingTestUtils.resetOverriddenConfigs();
        resetConfigsToDefaults();
    }

    @Test
    public void testGetInitialProfilingTimeMs_JavaHeapDump() {
        int time =
                Configs.getInitialProfilingTimeMs(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP, null);
        assertWithMessage("time")
                .that(time)
                .isEqualTo(
                        DeviceConfigHelper.DEFAULT_JAVA_HEAP_DUMP_DURATION_MS_DEFAULT
                                + FILE_PROCESSING_DELAY_MS);
    }

    @Test
    public void testGetInitialProfilingTimeMs_HeapProfile() {
        int time =
                Configs.getInitialProfilingTimeMs(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, null);
        assertWithMessage("time")
                .that(time)
                .isEqualTo(
                        DeviceConfigHelper.DEFAULT_HEAP_PROFILE_DURATION_MS_DEFAULT
                                + FILE_PROCESSING_DELAY_MS);
    }

    @Test
    public void testGetInitialProfilingTimeMs_StackSampling() {
        int time =
                Configs.getInitialProfilingTimeMs(
                        ProfilingManager.PROFILING_TYPE_STACK_SAMPLING, null);
        assertWithMessage("time")
                .that(time)
                .isEqualTo(
                        DeviceConfigHelper.DEFAULT_STACK_SAMPLING_DURATION_MS_DEFAULT
                                + FILE_PROCESSING_DELAY_MS);
    }

    @Test
    public void testGetInitialProfilingTimeMs_SystemTrace() {
        int time =
                Configs.getInitialProfilingTimeMs(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, null);
        assertWithMessage("time")
                .that(time)
                .isEqualTo(
                        DeviceConfigHelper.DEFAULT_SYSTEM_TRACE_DURATION_MS_DEFAULT
                                + FILE_PROCESSING_DELAY_MS);
    }

    @Test
    public void testGenerateConfigForRequest_javaHeapDump() throws Exception {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP, false);
        Bundle params = new Bundle();
        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        params,
                        PACKAGE_NAME,
                        TARGET_PID);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        assertWithMessage("config").that(config).isNotNull();
        assertWithMessage("config.getDurationMs()")
                .that(config.getDurationMs())
                .isEqualTo(DeviceConfigHelper.DEFAULT_JAVA_HEAP_DUMP_DURATION_MS_DEFAULT);
        // A Java heap dump config should have exactly one data source.
        assertWithMessage("config.getDataSourcesCount()")
                .that(config.getDataSourcesCount())
                .isEqualTo(1);

        TraceConfig.DataSource ds = config.getDataSources(0);
        expect.withMessage("ds.getConfig().getName()")
                .that(ds.getConfig().getName())
                .isEqualTo("android.java_hprof");
        expect.withMessage("ds.getConfig().getJavaHprofConfig().getPidList()")
                .that(ds.getConfig().getJavaHprofConfig().getPidList())
                .containsExactly((long) TARGET_PID);
        expect.withMessage("ds.getConfig().getJavaHprofConfig().getDumpSmaps()")
                .that(ds.getConfig().getJavaHprofConfig().getDumpSmaps())
                .isTrue();
    }

    @Test
    public void testGenerateConfigForRequest_heapProfile() throws Exception {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, false);
        Bundle params = new Bundle();
        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        params,
                        PACKAGE_NAME,
                        TARGET_PID);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        assertWithMessage("config").that(config).isNotNull();
        assertWithMessage("config.getDurationMs()")
                .that(config.getDurationMs())
                .isEqualTo(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_DURATION_MS_DEFAULT);
        // A heap profile config should have exactly one data source.
        assertWithMessage("config.getDataSourcesCount()")
                .that(config.getDataSourcesCount())
                .isEqualTo(1);

        TraceConfig.DataSource ds = config.getDataSources(0);
        expect.withMessage("ds.getConfig().getName()")
                .that(ds.getConfig().getName())
                .isEqualTo("android.heapprofd");
        expect.withMessage("ds.getConfig().getHeapprofdConfig().getPidList()")
                .that(ds.getConfig().getHeapprofdConfig().getPidList())
                .containsExactly((long) TARGET_PID);
        expect.withMessage("ds.getConfig().getHeapprofdConfig().getShmemSizeBytes()")
                .that(ds.getConfig().getHeapprofdConfig().getShmemSizeBytes())
                .isEqualTo(HEAPPROFD_SHMEM_SIZE_BYTES);
        expect.withMessage("ds.getConfig().getHeapprofdConfig().getSamplingIntervalBytes()")
                .that(ds.getConfig().getHeapprofdConfig().getSamplingIntervalBytes())
                .isEqualTo(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_SAMPLING_INTERVAL_BYTES_DEFAULT);
    }

    @Test
    public void testGenerateConfigForRequest_stackSampling() throws Exception {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_STACK_SAMPLING, false);
        Bundle params = new Bundle();
        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_STACK_SAMPLING, params, PACKAGE_NAME);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        assertWithMessage("config").that(config).isNotNull();
        expect.withMessage("config.getDurationMs()")
                .that(config.getDurationMs())
                .isEqualTo(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_DURATION_MS_DEFAULT);
        // Stack sampling adds 4 data sources: perf, package_list, process_stats, and ftrace
        expect.withMessage("config.getDataSourcesCount()")
                .that(config.getDataSourcesCount())
                .isEqualTo(4);

        // Check for linux.perf
        TraceConfig.DataSource dsPerf =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.perf"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("dsPerf").that(dsPerf).isNotNull();

        PerfEventConfig perfConfig = dsPerf.getConfig().getPerfEventConfig();
        expect.withMessage("perfConfig.getTimebase().getFrequency()")
                .that(perfConfig.getTimebase().getFrequency())
                .isEqualTo(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_FREQUENCY_DEFAULT);
        expect.withMessage("perfConfig.getTimebase().getCounter()")
                .that(perfConfig.getTimebase().getCounter())
                .isEqualTo(PerfEvents.Counter.SW_CPU_CLOCK);
        expect.withMessage("perfConfig.getCallstackSampling().getScope().getTargetCmdlineList()")
                .that(perfConfig.getCallstackSampling().getScope().getTargetCmdlineList())
                .contains(PACKAGE_NAME);

        // Check for android.packages_list.
        assertPackagesListDataSource(config);

        // Check for linux.process_stats
        assertStackSamplingProcessStatsDataSource(config);

        // Check for linux.ftrace
        assertFtraceDataSourceForStackSampling(config);
    }

    @Test
    public void testGenerateConfigForRequest_systemTrace() throws Exception {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, false);
        Bundle params = new Bundle();
        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        assertWithMessage("config").that(config).isNotNull();
        expect.withMessage("config.getDurationMs()")
                .that(config.getDurationMs())
                .isEqualTo(DeviceConfigHelper.DEFAULT_SYSTEM_TRACE_DURATION_MS_DEFAULT);
        // A system trace adds 4 data sources: process_stats, packages_list, ftrace, surfaceflinger
        expect.withMessage("config.getDataSourcesCount()")
                .that(config.getDataSourcesCount())
                .isEqualTo(4);

        // Check for linux.ftrace
        TraceConfig.DataSource ds =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.ftrace"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("ds").that(ds).isNotNull();

        FtraceConfig ftraceConfig = ds.getConfig().getFtraceConfig();
        expect.withMessage("ftraceConfig.getAtraceAppsList()")
                .that(ftraceConfig.getAtraceAppsList())
                .contains(PACKAGE_NAME);

        // Verify all expected ftrace events are present
        expect.withMessage("ftraceConfig.getFtraceEventsList()")
                .that(ftraceConfig.getFtraceEventsList())
                .containsAtLeast(
                        "gpu_mem/gpu_mem_total",
                        "power/suspend_resume",
                        "sched/sched_process_free",
                        "sched/sched_switch",
                        "task/task_newtask",
                        "task/task_rename",
                        "sched/sched_waking",
                        "sched/sched_wakeup_new",
                        "vmscan/mm_vmscan_direct_reclaim_begin",
                        "vmscan/mm_vmscan_direct_reclaim_end");

        // Verify all expected atrace categories are present
        expect.withMessage("ftraceConfig.getAtraceCategoriesList()")
                .that(ftraceConfig.getAtraceCategoriesList())
                .containsAtLeast("am", "dalvik", "bionic", "binder_driver", "view", "input", "gfx");

        // Check for android.packages_list.
        assertPackagesListDataSource(config);

        // Check for linux.process_stats
        boolean hasProcessStats =
                config.getDataSourcesList().stream()
                        .anyMatch(d -> d.getConfig().getName().equals("linux.process_stats"));
        expect.withMessage("hasProcessStats").that(hasProcessStats).isTrue();

        // Check for android.surfaceflinger.frametimeline
        boolean hasSurfaceFlinger =
                config.getDataSourcesList().stream()
                        .anyMatch(
                                d ->
                                        d.getConfig()
                                                .getName()
                                                .equals("android.surfaceflinger.frametimeline"));
        expect.withMessage("hasSurfaceFlinger").that(hasSurfaceFlinger).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMPROVE_CALLSTACK_STATE_INVALIDATION)
    public void testGenerateConfigForRequest_systemTraceWithStackSampling() throws Exception {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, false);
        Bundle params = new Bundle();
        params.putBoolean(ProfilingManager.KEY_COLLECT_STACK_SAMPLING, true);
        int bufferSizeKb = 30000;
        params.putInt(ProfilingManager.KEY_SIZE_KB, bufferSizeKb);
        params.putInt(
                ProfilingManager.KEY_BUFFER_FILL_POLICY,
                ProfilingManager.VALUE_BUFFER_FILL_POLICY_RING_BUFFER);
        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        assertWithMessage("config").that(config).isNotNull();
        expect.withMessage("config.getDurationMs()")
                .that(config.getDurationMs())
                .isEqualTo(DeviceConfigHelper.DEFAULT_SYSTEM_TRACE_DURATION_MS_DEFAULT);
        // A system trace with stack sampling adds 5 data sources:
        // process_stats, packages_list, ftrace, surfaceflinger, perf
        expect.withMessage("config.getDataSourcesCount()")
                .that(config.getDataSourcesCount())
                .isEqualTo(5);

        // Check for linux.ftrace
        TraceConfig.DataSource ds =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.ftrace"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("ds").that(ds).isNotNull();

        FtraceConfig ftraceConfig = ds.getConfig().getFtraceConfig();
        expect.withMessage("ftraceConfig.getAtraceAppsList()")
                .that(ftraceConfig.getAtraceAppsList())
                .contains(PACKAGE_NAME);

        // Verify all expected ftrace events are present
        expect.withMessage("ftraceConfig.getFtraceEventsList()")
                .that(ftraceConfig.getFtraceEventsList())
                .containsAtLeast(
                        "gpu_mem/gpu_mem_total",
                        "power/suspend_resume",
                        "sched/sched_process_free",
                        "sched/sched_switch",
                        "task/task_newtask",
                        "task/task_rename",
                        "sched/sched_waking",
                        "sched/sched_wakeup_new",
                        "vmscan/mm_vmscan_direct_reclaim_begin",
                        "vmscan/mm_vmscan_direct_reclaim_end");

        // Verify all expected atrace categories are present
        expect.withMessage("ftraceConfig.getAtraceCategoriesList()")
                .that(ftraceConfig.getAtraceCategoriesList())
                .containsAtLeast("am", "dalvik", "bionic", "binder_driver", "view", "input", "gfx");

        // Check for android.packages_list.
        assertPackagesListDataSource(config);

        // Check for linux.process_stats
        boolean hasProcessStats =
                config.getDataSourcesList().stream()
                        .anyMatch(d -> d.getConfig().getName().equals("linux.process_stats"));
        expect.withMessage("hasProcessStats").that(hasProcessStats).isTrue();

        // Check for android.surfaceflinger.frametimeline
        boolean hasSurfaceFlinger =
                config.getDataSourcesList().stream()
                        .anyMatch(
                                d ->
                                        d.getConfig()
                                                .getName()
                                                .equals("android.surfaceflinger.frametimeline"));
        expect.withMessage("hasSurfaceFlinger").that(hasSurfaceFlinger).isTrue();

        // Check for linux.perf
        TraceConfig.DataSource dsPerf =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.perf"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("dsPerf").that(dsPerf).isNotNull();

        PerfEventConfig perfConfig = dsPerf.getConfig().getPerfEventConfig();
        expect.withMessage("perfConfig.getTimebase().getFrequency()")
                .that(perfConfig.getTimebase().getFrequency())
                .isEqualTo(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_FREQUENCY_DEFAULT);
        expect.withMessage("perfConfig.getTimebase().getCounter()")
                .that(perfConfig.getTimebase().getCounter())
                .isEqualTo(PerfEvents.Counter.SW_CPU_CLOCK);
        expect.withMessage("perfConfig.getCallstackSampling().getScope().getTargetCmdlineList()")
                .that(perfConfig.getCallstackSampling().getScope().getTargetCmdlineList())
                .contains(PACKAGE_NAME);

        // Verify incremental state clear period is set.
        // Clear period = Math.max(1000, bufferSizeKb * 1000 / writeSpeedKbps).
        int calculatedClearPeriodMs =
                Math.max(
                        1000,
                        bufferSizeKb
                                * 1000
                                / DeviceConfigHelper
                                        .DEFAULT_BUFFER_WRITE_SPEED_KBPS_TRACE_WITH_STACKS);

        expect.withMessage("config.getIncrementalStateConfig().getClearPeriodMs()")
                .that(config.getIncrementalStateConfig().getClearPeriodMs())
                .isEqualTo(calculatedClearPeriodMs);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMPROVE_CALLSTACK_STATE_INVALIDATION)
    public void testGenerateConfigForRequest_systemTraceWithStackSampling_cappedAtMinClearPeriod()
            throws Exception {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, false);

        // Test with 1MB size.
        // Clear period is Math.max(1000, 1024 * 1000 / 15000) = 1000 ms.
        Bundle params = new Bundle();
        params.putBoolean(ProfilingManager.KEY_COLLECT_STACK_SAMPLING, true);
        params.putInt(ProfilingManager.KEY_SIZE_KB, 1024);
        params.putInt(
                ProfilingManager.KEY_BUFFER_FILL_POLICY,
                ProfilingManager.VALUE_BUFFER_FILL_POLICY_RING_BUFFER);
        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        expect.withMessage("config.getIncrementalStateConfig().getClearPeriodMs()")
                .that(config.getIncrementalStateConfig().getClearPeriodMs())
                .isEqualTo(1000);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMPROVE_CALLSTACK_STATE_INVALIDATION)
    public void testGenerateConfigForRequest_clearPeriod_existsOnlyForRingBufferPolicy()
            throws Exception {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, false);

        // Test with DISCARD policy
        Bundle params = new Bundle();
        params.putBoolean(ProfilingManager.KEY_COLLECT_STACK_SAMPLING, true);
        params.putInt(ProfilingManager.KEY_SIZE_KB, 1024);
        params.putInt(
                ProfilingManager.KEY_BUFFER_FILL_POLICY,
                ProfilingManager.VALUE_BUFFER_FILL_POLICY_DISCARD);
        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        expect.withMessage("config.getIncrementalStateConfig().getClearPeriodMs()")
                .that(config.getIncrementalStateConfig().getClearPeriodMs())
                .isEqualTo(0);

        // Test with RING_BUFFER policy
        params.putInt(
                ProfilingManager.KEY_BUFFER_FILL_POLICY,
                ProfilingManager.VALUE_BUFFER_FILL_POLICY_RING_BUFFER);
        configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);

        config = TraceConfig.parseFrom(configBytes);
        expect.withMessage("config.getIncrementalStateConfig().getClearPeriodMs()")
                .that(config.getIncrementalStateConfig().getClearPeriodMs())
                .isEqualTo(1000);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMPROVE_CALLSTACK_STATE_INVALIDATION)
    public void testGenerateConfigForRequest_overrideClearPeriodMs() throws Exception {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, false);

        int customClearPeriodMs = 300;
        ProfilingTestUtils.overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE_TESTING,
                DeviceConfigHelper.CLEAR_PERIOD_MS_TRACE_WITH_STACKS_SAMPLE_KEY,
                customClearPeriodMs);

        Bundle params = new Bundle();
        params.putBoolean(ProfilingManager.KEY_COLLECT_STACK_SAMPLING, true);
        params.putInt(
                ProfilingManager.KEY_BUFFER_FILL_POLICY,
                ProfilingManager.VALUE_BUFFER_FILL_POLICY_RING_BUFFER);

        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        expect.withMessage("config.getIncrementalStateConfig().getClearPeriodMs()")
                .that(config.getIncrementalStateConfig().getClearPeriodMs())
                .isEqualTo(customClearPeriodMs);

        customClearPeriodMs = 80;
        ProfilingTestUtils.overrideDeviceConfig(
                DeviceConfigHelper.NAMESPACE_TESTING,
                DeviceConfigHelper.CLEAR_PERIOD_MS_STACK_SAMPLE_KEY,
                customClearPeriodMs);

        params = new Bundle();
        params.putInt(
                ProfilingManager.KEY_BUFFER_FILL_POLICY,
                ProfilingManager.VALUE_BUFFER_FILL_POLICY_RING_BUFFER);

        configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_STACK_SAMPLING, params, PACKAGE_NAME);

        config = TraceConfig.parseFrom(configBytes);
        expect.withMessage("config.getIncrementalStateConfig().getClearPeriodMs()")
                .that(config.getIncrementalStateConfig().getClearPeriodMs())
                .isEqualTo(customClearPeriodMs);
    }

    @Test
    public void testSystemTraceConfig_withSources() throws Exception {
        Bundle params = new Bundle();
        params.putIntArray(
                ProfilingManager.KEY_SYSTEM_TRACE_SOURCES,
                new int[] {
                    ProfilingManager.SOURCE_ACTIVITY_MANAGER,
                    ProfilingManager.SOURCE_VIEW_SYSTEM,
                    999 /* invalid source */
                });

        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);
        TraceConfig config = TraceConfig.parseFrom(configBytes);

        TraceConfig.DataSource ds =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.ftrace"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("ds").that(ds).isNotNull();

        FtraceConfig ftraceConfig = ds.getConfig().getFtraceConfig();
        expect.withMessage("ftraceConfig.getAtraceCategoriesList()")
                .that(ftraceConfig.getAtraceCategoriesList())
                .containsExactly("am", "view");
    }

    @Test
    public void testSystemTraceConfig_allSourcesMapped() throws Exception {
        Bundle params = new Bundle();
        params.putIntArray(
                ProfilingManager.KEY_SYSTEM_TRACE_SOURCES,
                new int[] {
                    ProfilingManager.SOURCE_ACTIVITY_MANAGER,
                    ProfilingManager.SOURCE_ANDROID_RUNTIME,
                    ProfilingManager.SOURCE_BIONIC_LIBRARY,
                    ProfilingManager.SOURCE_BINDER_IPC,
                    ProfilingManager.SOURCE_VIEW_SYSTEM,
                    ProfilingManager.SOURCE_INPUT,
                    ProfilingManager.SOURCE_GRAPHICS
                });

        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);
        TraceConfig config = TraceConfig.parseFrom(configBytes);

        TraceConfig.DataSource ds =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.ftrace"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("ds").that(ds).isNotNull();

        FtraceConfig ftraceConfig = ds.getConfig().getFtraceConfig();
        expect.withMessage("ftraceConfig.getAtraceCategoriesList()")
                .that(ftraceConfig.getAtraceCategoriesList())
                .containsExactly("am", "dalvik", "bionic", "binder_driver", "view", "input", "gfx");
    }

    @Test
    public void testSystemTraceConfig_emptySources() throws Exception {
        Bundle params = new Bundle();
        params.putIntArray(ProfilingManager.KEY_SYSTEM_TRACE_SOURCES, new int[0]);

        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);
        TraceConfig config = TraceConfig.parseFrom(configBytes);

        TraceConfig.DataSource ds =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.ftrace"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("ds").that(ds).isNotNull();

        FtraceConfig ftraceConfig = ds.getConfig().getFtraceConfig();
        expect.withMessage("ftraceConfig.getAtraceCategoriesList()")
                .that(ftraceConfig.getAtraceCategoriesList())
                .isEmpty();
    }

    @Test
    public void testGenerateSystemTriggeredTraceConfig() throws Exception {
        byte[] configBytes =
                Configs.generateSystemTriggeredTraceConfig(
                        "test_session", new String[] {PACKAGE_NAME}, false);
        TraceConfig config = TraceConfig.parseFrom(configBytes);

        TraceConfig.DataSource ds =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.ftrace"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("ds").that(ds).isNotNull();

        FtraceConfig ftraceConfig = ds.getConfig().getFtraceConfig();
        expect.withMessage("ftraceConfig.getAtraceCategoriesList()")
                .that(ftraceConfig.getAtraceCategoriesList())
                .containsAtLeast("am", "dalvik", "bionic", "binder_driver", "view", "input", "gfx");
    }

    /**
     * Verifies system-triggered trace configuration generation when extraLong duration and multiple
     * package names are specified.
     */
    @Test
    public void testGenerateSystemTriggeredTraceConfig_extraLongAndMultiplePackages()
            throws Exception {
        String sessionName = "test_system_triggered_session";
        String[] packageNames = new String[] {"com.android.app1", "com.android.app2"};

        // Generate system triggered config with extraLong = true
        byte[] configBytes =
                Configs.generateSystemTriggeredTraceConfig(
                        sessionName, packageNames, /* extraLong= */ true);
        TraceConfig config = TraceConfig.parseFrom(configBytes);

        // Verify session name and long duration (24 hours)
        expect.withMessage("config.getUniqueSessionName()")
                .that(config.getUniqueSessionName())
                .isEqualTo(sessionName);
        expect.withMessage("config.getDurationMs()")
                .that(config.getDurationMs())
                .isEqualTo(24 * 60 * 60 * 1000);

        // Verify buffer sizes and fill policies
        expect.withMessage("config.getBuffersCount()").that(config.getBuffersCount()).isEqualTo(2);
        expect.withMessage("buffer0.getSizeKb()")
                .that(config.getBuffers(0).getSizeKb())
                .isEqualTo(4096);
        expect.withMessage("buffer0.getFillPolicy()")
                .that(config.getBuffers(0).getFillPolicy())
                .isEqualTo(TraceConfig.BufferConfig.FillPolicy.DISCARD);
        expect.withMessage("buffer1.getSizeKb()")
                .that(config.getBuffers(1).getSizeKb())
                .isEqualTo(65536);
        expect.withMessage("buffer1.getFillPolicy()")
                .that(config.getBuffers(1).getFillPolicy())
                .isEqualTo(TraceConfig.BufferConfig.FillPolicy.RING_BUFFER);

        // Verify all package names are included in atrace apps filter
        TraceConfig.DataSource ds =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.ftrace"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("ds").that(ds).isNotNull();

        FtraceConfig ftraceConfig = ds.getConfig().getFtraceConfig();
        expect.withMessage("ftraceConfig.getAtraceAppsList()")
                .that(ftraceConfig.getAtraceAppsList())
                .containsExactly("com.android.app1", "com.android.app2");
    }

    /**
     * Verifies system trace config generation when custom duration, size, and buffer fill policy
     * parameters are provided in the bundle.
     */
    @Test
    public void testGenerateConfigForRequest_systemTrace_customParams() throws Exception {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, false);
        Bundle params = new Bundle();
        int customDurationMs = 10000;
        int customSizeKb = 8193; // 8193 KB should round up to next 4KB multiple: 8196 KB
        params.putInt(ProfilingManager.KEY_DURATION_MS, customDurationMs);
        params.putInt(ProfilingManager.KEY_SIZE_KB, customSizeKb);
        params.putInt(
                ProfilingManager.KEY_BUFFER_FILL_POLICY,
                ProfilingManager.VALUE_BUFFER_FILL_POLICY_DISCARD);

        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        assertWithMessage("config").that(config).isNotNull();

        // Verify custom duration
        expect.withMessage("config.getDurationMs()")
                .that(config.getDurationMs())
                .isEqualTo(customDurationMs);

        // Trace data buffer is buffer index 1
        expect.withMessage("config.getBuffers(1).getSizeKb()")
                .that(config.getBuffers(1).getSizeKb())
                .isEqualTo(8196);
        expect.withMessage("config.getBuffers(1).getFillPolicy()")
                .that(config.getBuffers(1).getFillPolicy())
                .isEqualTo(TraceConfig.BufferConfig.FillPolicy.DISCARD);
    }

    @Test
    public void testGenerateConfigForRequest_InvalidType() {
        assertThrows(
                IllegalArgumentException.class,
                () -> Configs.generateConfigForRequest(PROFILING_TYPE_INVALID, null, PACKAGE_NAME));
    }

    @Test
    public void testMaybeUpdateConfigs() {
        // Initialize first to ensure configs are loaded
        Configs.getInitialProfilingTimeMs(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, null);

        Map<String, String> propertiesMap = new HashMap<>();
        int testDuration = 12345;
        propertiesMap.put(
                DeviceConfigHelper.SYSTEM_TRACE_DURATION_MS_DEFAULT, String.valueOf(testDuration));
        DeviceConfig.Properties properties =
                new DeviceConfig.Properties(DeviceConfigHelper.NAMESPACE, propertiesMap);

        Configs.maybeUpdateConfigs(properties);

        // Verify the update took effect.
        // getInitialProfilingTimeMs returns duration + FILE_PROCESSING_DELAY_MS
        int time =
                Configs.getInitialProfilingTimeMs(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, null);

        // We check if it matches the new duration + delay
        assertWithMessage("time").that(time).isEqualTo(testDuration + FILE_PROCESSING_DELAY_MS);
    }

    @Test
    public void testGetMaxProfilingTimeAllowedMs_JavaHeapDump() {
        // Ensure configs are initialized
        Configs.getInitialProfilingTimeMs(ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP, null);
        int maxTimeJavaHeapDump =
                Configs.getMaxProfilingTimeAllowedMs(
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP, null);
        int expectedJavaHeapDump =
                DeviceConfigHelper.DEFAULT_JAVA_HEAP_DUMP_DURATION_MS_DEFAULT
                        + FILE_PROCESSING_DELAY_MS
                        + DeviceConfigHelper
                                .DEFAULT_JAVA_HEAP_DUMP_DATA_SOURCE_STOP_TIMEOUT_MS_DEFAULT
                        + MAX_PROFILING_TIME_BUFFER_MS;
        assertWithMessage("maxTimeJavaHeapDump")
                .that(maxTimeJavaHeapDump)
                .isEqualTo(expectedJavaHeapDump);
    }

    @Test
    public void testGetMaxProfilingTimeAllowedMs_HeapProfile() {
        // Ensure configs are initialized
        Configs.getInitialProfilingTimeMs(ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, null);
        int maxTimeHeapProfile =
                Configs.getMaxProfilingTimeAllowedMs(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, null);
        int expectedHeapProfile =
                DeviceConfigHelper.DEFAULT_HEAP_PROFILE_DURATION_MS_DEFAULT
                        + FILE_PROCESSING_DELAY_MS
                        + DeviceConfigHelper.DEFAULT_HEAP_PROFILE_FLUSH_TIMEOUT_MS_DEFAULT
                        + MAX_PROFILING_TIME_BUFFER_MS;
        assertWithMessage("maxTimeHeapProfile")
                .that(maxTimeHeapProfile)
                .isEqualTo(expectedHeapProfile);
    }

    @Test
    public void testGetMaxProfilingTimeAllowedMs_StackSampling() {
        // Ensure configs are initialized
        Configs.getInitialProfilingTimeMs(ProfilingManager.PROFILING_TYPE_STACK_SAMPLING, null);
        int maxTimeStackSampling =
                Configs.getMaxProfilingTimeAllowedMs(
                        ProfilingManager.PROFILING_TYPE_STACK_SAMPLING, null);
        int expectedStackSampling =
                DeviceConfigHelper.DEFAULT_STACK_SAMPLING_DURATION_MS_DEFAULT
                        + FILE_PROCESSING_DELAY_MS
                        + DeviceConfigHelper.DEFAULT_STACK_SAMPLING_FLUSH_TIMEOUT_MS_DEFAULT
                        + MAX_PROFILING_TIME_BUFFER_MS;
        assertWithMessage("maxTimeStackSampling")
                .that(maxTimeStackSampling)
                .isEqualTo(expectedStackSampling);
    }

    @Test
    public void testGetMaxProfilingTimeAllowedMs_SystemTrace() {
        // Ensure configs are initialized
        Configs.getInitialProfilingTimeMs(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, null);
        int maxTimeSystemTrace =
                Configs.getMaxProfilingTimeAllowedMs(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, null);
        int expectedSystemTrace =
                DeviceConfigHelper.DEFAULT_SYSTEM_TRACE_DURATION_MS_DEFAULT
                        + FILE_PROCESSING_DELAY_MS
                        + MAX_PROFILING_TIME_BUFFER_MS;
        assertWithMessage("maxTimeSystemTrace")
                .that(maxTimeSystemTrace)
                .isEqualTo(expectedSystemTrace);
    }

    @Test
    public void testKillswitch_SystemTrace() {
        verifyKillswitch(
                ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                "System trace is disabled");
    }

    @Test
    public void testKillswitch_HeapProfile() {
        verifyKillswitch(
                ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                "Heap profile is disabled");
    }

    @Test
    public void testKillswitch_JavaHeapDump() {
        verifyKillswitch(
                ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                "Java heap dump is disabled");
    }

    @Test
    public void testKillswitch_StackSampling() {
        verifyKillswitch(
                ProfilingManager.PROFILING_TYPE_STACK_SAMPLING,
                "Stack sampling is disabled");
    }

    @Test
    public void testGenerateConfigForRequest_StackSampling_BinderOnly() throws Exception {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_STACK_SAMPLING, false);
        Bundle params = new Bundle();
        params.putBoolean(ProfilingManager.KEY_SAMPLE_BINDER_ONLY, true);

        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_STACK_SAMPLING, params, PACKAGE_NAME);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        assertWithMessage("config").that(config).isNotNull();

        boolean hasBinder =
                config.getDataSourcesList().stream()
                        .anyMatch(
                                ds -> {
                                    if (ds.getConfig().hasPerfEventConfig()) {

                                        return ds.getConfig()
                                                .getPerfEventConfig()
                                                .getTimebase()
                                                .getName()
                                                .equals("binder_transaction");
                                    }

                                    return false;
                                });
        assertWithMessage("hasBinder").that(hasBinder).isTrue();
    }

    @Test
    public void testGenerateConfigForRequest_InvalidBufferFillPolicy() {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_STACK_SAMPLING, false);
        Bundle params = new Bundle();
        params.putInt(ProfilingManager.KEY_BUFFER_FILL_POLICY, INVALID_POLICY);

        Throwable e =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> {
                            Configs.generateConfigForRequest(
                                    ProfilingManager.PROFILING_TYPE_STACK_SAMPLING,
                                    params,
                                    PACKAGE_NAME);
                        });
        assertWithMessage("exception")
                .that(e)
                .hasMessageThat()
                .contains("Invalid buffer fill policy");
    }

    @Test
    public void testGenerateConfigForRequest_ParameterClamping_Min() throws Exception {
        // Verifies that duration is clamped to the minimum allowed value
        Bundle paramsMin = new Bundle();
        paramsMin.putInt(ProfilingManager.KEY_DURATION_MS, 1); // Below minimum
        byte[] configBytesMin =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        paramsMin,
                        PACKAGE_NAME,
                        TARGET_PID);
        TraceConfig configMin = TraceConfig.parseFrom(configBytesMin);
        assertWithMessage("configMin.getDurationMs()")
                .that(configMin.getDurationMs())
                .isEqualTo(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_DURATION_MS_MIN);
    }

    @Test
    public void testGenerateConfigForRequest_ParameterClamping_Max() throws Exception {
        // Verifies that duration is clamped to the maximum allowed value
        Bundle paramsMax = new Bundle();
        paramsMax.putInt(ProfilingManager.KEY_DURATION_MS, Integer.MAX_VALUE); // Above maximum
        byte[] configBytesMax =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        paramsMax,
                        PACKAGE_NAME,
                        TARGET_PID);
        TraceConfig configMax = TraceConfig.parseFrom(configBytesMax);
        assertWithMessage("configMax.getDurationMs()")
                .that(configMax.getDurationMs())
                .isEqualTo(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_DURATION_MS_MAX);
    }

    @Test
    public void testGenerateConfigForRequest_UnsupportedParameters() {
        // Verifies that passing an unsupported parameter throws an exception
        Bundle params = new Bundle();
        params.putString("unsupported_key", "value");

        Throwable e =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> {
                            Configs.generateConfigForRequest(
                                    ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                                    params,
                                    PACKAGE_NAME,
                                    TARGET_PID);
                        });
        assertWithMessage("exception")
                .that(e)
                .hasMessageThat()
                .contains("Bundle contains invalid or unsupported parameters");
    }

    @Test
    public void testGenerateConfigForRequest_heapProfile_OptionalParams() throws Exception {
        // Verifies that optional parameters for heap profiling are correctly applied
        Bundle params = new Bundle();
        params.putBoolean(ProfilingManager.KEY_TRACK_JAVA_ALLOCATIONS, true);
        params.putLong(ProfilingManager.KEY_SAMPLING_INTERVAL_BYTES, 1024L);

        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        params,
                        PACKAGE_NAME,
                        TARGET_PID);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        assertWithMessage("config").that(config).isNotNull();

        TraceConfig.DataSource ds = config.getDataSources(0);
        expect.withMessage("ds.getConfig().getHeapprofdConfig().getHeapsList()")
                .that(ds.getConfig().getHeapprofdConfig().getHeapsList())
                .contains("com.android.art");
        expect.withMessage("ds.getConfig().getHeapprofdConfig().getSamplingIntervalBytes()")
                .that(ds.getConfig().getHeapprofdConfig().getSamplingIntervalBytes())
                .isEqualTo(1024L);
    }

    @Test
    public void testGenerateConfigForRequest_javaHeapDump_noPidThrows() {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP, false);
        Bundle params = new Bundle();
        Throwable e =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> {
                            Configs.generateConfigForRequest(
                                    ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                                    params,
                                    PACKAGE_NAME,
                                    0);
                        });
        assertWithMessage("exception").that(e).hasMessageThat().contains("Target PID required");
    }

    @Test
    public void testGenerateConfigForRequest_heapProfile_noPidThrows() {
        overrideKillswitch(ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, false);
        Bundle params = new Bundle();
        Throwable e =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> {
                            Configs.generateConfigForRequest(
                                    ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                                    params,
                                    PACKAGE_NAME,
                                    0);
                        });
        assertWithMessage("exception").that(e).hasMessageThat().contains("Target PID required");
    }

    @Test
    public void testGenerateConfigForRequest_systemTrace_WithStackSampling() throws Exception {
        // Verifies that system trace can be configured with concurrent stack sampling
        Bundle params = new Bundle();
        params.putBoolean(ProfilingManager.KEY_COLLECT_STACK_SAMPLING, true);

        byte[] configBytes =
                Configs.generateConfigForRequest(
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, params, PACKAGE_NAME);

        TraceConfig config = TraceConfig.parseFrom(configBytes);
        assertWithMessage("config").that(config).isNotNull();

        // Verify linux.perf data source is present, which indicates stack sampling is enabled
        boolean hasPerf =
                config.getDataSourcesList().stream()
                        .anyMatch(d -> d.getConfig().getName().equals("linux.perf"));
        assertWithMessage("hasPerf").that(hasPerf).isTrue();
    }

    private void assertPackagesListDataSource(TraceConfig config) {
        TraceConfig.DataSource dsPackagesList =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("android.packages_list"))
                        .findFirst()
                        .orElse(null);
        expect.withMessage("dsPackagesList").that(dsPackagesList).isNotNull();
        expect.withMessage(
                        "dsPackagesList.getConfig().getPackagesListConfig()"
                                + ".getPackageNameFilterList()")
                .that(dsPackagesList.getConfig().getPackagesListConfig().getPackageNameFilterList())
                .contains(PACKAGE_NAME);
    }

    private void assertStackSamplingProcessStatsDataSource(TraceConfig config) {
        TraceConfig.DataSource dsProcessStats =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.process_stats"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("dsProcessStats").that(dsProcessStats).isNotNull();
        expect.withMessage("dsProcessStats.getConfig().getTargetBuffer()")
                .that(dsProcessStats.getConfig().getTargetBuffer())
                .isEqualTo(0);
        expect.withMessage(
                        "dsProcessStats.getConfig().getProcessStatsConfig()"
                                + ".getScanAllProcessesOnStart()")
                .that(
                        dsProcessStats
                                .getConfig()
                                .getProcessStatsConfig()
                                .getScanAllProcessesOnStart())
                .isTrue();
        expect.withMessage("dsProcessStats.getConfig().getProcessStatsConfig()" + ".get()")
                .that(dsProcessStats.getConfig().getProcessStatsConfig().getRecordThreadNames())
                .isTrue();
    }

    /**
     * Asserts all the fields for the linux.ftrace data source that are specific to the stack
     * sampling configuration.
     */
    private void assertFtraceDataSourceForStackSampling(TraceConfig config) {
        TraceConfig.DataSource dsFtrace =
                config.getDataSourcesList().stream()
                        .filter(d -> d.getConfig().getName().equals("linux.ftrace"))
                        .findFirst()
                        .orElse(null);
        assertWithMessage("dsFtrace").that(dsFtrace).isNotNull();
        expect.withMessage("dsFtrace.getConfig().getTargetBuffer()")
                .that(dsFtrace.getConfig().getTargetBuffer())
                .isEqualTo(0);
        expect.withMessage("dsFtrace.getConfig().getFtraceConfig().getFtraceEventsList()")
                .that(dsFtrace.getConfig().getFtraceConfig().getFtraceEventsList())
                .contains("sched/sched_process_free");
    }

    private void verifyKillswitch(int profilingType, String expectedMessage) {
        overrideKillswitch(profilingType, true);

        try {
            Throwable e =
                    assertThrows(
                            IllegalArgumentException.class,
                            () ->
                                    Configs.generateConfigForRequest(
                                            profilingType, null, PACKAGE_NAME, TARGET_PID));
            assertWithMessage("exception").that(e).hasMessageThat().contains(expectedMessage);
        } finally {
            overrideKillswitch(profilingType, false);
        }
    }

    private void overrideKillswitch(int profilingType, boolean enabled) {
        // Ensure initialized
        Configs.getInitialProfilingTimeMs(profilingType, null);

        // Get related killswitch property
        String property;
        switch (profilingType) {
            case ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP:
                property = DeviceConfigHelper.KILLSWITCH_JAVA_HEAP_DUMP;
                break;
            case ProfilingManager.PROFILING_TYPE_HEAP_PROFILE:
                property = DeviceConfigHelper.KILLSWITCH_HEAP_PROFILE;
                break;
            case ProfilingManager.PROFILING_TYPE_STACK_SAMPLING:
                property = DeviceConfigHelper.KILLSWITCH_STACK_SAMPLING;
                break;
            case ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE:
                property = DeviceConfigHelper.KILLSWITCH_SYSTEM_TRACE;
                break;
            default:
                throw new IllegalArgumentException("Invalid profiling type");
        }

        // Set killswitch to desired value
        Map<String, String> propertiesMap = new HashMap<>();
        propertiesMap.put(property, String.valueOf(enabled));
        DeviceConfig.Properties properties =
                new DeviceConfig.Properties(DeviceConfigHelper.NAMESPACE, propertiesMap);
        Configs.maybeUpdateConfigs(properties);
    }

    /**
     * Resets {@link Configs} static in-memory state to known test defaults before and after each
     * test method to prevent cross-test state pollution and live DeviceConfig override
     * interference.
     */
    private void resetConfigsToDefaults() {
        // Ensure configs are initialized before updating
        Configs.getInitialProfilingTimeMs(ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP, null);
        Configs.getInitialProfilingTimeMs(ProfilingManager.PROFILING_TYPE_HEAP_PROFILE, null);
        Configs.getInitialProfilingTimeMs(ProfilingManager.PROFILING_TYPE_STACK_SAMPLING, null);
        Configs.getInitialProfilingTimeMs(ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE, null);
        Configs.maybeUpdateConfigs(createDefaultProperties());
    }

    /**
     * Creates a {@link DeviceConfig.Properties} object populated with default profiling
     * configurations for all profiling types.
     */
    // LINT.IfChange(profiling_device_configs)
    private static DeviceConfig.Properties createDefaultProperties() {
        Map<String, String> propertiesMap = new HashMap<>();

        // System Trace
        propertiesMap.put(
                DeviceConfigHelper.KILLSWITCH_SYSTEM_TRACE,
                String.valueOf(DeviceConfigHelper.DEFAULT_KILLSWITCH_SYSTEM_TRACE));
        propertiesMap.put(
                DeviceConfigHelper.SYSTEM_TRACE_DURATION_MS_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_SYSTEM_TRACE_DURATION_MS_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.SYSTEM_TRACE_DURATION_MS_MIN,
                String.valueOf(DeviceConfigHelper.DEFAULT_SYSTEM_TRACE_DURATION_MS_MIN));
        propertiesMap.put(
                DeviceConfigHelper.SYSTEM_TRACE_DURATION_MS_MAX,
                String.valueOf(DeviceConfigHelper.DEFAULT_SYSTEM_TRACE_DURATION_MS_MAX));
        propertiesMap.put(
                DeviceConfigHelper.SYSTEM_TRACE_SIZE_KB_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_SYSTEM_TRACE_SIZE_KB_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.SYSTEM_TRACE_SIZE_KB_MIN,
                String.valueOf(DeviceConfigHelper.DEFAULT_SYSTEM_TRACE_SIZE_KB_MIN));
        propertiesMap.put(
                DeviceConfigHelper.SYSTEM_TRACE_SIZE_KB_MAX,
                String.valueOf(DeviceConfigHelper.DEFAULT_SYSTEM_TRACE_SIZE_KB_MAX));

        // Heap Profile
        propertiesMap.put(
                DeviceConfigHelper.KILLSWITCH_HEAP_PROFILE,
                String.valueOf(DeviceConfigHelper.DEFAULT_KILLSWITCH_HEAP_PROFILE));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_TRACK_JAVA_ALLOCATIONS_DEFAULT,
                String.valueOf(
                        DeviceConfigHelper.DEFAULT_HEAP_PROFILE_TRACK_JAVA_ALLOCATIONS_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_FLUSH_TIMEOUT_MS_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_FLUSH_TIMEOUT_MS_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_DURATION_MS_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_DURATION_MS_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_DURATION_MS_MIN,
                String.valueOf(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_DURATION_MS_MIN));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_DURATION_MS_MAX,
                String.valueOf(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_DURATION_MS_MAX));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_SIZE_KB_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_SIZE_KB_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_SIZE_KB_MIN,
                String.valueOf(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_SIZE_KB_MIN));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_SIZE_KB_MAX,
                String.valueOf(DeviceConfigHelper.DEFAULT_HEAP_PROFILE_SIZE_KB_MAX));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_SAMPLING_INTERVAL_BYTES_DEFAULT,
                String.valueOf(
                        DeviceConfigHelper.DEFAULT_HEAP_PROFILE_SAMPLING_INTERVAL_BYTES_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_SAMPLING_INTERVAL_BYTES_MIN,
                String.valueOf(
                        DeviceConfigHelper.DEFAULT_HEAP_PROFILE_SAMPLING_INTERVAL_BYTES_MIN));
        propertiesMap.put(
                DeviceConfigHelper.HEAP_PROFILE_SAMPLING_INTERVAL_BYTES_MAX,
                String.valueOf(
                        DeviceConfigHelper.DEFAULT_HEAP_PROFILE_SAMPLING_INTERVAL_BYTES_MAX));

        // Java Heap Dump
        propertiesMap.put(
                DeviceConfigHelper.KILLSWITCH_JAVA_HEAP_DUMP,
                String.valueOf(DeviceConfigHelper.DEFAULT_KILLSWITCH_JAVA_HEAP_DUMP));
        propertiesMap.put(
                DeviceConfigHelper.JAVA_HEAP_DUMP_DURATION_MS_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_JAVA_HEAP_DUMP_DURATION_MS_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.JAVA_HEAP_DUMP_DATA_SOURCE_STOP_TIMEOUT_MS_DEFAULT,
                String.valueOf(
                        DeviceConfigHelper
                                .DEFAULT_JAVA_HEAP_DUMP_DATA_SOURCE_STOP_TIMEOUT_MS_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.JAVA_HEAP_DUMP_SIZE_KB_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_JAVA_HEAP_DUMP_SIZE_KB_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.JAVA_HEAP_DUMP_SIZE_KB_MIN,
                String.valueOf(DeviceConfigHelper.DEFAULT_JAVA_HEAP_DUMP_SIZE_KB_MIN));
        propertiesMap.put(
                DeviceConfigHelper.JAVA_HEAP_DUMP_SIZE_KB_MAX,
                String.valueOf(DeviceConfigHelper.DEFAULT_JAVA_HEAP_DUMP_SIZE_KB_MAX));

        // Stack Sampling
        propertiesMap.put(
                DeviceConfigHelper.KILLSWITCH_STACK_SAMPLING,
                String.valueOf(DeviceConfigHelper.DEFAULT_KILLSWITCH_STACK_SAMPLING));
        propertiesMap.put(
                DeviceConfigHelper.STACK_SAMPLING_FLUSH_TIMEOUT_MS_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_FLUSH_TIMEOUT_MS_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.STACK_SAMPLING_DURATION_MS_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_DURATION_MS_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.STACK_SAMPLING_DURATION_MS_MIN,
                String.valueOf(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_DURATION_MS_MIN));
        propertiesMap.put(
                DeviceConfigHelper.STACK_SAMPLING_DURATION_MS_MAX,
                String.valueOf(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_DURATION_MS_MAX));
        propertiesMap.put(
                DeviceConfigHelper.STACK_SAMPLING_SAMPLING_SIZE_KB_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_SAMPLING_SIZE_KB_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.STACK_SAMPLING_SAMPLING_SIZE_KB_MIN,
                String.valueOf(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_SAMPLING_SIZE_KB_MIN));
        propertiesMap.put(
                DeviceConfigHelper.STACK_SAMPLING_SAMPLING_SIZE_KB_MAX,
                String.valueOf(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_SAMPLING_SIZE_KB_MAX));
        propertiesMap.put(
                DeviceConfigHelper.STACK_SAMPLING_FREQUENCY_DEFAULT,
                String.valueOf(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_FREQUENCY_DEFAULT));
        propertiesMap.put(
                DeviceConfigHelper.STACK_SAMPLING_FREQUENCY_MIN,
                String.valueOf(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_FREQUENCY_MIN));
        propertiesMap.put(
                DeviceConfigHelper.STACK_SAMPLING_FREQUENCY_MAX,
                String.valueOf(DeviceConfigHelper.DEFAULT_STACK_SAMPLING_FREQUENCY_MAX));

        return new DeviceConfig.Properties(DeviceConfigHelper.NAMESPACE, propertiesMap);
    }

    // LINT.ThenChange(/util/src/com/android/profiling/utils/DeviceConfigHelper.java
    // :profiling_device_configs)
}
