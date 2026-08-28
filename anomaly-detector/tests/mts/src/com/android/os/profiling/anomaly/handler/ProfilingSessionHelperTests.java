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

package com.android.os.profiling.anomaly.handler;

import static android.os.ProfilingManager.KEY_DURATION_MS;
import static android.os.ProfilingManager.KEY_SAMPLE_BINDER_ONLY;
import static android.os.ProfilingManager.KEY_SIZE_KB;
import static android.os.ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP;
import static android.os.ProfilingManager.PROFILING_TYPE_STACK_SAMPLING;
import static android.os.ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE;
import static android.os.ProfilingTrigger.TRIGGER_TYPE_ANOMALY;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.os.AnomalyProfilingClient;
import android.os.AnomalyRequestResult;
import android.os.Bundle;
import android.os.ProfilingResult;
import android.os.profiling.anomaly.Rule;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.config.ProfilingConcurrencyConfig;
import com.android.os.profiling.anomaly.ratelimiter.ProfilingRateLimiter;
import com.android.profiling.utils.PerfettoMetadata;

import org.junit.Before;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;

/** Tests for {@link ProfilingSessionHelper} class */
@RunWith(AndroidJUnit4.class)
public class ProfilingSessionHelperTests {
    @org.junit.Rule(order = 0)
    public MockitoRule mMockitoRule = MockitoJUnit.rule();

    @org.junit.Rule(order = 1)
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Mock private AnomalyProfilingClient mAnomalyProfilingManager;
    @Mock private ProfilingRateLimiter mMockProfilingRateLimiter;
    @Mock private ProfilingConcurrencyConfig mMockProfilingConcurrencyConfig;

    private PerfettoMetadata.AnomalyDetails mAnomalyDetails = null;

    private static final int UID = 123;
    private static final int UID_2 = 456;

    private static final String PACKAGE_NAME = "test.package.name";

    private static final String FAKE_CONDITION_TYPE = "FAKE_CONDITION_TYPE";

    private static final String FAKE_INTERFACE_NAME = "fake.interface.name";
    private static final String FAKE_METHOD_NAME = "fakeMethodName";

    private static final String FAKE_RESULT_FILE_NAME = PACKAGE_NAME + ".perfetto-trace";
    private static final String FAKE_RESULT_CONTENT = "TestContent";
    private static final String FAKE_RESULT_TAG = "TestTag";

    private static final long MAX_SESSION_DURATION_MS = 20_000L;

    private static final int CONCURRENT_SESSIONS_LIMIT = 1;

    private static final long ANOMALY_DURATION_MS = 1000L;

    private static final int ANOMALY_TYPE_INDEX =
            Rule.CONDITION_TYPE_BINDER_SPAM.lastIndexOf('.') + 1;
    private static final String EXPECTED_ANOMALY_TYPE =
            Rule.CONDITION_TYPE_BINDER_SPAM.substring(ANOMALY_TYPE_INDEX);

    private ProfilingSessionHelper mProfilingSessionHelper;

    @Before
    public void setUp() throws Exception {
        doNothing().when(mAnomalyProfilingManager).registerCallback(any(Consumer.class));
        mAnomalyDetails =
                PerfettoMetadata.AnomalyDetails.ofBinderSpam(
                        FAKE_INTERFACE_NAME, FAKE_METHOD_NAME, 1.0, 2.0);
        mProfilingSessionHelper =
                new ProfilingSessionHelper(
                        mAnomalyProfilingManager,
                        r -> r.run());
        when(mMockProfilingRateLimiter.isRequestAllowed(anyInt(), any(), any())).thenReturn(true);
        when(mMockProfilingConcurrencyConfig.getDeviceMaxConcurrentSessions())
                .thenReturn(CONCURRENT_SESSIONS_LIMIT);
        when(mAnomalyProfilingManager.collectAnomalyProfile(
                        anyInt(), any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(UUID.randomUUID());
    }

    @Test
    public void requestProfiling_shouldStartOrAccept() {
        Bundle sessionParams = new Bundle();
        sessionParams.putBoolean(KEY_SAMPLE_BINDER_ONLY, true);
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager)
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_STACK_SAMPLING),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        Bundle capturedBundle = bundleArgumentCaptor.getValue();
        assertThat(capturedBundle.getBoolean(KEY_SAMPLE_BINDER_ONLY)).isTrue();
    }

