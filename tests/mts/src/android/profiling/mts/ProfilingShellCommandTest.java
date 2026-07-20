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

package android.profiling.mts;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.os.ProfilingManager;
import android.os.UserHandle;
import android.os.profiling.ProfilingService;
import android.os.profiling.ProfilingShellCommand;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.io.FileDescriptor;

/** Tests for {@link ProfilingShellCommand}. */
@RunWith(AndroidJUnit4.class)
public final class ProfilingShellCommandTest {
    @Mock private Binder mBinder;
    @Mock private FileDescriptor mMockIn;
    @Mock private FileDescriptor mMockOut;
    @Mock private FileDescriptor mMockErr;
    @Mock private ProfilingService mService;
    @Mock private Context mContext;
    @Mock private Context mUserContext;
    @Mock private PackageManager mPackageManager;

    private ProfilingShellCommand mShellCommand;

    @Before
    public void setUp() throws Exception {
        MockitoAnnotations.initMocks(this);
        when(mService.getContext()).thenReturn(mContext);
        when(mContext.createContextAsUser(any(), anyInt())).thenReturn(mUserContext);
        when(mUserContext.getPackageManager()).thenReturn(mPackageManager);

        mShellCommand = spy(new ProfilingShellCommand(mService));
    }

    @Test
    public void testPermissionDenial() {
        doReturn(Process.FIRST_APPLICATION_UID).when(mShellCommand).getCallingUid();

        assertThat(executeCommand(new String[] {"help"})).isEqualTo(-1);

        verify(mShellCommand).onCommand(eq("help"));
        verify(mShellCommand).getCallingUid();
        verify(mShellCommand, never()).runAddTrigger(any());
        verify(mShellCommand, never()).runTrigger(any());
        verify(mShellCommand, never()).requestProfiling(any());
        verify(mShellCommand, never()).clearQueue(any());
    }

    @Test
    public void testPermissionOk() {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        assertThat(executeCommand(new String[] {"add-trigger", "1", "com.example.app"}))
                .isEqualTo(0);
        verify(mShellCommand).onCommand(eq("add-trigger"));
        verify(mShellCommand).getCallingUid();
        verify(mShellCommand).runAddTrigger(any());

        doReturn(Process.SHELL_UID).when(mShellCommand).getCallingUid();
        assertThat(executeCommand(new String[] {"add-trigger", "1", "com.example.app"}))
                .isEqualTo(0);
        verify(mShellCommand, times(2)).onCommand(eq("add-trigger"));
        verify(mShellCommand, times(2)).getCallingUid();
        verify(mShellCommand, times(2)).runAddTrigger(any());
    }

    @Test
    public void testAddTrigger() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        when(mPackageManager.getPackageUid(eq("com.example.app"), anyInt())).thenReturn(12345);

        assertThat(executeCommand(new String[] {"add-trigger", "1", "com.example.app"}))
                .isEqualTo(0);