    @Test
    public void requestProfiling_Session_aSecondTimeForTheSameUid_shouldMarkSessionAcceptable() {
        Bundle sessionParams = new Bundle();
        sessionParams.putBoolean(KEY_SAMPLE_BINDER_ONLY, true);
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID).shouldAccept())
                .isFalse();

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager, times(1))
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_STACK_SAMPLING),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID)).isNotNull();
        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID).shouldAccept())
                .isTrue();
    }

    @Test
    public void requestProfiling_ongoingSessionForTheSameUid_updateSessionInfoCorrectly()
                throws Exception {
        Bundle sessionParams = new Bundle();
        sessionParams.putBoolean(KEY_SAMPLE_BINDER_ONLY, true);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);
        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        ProfilingSessionHelper.SessionInfo sessionInfo =
                mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID);
        assertThat(sessionInfo).isNotNull();
        assertThat(sessionInfo.shouldAccept()).isTrue();
        String actualPerfettoMetadataString = sessionInfo.perfettoMetadata().toString();
        assertThat(actualPerfettoMetadataString).contains(String.valueOf(UID));
        assertThat(actualPerfettoMetadataString).contains(PACKAGE_NAME);
        assertThat(actualPerfettoMetadataString).contains(EXPECTED_ANOMALY_TYPE);
        assertThat(actualPerfettoMetadataString).contains(FAKE_INTERFACE_NAME);
        assertThat(actualPerfettoMetadataString).contains(FAKE_METHOD_NAME);
    }

    @Test
    public void requestProfiling_withNullAnomalyDetails_shouldStartSuccessfully() {
        Bundle sessionParams = new Bundle();
        sessionParams.putBoolean(KEY_SAMPLE_BINDER_ONLY, true);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_SYSTEM_TRACE,
                Rule.CONDITION_TYPE_FLEXIBLE_RULE,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                /* anomalyDetails= */ null,
                /* anomalyDurationMillis= */ 0L,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager)
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_SYSTEM_TRACE),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        any());
        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID)).isNotNull();
    }

    @Test
    public void requestProfiling_Session_whenNotBinderSpam_shouldMarkSessionAcceptable() {
        Bundle sessionParams = new Bundle();
        sessionParams.putBoolean(KEY_SAMPLE_BINDER_ONLY, true);
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                FAKE_CONDITION_TYPE,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager, times(1))
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_STACK_SAMPLING),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID)).isNotNull();
        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID).shouldAccept())
                .isTrue();
    }

    @Test
    public void updateOngoingSessionInfo_withMatchingConditionType_updatesSessionInfo() {
        UUID sessionId = new UUID(1L, 2L);
        PerfettoMetadata metadata = new PerfettoMetadata();
        Instant startTime = Instant.ofEpochMilli(System.currentTimeMillis());
        ProfilingSessionHelper.SessionInfo initialSessionInfo =
                new ProfilingSessionHelper.SessionInfo(
                        sessionId,
                        UID,
                        PACKAGE_NAME,
                        Rule.CONDITION_TYPE_BINDER_SPAM,
                        startTime,
                        /* result= */ null,
                        /* shouldAccept= */ false,
                        metadata);
        mProfilingSessionHelper.mUidSessionInfoSparseArray.put(UID, initialSessionInfo);

        mProfilingSessionHelper.updateOngoingSessionInfo(
                UID,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                PACKAGE_NAME,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        ProfilingSessionHelper.SessionInfo updatedSessionInfo =
                mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID);
        assertThat(updatedSessionInfo.shouldAccept()).isTrue();
        String actualPerfettoMetadataString = updatedSessionInfo.perfettoMetadata().toString();
        assertThat(actualPerfettoMetadataString).contains(String.valueOf(UID));
        assertThat(actualPerfettoMetadataString).contains(PACKAGE_NAME);
        assertThat(actualPerfettoMetadataString).contains(EXPECTED_ANOMALY_TYPE);
        assertThat(actualPerfettoMetadataString).contains(FAKE_INTERFACE_NAME);
        assertThat(actualPerfettoMetadataString).contains(FAKE_METHOD_NAME);
    }

    @Test
    public void updateOngoingSessionInfo_withMismatchedConditionType_doesNotUpdateSessionInfo() {
        UUID sessionId = new UUID(1L, 2L);
        PerfettoMetadata metadata = new PerfettoMetadata();
        Instant startTime = Instant.ofEpochMilli(System.currentTimeMillis());
        ProfilingSessionHelper.SessionInfo initialSessionInfo =
                new ProfilingSessionHelper.SessionInfo(
                        sessionId,
                        UID,
                        PACKAGE_NAME,
                        Rule.CONDITION_TYPE_BINDER_SPAM,
                        startTime,
                        /* result= */ null,
                        /* shouldAccept= */ false,
                        metadata);
        mProfilingSessionHelper.mUidSessionInfoSparseArray.put(UID, initialSessionInfo);

        mProfilingSessionHelper.updateOngoingSessionInfo(
                UID,
                FAKE_CONDITION_TYPE,
                PACKAGE_NAME,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        ProfilingSessionHelper.SessionInfo updatedSessionInfo =
                mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID);
        assertThat(updatedSessionInfo.shouldAccept()).isFalse();
        String actualPerfettoMetadataString = updatedSessionInfo.perfettoMetadata().toString();
        assertThat(actualPerfettoMetadataString).doesNotContain(String.valueOf(UID));
        assertThat(actualPerfettoMetadataString).doesNotContain(PACKAGE_NAME);
        assertThat(actualPerfettoMetadataString).doesNotContain(EXPECTED_ANOMALY_TYPE);
        assertThat(actualPerfettoMetadataString).doesNotContain(FAKE_INTERFACE_NAME);
        assertThat(actualPerfettoMetadataString).doesNotContain(FAKE_METHOD_NAME);
    }

    @Test
    public void updateOngoingSessionInfo_noOngoingSession_doesNothing() {
        mProfilingSessionHelper.updateOngoingSessionInfo(
                UID,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                PACKAGE_NAME,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID)).isNull();
    }

    @Test
    public void handleSessionResult_shouldRemoveSessionInfo() {
        Bundle sessionParams = new Bundle();
        sessionParams.putBoolean(KEY_SAMPLE_BINDER_ONLY, true);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);
        mProfilingSessionHelper.handleSessionResult(
                new AnomalyRequestResult(
                        new UUID(789L, 456L),
                        UID,
                        ProfilingResult.ERROR_NONE,
                        FAKE_RESULT_FILE_NAME,
                        FAKE_RESULT_TAG,
                        TRIGGER_TYPE_ANOMALY));

        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.contains(UID)).isFalse();
    }

    @Test
    public void handleSessionResult_shouldSendAnomalyProfile() throws Exception {
        File fakeResultFile = temporaryFolder.newFile(FAKE_RESULT_FILE_NAME);
        fakeResultFile.createNewFile();
        fakeResultFile.setReadable(true);
        try (FileOutputStream fos = new FileOutputStream(fakeResultFile)) {
            fos.write(FAKE_RESULT_CONTENT.getBytes(StandardCharsets.UTF_8));
        }
        Bundle sessionParams = new Bundle();
        sessionParams.putBoolean(KEY_SAMPLE_BINDER_ONLY, true);
        String binderSpamConditionType =
                Rule.CONDITION_TYPE_BINDER_SPAM.substring(
                        Rule.CONDITION_TYPE_BINDER_SPAM.lastIndexOf('.') + 1);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);
        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);
        mProfilingSessionHelper.handleSessionResult(
                new AnomalyRequestResult(
                        new UUID(789L, 456L),
                        UID,
                        ProfilingResult.ERROR_NONE,
                        fakeResultFile.getAbsolutePath(),
                        FAKE_RESULT_TAG,
                        TRIGGER_TYPE_ANOMALY));

        ArgumentCaptor<String> stringArgumentCaptor = ArgumentCaptor.forClass(String.class);
        verify(mAnomalyProfilingManager)
                .sendAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(TRIGGER_TYPE_ANOMALY),
                        eq(binderSpamConditionType),
                        stringArgumentCaptor.capture());
        assertThat(stringArgumentCaptor.getValue())
                .isEqualTo(FAKE_RESULT_FILE_NAME + "-metadata.zip");
        assertThat(stringArgumentCaptor.getValue()).doesNotContain("/");
    }

    @Test
    public void requestProfiling_rateLimited_shouldNotStartProfiling() {
        when(mMockProfilingRateLimiter.isRequestAllowed(anyInt(), any(), any())).thenReturn(false);

        Bundle sessionParams = new Bundle();
        sessionParams.putBoolean(KEY_SAMPLE_BINDER_ONLY, true);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager, never())
                .collectAnomalyProfile(anyInt(), any(), anyInt(), anyInt(), any(), any());
    }

    @Test
    public void requestProfiling_concurrencyLimitReached_shouldNotStartProfiling() {
        when(mMockProfilingConcurrencyConfig.getDeviceMaxConcurrentSessions())
                .thenReturn(CONCURRENT_SESSIONS_LIMIT);

        // Start one session, which should succeed.
        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                new Bundle(),
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager, times(1))
                .collectAnomalyProfile(anyInt(), any(), anyInt(), anyInt(), any(), any());

        // Attempt to start a second session, which should be denied due to the concurrency limit.
        mProfilingSessionHelper.requestProfiling(
                UID_2,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                new Bundle(),
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        // Verify that collectAnomalyProfile was not called a second time.
        verify(mAnomalyProfilingManager, times(1))
                .collectAnomalyProfile(anyInt(), any(), anyInt(), anyInt(), any(), any());
    }

    @Test
    public void publicConstructor_initializesCorrectly() {
        ProfilingSessionHelper helper = new ProfilingSessionHelper();
        assertThat(helper).isNotNull();
    }

    @Test
    public void handleSessionResult_unknownUid_ignored() {
        // Map is empty
        AnomalyRequestResult result = new AnomalyRequestResult(
                UUID.randomUUID(),
                UID,
                ProfilingResult.ERROR_NONE,
                FAKE_RESULT_FILE_NAME,
                FAKE_RESULT_TAG,
                TRIGGER_TYPE_ANOMALY);

        // Should log error and return early without crashing
        mProfilingSessionHelper.handleSessionResult(result);

        verify(mAnomalyProfilingManager, never())
                .sendAnomalyProfile(anyInt(), any(), anyInt(), any(), any());
    }

    @Test
    public void handleSessionResult_withProfilingError_doesNotSendProfile() throws Exception {
        // Start a session that should be accepted
        // (not Binder Spam, to make shouldAccept = true initially)
        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                new Bundle(),
                PROFILING_TYPE_STACK_SAMPLING,
                FAKE_CONDITION_TYPE, // shouldAccept = true
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        AnomalyRequestResult errorResult = new AnomalyRequestResult(
                UUID.randomUUID(),
                UID,
                ProfilingResult.ERROR_UNKNOWN, // ERROR
                FAKE_RESULT_FILE_NAME,
                FAKE_RESULT_TAG,
                TRIGGER_TYPE_ANOMALY);

        mProfilingSessionHelper.handleSessionResult(errorResult);

        // Verify session info is removed
        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.contains(UID)).isFalse();
        // Verify profile is NOT sent
        verify(mAnomalyProfilingManager, never())
                .sendAnomalyProfile(anyInt(), any(), anyInt(), any(), any());
    }

    @Test
    public void handleSessionResult_notAccepted_doesNotSendProfile() throws Exception {
        File fakeResultFile = temporaryFolder.newFile(FAKE_RESULT_FILE_NAME);

        // Start a session that is NOT accepted
        // (Binder Spam, single request -> shouldAccept = false)
        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                new Bundle(),
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM, // shouldAccept = false
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        AnomalyRequestResult result = new AnomalyRequestResult(
                UUID.randomUUID(),
                UID,
                ProfilingResult.ERROR_NONE,
                fakeResultFile.getAbsolutePath(),
                FAKE_RESULT_TAG,
                TRIGGER_TYPE_ANOMALY);

        mProfilingSessionHelper.handleSessionResult(result);

        // Verify session info is removed
        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.contains(UID)).isFalse();
        // Verify profile is NOT sent because shouldAccept was false
        verify(mAnomalyProfilingManager, never())
                .sendAnomalyProfile(anyInt(), any(), anyInt(), any(), any());
    }

    @Test
    public void requestProfiling_failedToStart_doesNotRecordSession() {
        // Mock collectAnomalyProfile to return null
        when(mAnomalyProfilingManager.collectAnomalyProfile(
                anyInt(), any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(null);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                new Bundle(),
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        // Verify session was NOT added to the map
        assertThat(mProfilingSessionHelper.mUidSessionInfoSparseArray.contains(UID)).isFalse();
    }

    @Test
    public void updateOngoingSessionInfo_metadataJSONException_notCrash_MarksAcceptable()
            throws Exception {
        PerfettoMetadata mockMetadata = mock(PerfettoMetadata.class);
        // Mock addAnomaly to throw JSONException
        doThrow(new org.json.JSONException("Test JSON exception"))
                .when(mockMetadata).addAnomaly(anyInt(), any(), anyLong(), anyLong(), any(), any());

        UUID sessionId = new UUID(1L, 2L);
        Instant startTime = Instant.ofEpochMilli(System.currentTimeMillis());
        ProfilingSessionHelper.SessionInfo initialSessionInfo =
                new ProfilingSessionHelper.SessionInfo(
                        sessionId,
                        UID,
                        PACKAGE_NAME,
                        Rule.CONDITION_TYPE_BINDER_SPAM,
                        startTime,
                        /* result= */ null,
                        /* shouldAccept= */ false,
                        mockMetadata);
        mProfilingSessionHelper.mUidSessionInfoSparseArray.put(UID, initialSessionInfo);

        // This should catch JSONException, log it, and still proceed to mark the session acceptable
        mProfilingSessionHelper.updateOngoingSessionInfo(
                UID,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                PACKAGE_NAME,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        ProfilingSessionHelper.SessionInfo updatedSessionInfo =
                mProfilingSessionHelper.mUidSessionInfoSparseArray.get(UID);
        assertThat(updatedSessionInfo.shouldAccept()).isTrue();
    }

    @Test
    public void requestProfiling_withJavaHeapDump_doesNotIncludeDurationMs() {
        Bundle sessionParams = new Bundle();
        sessionParams.putInt(KEY_SIZE_KB, 1024);
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_JAVA_HEAP_DUMP,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager)
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_JAVA_HEAP_DUMP),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        Bundle capturedBundle = bundleArgumentCaptor.getValue();
        assertThat(capturedBundle.containsKey(KEY_DURATION_MS)).isFalse();
        assertThat(capturedBundle.getInt(KEY_SIZE_KB)).isEqualTo(1024);
    }

    @Test
    public void requestProfiling_withJavaHeapDumpAndDurationInSessionParams_removesDurationMs() {
        Bundle sessionParams = new Bundle();
        sessionParams.putLong(KEY_DURATION_MS, 5000L);
        sessionParams.putInt(KEY_SIZE_KB, 2048);
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_JAVA_HEAP_DUMP,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager)
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_JAVA_HEAP_DUMP),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        Bundle capturedBundle = bundleArgumentCaptor.getValue();
        assertThat(capturedBundle.containsKey(KEY_DURATION_MS)).isFalse();
        assertThat(capturedBundle.getInt(KEY_SIZE_KB)).isEqualTo(2048);
    }

    @Test
    public void requestProfiling_nullSessionParams_handlesNullCorrectly() {
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                /* sessionParams= */ null,
                PROFILING_TYPE_JAVA_HEAP_DUMP,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager)
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_JAVA_HEAP_DUMP),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        assertThat(bundleArgumentCaptor.getValue().containsKey(KEY_DURATION_MS)).isFalse();
    }

    @Test
    public void requestProfiling_nullSessionParams_forNonHeapDump_insertsDefaultDuration() {
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                /* sessionParams= */ null,
                PROFILING_TYPE_SYSTEM_TRACE,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager)
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_SYSTEM_TRACE),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        Bundle capturedBundle = bundleArgumentCaptor.getValue();
        assertThat(capturedBundle.getInt(KEY_DURATION_MS)).isEqualTo((int) MAX_SESSION_DURATION_MS);
    }

    @Test
    public void requestProfiling_nonHeapDump_allowsSessionParamsToOverrideDurationMs() {
        Bundle sessionParams = new Bundle();
        sessionParams.putLong(KEY_DURATION_MS, 30000L);
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager)
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_STACK_SAMPLING),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        Bundle capturedBundle = bundleArgumentCaptor.getValue();
        assertThat(capturedBundle.getInt(KEY_DURATION_MS)).isEqualTo(30000);
    }

    @Test
    public void requestProfiling_nonHeapDump_preservesPreExistingIntegerDurationMs() {
        Bundle sessionParams = new Bundle();
        sessionParams.putInt(KEY_DURATION_MS, 15000);
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager)
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_STACK_SAMPLING),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        Bundle capturedBundle = bundleArgumentCaptor.getValue();
        assertThat(capturedBundle.getInt(KEY_DURATION_MS)).isEqualTo(15000);
    }

    @Test
    public void requestProfiling_sessionParamsDurationExceedsMaxInt_clampsToIntegerMax() {
        Bundle sessionParams = new Bundle();
        sessionParams.putLong(KEY_DURATION_MS, (long) Integer.MAX_VALUE + 1000L);
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                MAX_SESSION_DURATION_MS,
                sessionParams,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager)
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_STACK_SAMPLING),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        Bundle capturedBundle = bundleArgumentCaptor.getValue();
        assertThat(capturedBundle.getInt(KEY_DURATION_MS)).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    public void requestProfiling_maxSessionDurationExceedsMaxInt_clampsToIntegerMax() {
        ArgumentCaptor<Bundle> bundleArgumentCaptor = ArgumentCaptor.forClass(Bundle.class);

        mProfilingSessionHelper.requestProfiling(
                UID,
                PACKAGE_NAME,
                (long) Integer.MAX_VALUE + 5000L,
                /* sessionParams= */ null,
                PROFILING_TYPE_STACK_SAMPLING,
                Rule.CONDITION_TYPE_BINDER_SPAM,
                mMockProfilingRateLimiter,
                /* signature= */ null,
                mMockProfilingConcurrencyConfig,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                /* ruleName= */ null);

        verify(mAnomalyProfilingManager)
                .collectAnomalyProfile(
                        eq(UID),
                        eq(PACKAGE_NAME),
                        eq(PROFILING_TYPE_STACK_SAMPLING),
                        eq(TRIGGER_TYPE_ANOMALY),
                        isNull(),
                        bundleArgumentCaptor.capture());
        Bundle capturedBundle = bundleArgumentCaptor.getValue();
        assertThat(capturedBundle.getInt(KEY_DURATION_MS)).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    public void updateOngoingSessionInfo_flexibleRule_usesRuleName() {
        ProfilingSessionHelper.SessionInfo sessionInfo =
                new ProfilingSessionHelper.SessionInfo(
                        UUID.randomUUID(),
                        UID,
                        PACKAGE_NAME,
                        Rule.CONDITION_TYPE_FLEXIBLE_RULE,
                        Instant.ofEpochMilli(System.currentTimeMillis()),
                        /* result= */ null,
                        /* shouldAccept= */ false,
                        new PerfettoMetadata());
        mProfilingSessionHelper.mUidSessionInfoSparseArray.put(UID, sessionInfo);

        mProfilingSessionHelper.updateOngoingSessionInfo(
                UID,
                Rule.CONDITION_TYPE_FLEXIBLE_RULE,
                PACKAGE_NAME,
                mAnomalyDetails,
                ANOMALY_DURATION_MS,
                "BroadcastSpamDetection");

        assertThat(sessionInfo.perfettoMetadata().toString())
                .contains("\"highlight_reason\":\"BroadcastSpamDetection\"");
    }

    @Test
    public void updateOngoingSessionInfo_flexibleRule_emptyOrNullRuleName_defaultsToAnomaly() {
        for (String ruleName : new String[] {null, "", "   "}) {
            ProfilingSessionHelper.SessionInfo sessionInfo =
                    new ProfilingSessionHelper.SessionInfo(
                            UUID.randomUUID(),
                            UID,
                            PACKAGE_NAME,
                            Rule.CONDITION_TYPE_FLEXIBLE_RULE,
                            Instant.ofEpochMilli(System.currentTimeMillis()),
                            /* result= */ null,
                            /* shouldAccept= */ false,
                            new PerfettoMetadata());
            mProfilingSessionHelper.mUidSessionInfoSparseArray.put(UID, sessionInfo);

            mProfilingSessionHelper.updateOngoingSessionInfo(
                    UID,
                    Rule.CONDITION_TYPE_FLEXIBLE_RULE,
                    PACKAGE_NAME,
                    mAnomalyDetails,
                    ANOMALY_DURATION_MS,
                    ruleName);

            assertThat(sessionInfo.perfettoMetadata().toString())
                    .contains(
                            "\"highlight_reason\":\""
                                    + ProfilingSessionHelper
                                            .DEFAULT_FLEXIBLE_RULE_HIGHLIGHT_REASON
                                    + "\"");
        }
    }

    @Test
    public void updateOngoingSessionInfo_nullAnomalyDetails_recordsEmptyDetailsInMetadata() {
        ProfilingSessionHelper.SessionInfo sessionInfo =
                new ProfilingSessionHelper.SessionInfo(
                        UUID.randomUUID(),
                        UID,
                        PACKAGE_NAME,
                        Rule.CONDITION_TYPE_FLEXIBLE_RULE,
                        Instant.ofEpochMilli(System.currentTimeMillis()),
                        /* result= */ null,
                        /* shouldAccept= */ false,
                        new PerfettoMetadata());
        mProfilingSessionHelper.mUidSessionInfoSparseArray.put(UID, sessionInfo);

        mProfilingSessionHelper.updateOngoingSessionInfo(
                UID,
                Rule.CONDITION_TYPE_FLEXIBLE_RULE,
                PACKAGE_NAME,
                /* anomalyDetails= */ null,
                ANOMALY_DURATION_MS,
                "PendingBroadcastSpamDetection");

        assertThat(sessionInfo.perfettoMetadata().toString())
                .contains("\"highlight_reason\":\"PendingBroadcastSpamDetection\"");
        assertThat(sessionInfo.perfettoMetadata().toString())
                .contains("\"anomaly_details\":{}");
    }
}