        verify(mShellCommand).onCommand(eq("add-trigger"));
        verify(mShellCommand).runAddTrigger(any());
        verify(mService).addTrigger(eq(12345), eq("com.example.app"), eq(1), eq(0));
    }

    @Test
    public void testTrigger() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        when(mPackageManager.getPackageUid(eq("com.example.app"), anyInt())).thenReturn(12345);

        assertThat(executeCommand(new String[] {"trigger", "2", "com.example.app"})).isEqualTo(0);

        verify(mShellCommand).onCommand(eq("trigger"));
        verify(mShellCommand).runTrigger(any());
        verify(mService)
                .processTriggerInternal(
                        eq(12345), eq("com.example.app"), eq(2), eq("shell"), isNull());
    }

    @Test
    public void testTrigger_specificUserId() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        Context user10Context = org.mockito.Mockito.mock(Context.class);
        PackageManager pm = org.mockito.Mockito.mock(PackageManager.class);
        when(mContext.createContextAsUser(eq(UserHandle.of(10)), anyInt()))
                .thenReturn(user10Context);
        when(user10Context.getPackageManager()).thenReturn(pm);
        when(pm.getPackageUid(eq("com.example.app"), anyInt())).thenReturn(54321);

        assertThat(executeCommand(new String[] {"trigger", "2", "com.example.app", "--user", "10"}))
                .isEqualTo(0);

        verify(mShellCommand).onCommand(eq("trigger"));
        verify(mShellCommand).runTrigger(any());
        verify(mContext).createContextAsUser(eq(UserHandle.of(10)), anyInt());
        verify(mService)
                .processTriggerInternal(
                        eq(54321), eq("com.example.app"), eq(2), eq("shell"), isNull());
    }

    @Test
    public void testPackageNotFound() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        when(mPackageManager.getPackageUid(anyString(), anyInt()))
                .thenThrow(new PackageManager.NameNotFoundException());

        assertThat(executeCommand(new String[] {"trigger", "1", "invalid.package", "-u", "0"}))
                .isEqualTo(-1);

        verify(mShellCommand).onCommand(eq("trigger"));
        verify(mShellCommand).runTrigger(any());
    }

    @Test
    public void testRequestProfiling_withDuration() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        when(mPackageManager.getPackageUid(eq("com.example.app"), anyInt())).thenReturn(12345);

        assertWithMessage("request-profiling command exit code")
                .that(
                        executeCommand(
                                new String[] {
                                    "request-profiling",
                                    "3",
                                    "com.example.app",
                                    "--duration",
                                    "5000"
                                }))
                .isEqualTo(0);

        verify(mShellCommand).onCommand(eq("request-profiling"));
        verify(mShellCommand).requestProfiling(any());

        ArgumentCaptor<Bundle> bundleCaptor = ArgumentCaptor.forClass(Bundle.class);
        verify(mService)
                .requestProfilingInternal(
                        eq(3),
                        bundleCaptor.capture(),
                        eq("shell"),
                        anyLong(),
                        anyLong(),
                        eq("com.example.app"),
                        eq(12345),
                        anyLong());

        Bundle bundle = bundleCaptor.getValue();
        assertWithMessage("bundle contains KEY_DURATION_MS")
                .that(bundle.containsKey("KEY_DURATION_MS"))
                .isTrue();
        assertWithMessage("KEY_DURATION_MS value")
                .that(bundle.getInt("KEY_DURATION_MS"))
                .isEqualTo(5000);
    }

    @Test
    public void testRequestProfiling_noDuration_defaultApplied() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        when(mPackageManager.getPackageUid(eq("com.example.app"), anyInt())).thenReturn(12345);

        assertWithMessage("request-profiling command exit code")
                .that(executeCommand(new String[] {"request-profiling", "3", "com.example.app"}))
                .isEqualTo(0);

        verify(mShellCommand).onCommand(eq("request-profiling"));
        verify(mShellCommand).requestProfiling(any());

        ArgumentCaptor<Bundle> bundleCaptor = ArgumentCaptor.forClass(Bundle.class);
        verify(mService)
                .requestProfilingInternal(
                        eq(3),
                        bundleCaptor.capture(),
                        eq("shell"),
                        anyLong(),
                        anyLong(),
                        eq("com.example.app"),
                        eq(12345),
                        anyLong());

        Bundle bundle = bundleCaptor.getValue();
        assertWithMessage("bundle contains KEY_DURATION_MS")
                .that(bundle.containsKey("KEY_DURATION_MS"))
                .isTrue();
        assertWithMessage("KEY_DURATION_MS value")
                .that(bundle.getInt("KEY_DURATION_MS"))
                .isEqualTo(60000);
    }

    @Test
    public void testRequestProfiling_javaHeapDump_noDuration() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        when(mPackageManager.getPackageUid(eq("com.example.app"), anyInt())).thenReturn(12345);

        assertWithMessage("request-profiling command exit code")
                .that(executeCommand(new String[] {"request-profiling", "1", "com.example.app"}))
                .isEqualTo(0);

        verify(mShellCommand).onCommand(eq("request-profiling"));
        verify(mShellCommand).requestProfiling(any());

        ArgumentCaptor<Bundle> bundleCaptor = ArgumentCaptor.forClass(Bundle.class);
        verify(mService)
                .requestProfilingInternal(
                        eq(1),
                        bundleCaptor.capture(),
                        eq("shell"),
                        anyLong(),
                        anyLong(),
                        eq("com.example.app"),
                        eq(12345),
                        anyLong());

        Bundle bundle = bundleCaptor.getValue();
        assertWithMessage("bundle contains KEY_DURATION_MS")
                .that(bundle.containsKey("KEY_DURATION_MS"))
                .isFalse();
    }

    @Test
    public void testRequestProfiling_withSources_stringNames() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        when(mPackageManager.getPackageUid(eq("com.example.app"), anyInt())).thenReturn(12345);

        assertWithMessage("request-profiling command exit code")
                .that(
                        executeCommand(
                                new String[] {
                                    "request-profiling",
                                    "4",
                                    "com.example.app",
                                    "--sources",
                                    "activity_manager,view_system,graphics"
                                }))
                .isEqualTo(0);

        verify(mShellCommand).onCommand(eq("request-profiling"));
        verify(mShellCommand).requestProfiling(any());

        ArgumentCaptor<Bundle> bundleCaptor = ArgumentCaptor.forClass(Bundle.class);
        verify(mService)
                .requestProfilingInternal(
                        eq(4),
                        bundleCaptor.capture(),
                        eq("shell"),
                        anyLong(),
                        anyLong(),
                        eq("com.example.app"),
                        eq(12345),
                        anyLong());

        Bundle bundle = bundleCaptor.getValue();
        assertWithMessage("bundle contains KEY_SYSTEM_TRACE_SOURCES")
                .that(bundle.containsKey(ProfilingManager.KEY_SYSTEM_TRACE_SOURCES))
                .isTrue();
        assertWithMessage("KEY_SYSTEM_TRACE_SOURCES value")
                .that(bundle.getIntArray(ProfilingManager.KEY_SYSTEM_TRACE_SOURCES))
                .isEqualTo(
                        new int[] {
                            ProfilingManager.SOURCE_ACTIVITY_MANAGER,
                            ProfilingManager.SOURCE_VIEW_SYSTEM,
                            ProfilingManager.SOURCE_GRAPHICS
                        });
    }

    @Test
    public void testRequestProfiling_withSources_allStringNames() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        when(mPackageManager.getPackageUid(eq("com.example.app"), anyInt())).thenReturn(12345);

        assertWithMessage("request-profiling command exit code")
                .that(
                        executeCommand(
                                new String[] {
                                    "request-profiling",
                                    "4",
                                    "com.example.app",
                                    "-s",
                                    "android_runtime,bionic_library,binder_ipc,input"
                                }))
                .isEqualTo(0);

        verify(mShellCommand).onCommand(eq("request-profiling"));
        verify(mShellCommand).requestProfiling(any());

        ArgumentCaptor<Bundle> bundleCaptor = ArgumentCaptor.forClass(Bundle.class);
        verify(mService)
                .requestProfilingInternal(
                        eq(4),
                        bundleCaptor.capture(),
                        eq("shell"),
                        anyLong(),
                        anyLong(),
                        eq("com.example.app"),
                        eq(12345),
                        anyLong());

        Bundle bundle = bundleCaptor.getValue();
        assertWithMessage("bundle contains KEY_SYSTEM_TRACE_SOURCES")
                .that(bundle.containsKey(ProfilingManager.KEY_SYSTEM_TRACE_SOURCES))
                .isTrue();
        assertWithMessage("KEY_SYSTEM_TRACE_SOURCES value")
                .that(bundle.getIntArray(ProfilingManager.KEY_SYSTEM_TRACE_SOURCES))
                .isEqualTo(
                        new int[] {
                            ProfilingManager.SOURCE_ANDROID_RUNTIME,
                            ProfilingManager.SOURCE_BIONIC_LIBRARY,
                            ProfilingManager.SOURCE_BINDER_IPC,
                            ProfilingManager.SOURCE_INPUT
                        });
    }

    @Test
    public void testRequestProfiling_withSources_numericIdRejected() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        when(mPackageManager.getPackageUid(eq("com.example.app"), anyInt())).thenReturn(12345);

        assertWithMessage("request-profiling command exit code with numeric id")
                .that(
                        executeCommand(
                                new String[] {
                                    "request-profiling", "4", "com.example.app", "--sources", "1,2"
                                }))
                .isEqualTo(-1);

        verify(mShellCommand).onCommand(eq("request-profiling"));
        verify(mShellCommand).requestProfiling(any());
        verify(mService, never())
                .requestProfilingInternal(
                        anyInt(),
                        any(),
                        anyString(),
                        anyLong(),
                        anyLong(),
                        anyString(),
                        anyInt(),
                        anyLong());
    }

    @Test
    public void testRequestProfiling_withSources_invalidSource() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        when(mPackageManager.getPackageUid(eq("com.example.app"), anyInt())).thenReturn(12345);

        assertWithMessage("request-profiling command exit code with invalid source")
                .that(
                        executeCommand(
                                new String[] {
                                    "request-profiling",
                                    "4",
                                    "com.example.app",
                                    "--sources",
                                    "invalid_source"
                                }))
                .isEqualTo(-1);

        verify(mShellCommand).onCommand(eq("request-profiling"));
        verify(mShellCommand).requestProfiling(any());
        verify(mService, never())
                .requestProfilingInternal(
                        anyInt(),
                        any(),
                        anyString(),
                        anyLong(),
                        anyLong(),
                        anyString(),
                        anyInt(),
                        anyLong());
    }

    @Test
    public void testClearQueue() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();

        assertThat(executeCommand(new String[] {"clear-queue"})).isEqualTo(0);

        verify(mShellCommand).onCommand(eq("clear-queue"));
        verify(mShellCommand).clearQueue(any());
        verify(mService).clearPendingProfilingResultStore();
    }

    @Test
    public void testEnableLogs() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();
        doNothing().when(mShellCommand).setLogsEnabled(anyBoolean());

        // Test enable true
        assertThat(executeCommand(new String[] {"enable-logs", "true"})).isEqualTo(0);
        verify(mShellCommand).setLogsEnabled(true);

        // Test enable false
        assertThat(executeCommand(new String[] {"enable-logs", "false"})).isEqualTo(0);
        verify(mShellCommand).setLogsEnabled(false);

        // Test invalid argument
        assertThat(executeCommand(new String[] {"enable-logs", "invalid_value"})).isEqualTo(-1);
        verify(mShellCommand, times(2)).setLogsEnabled(anyBoolean());
    }

    @Test
    public void testEnableLongDumpsys() throws Exception {
        doReturn(Process.ROOT_UID).when(mShellCommand).getCallingUid();

        // Test enable true
        assertThat(executeCommand(new String[] {"enable-long-dumpsys", "true"})).isEqualTo(0);
        verify(mService).setLongDumpsysEnabled(true);

        // Test enable false
        assertThat(executeCommand(new String[] {"enable-long-dumpsys", "false"})).isEqualTo(0);
        verify(mService).setLongDumpsysEnabled(false);

        // Test invalid argument
        assertThat(executeCommand(new String[] {"enable-long-dumpsys", "invalid_value"}))
                .isEqualTo(-1);
        verify(mService, times(2)).setLongDumpsysEnabled(anyBoolean());
    }

    private int executeCommand(String[] args) {
        return mShellCommand.exec(mBinder, mMockIn, mMockOut, mMockErr, args);
    }
}
