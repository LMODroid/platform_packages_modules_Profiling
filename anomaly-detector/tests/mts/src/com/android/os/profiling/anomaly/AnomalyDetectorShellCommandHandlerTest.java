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

package com.android.os.profiling.anomaly;

import static com.android.os.profiling.anomaly.AnomalyDetectorService.FULL_BINDER_SPAM_DETECTION_CONFIG_FILE_NAME;
import static com.android.os.profiling.anomaly.AnomalyDetectorShellCommandHandler.ATOMS_COMMAND;
import static com.android.os.profiling.anomaly.AnomalyDetectorShellCommandHandler.DISABLE_RATE_LIMITER;
import static com.android.os.profiling.anomaly.AnomalyDetectorShellCommandHandler.ENABLE_RATE_LIMITER;
import static com.android.os.profiling.anomaly.AnomalyDetectorShellCommandHandler.FLUSH_COMMAND;
import static com.android.os.profiling.anomaly.AnomalyDetectorShellCommandHandler.FULL_BINDER_SPAM_DETECTION;
import static com.android.os.profiling.anomaly.AnomalyDetectorShellCommandHandler.RATE_LIMITER_COMMAND;
import static com.android.os.profiling.anomaly.AnomalyDetectorShellCommandHandler.STOP_ENABLING;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.TruthJUnit.assume;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import android.os.Binder;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.os.profiling.anomaly.beta.flags.Flags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.os.profiling.anomaly.internal.StatsdWrapper;
import com.android.os.profiling.anomaly.ratelimiter.ProfilingRateLimiter;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Tests for {@link AnomalyDetectorShellCommandHandler}. */
@RunWith(AndroidJUnit4.class)
public final class AnomalyDetectorShellCommandHandlerTest {
    @Rule public final TemporaryFolder mTemporaryFolder = new TemporaryFolder();
    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();
    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Mock private Binder mBinder;
    @Mock private ProfilingRateLimiter mRateLimiter;

    private AnomalyDetectorShellCommandHandler mShellCommandHandler;

    @Before
    public void setUp() {
        mSetFlagsRule.enableFlags(Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE);
        StatsdWrapper.resetForTesting();
        StatsdWrapper.setSkipNativeForTesting(true);
        mShellCommandHandler =
                new AnomalyDetectorShellCommandHandler(
                        mTemporaryFolder.getRoot().toPath(), mRateLimiter);
    }

    @After
    public void tearDown() {
        StatsdWrapper.resetForTesting();
    }

    @Test
    public void enableFullBinderSpamDetection_configFileInPlace() {
        assertThat(executeCommand(new String[] {FULL_BINDER_SPAM_DETECTION})).isEqualTo(0);
        assertThat(
                        Files.exists(
                                mTemporaryFolder
                                        .getRoot()
                                        .toPath()
                                        .resolve(FULL_BINDER_SPAM_DETECTION_CONFIG_FILE_NAME)))
                .isTrue();
    }

    @Test
    public void enableFullBinderSpamDetection_twice_configFileInPlace() {
        assume().that(executeCommand(new String[] {FULL_BINDER_SPAM_DETECTION})).isEqualTo(0);

        assertThat(executeCommand(new String[] {FULL_BINDER_SPAM_DETECTION})).isEqualTo(0);
        assertThat(
                        Files.exists(
                                mTemporaryFolder
                                        .getRoot()
                                        .toPath()
                                        .resolve(FULL_BINDER_SPAM_DETECTION_CONFIG_FILE_NAME)))
                .isTrue();
    }

    @Test
    public void stopEnablingFullBinderSpamDetection_configFileIsRemoved() {
        assume().that(executeCommand(new String[] {FULL_BINDER_SPAM_DETECTION})).isEqualTo(0);

        assertThat(executeCommand(new String[] {FULL_BINDER_SPAM_DETECTION, STOP_ENABLING}))
                .isEqualTo(0);
        assertThat(
                        Files.exists(
                                mTemporaryFolder
                                        .getRoot()
                                        .toPath()
                                        .resolve(FULL_BINDER_SPAM_DETECTION_CONFIG_FILE_NAME)))
                .isFalse();
    }

    @Test
    public void stopEnablingFullBinderSpamDetection_configFileNotExists() {
        assume().that(
                        Files.exists(
                                mTemporaryFolder
                                        .getRoot()
                                        .toPath()
                                        .resolve(FULL_BINDER_SPAM_DETECTION_CONFIG_FILE_NAME)))
                .isFalse();

        assertThat(executeCommand(new String[] {FULL_BINDER_SPAM_DETECTION, STOP_ENABLING}))
                .isEqualTo(0);
    }

    @Test
    public void disableRateLimiter_callsRateLimiterSetRateLimiterEnabledWithFalse() {
        assertThat(executeCommand(new String[] {RATE_LIMITER_COMMAND, DISABLE_RATE_LIMITER}))
                .isEqualTo(0);
        verify(mRateLimiter).setRateLimiterEnabled(false);
    }

    @Test
    public void enableRateLimiter_callsRateLimiterSetRateLimiterEnabledWithTrue() {
        assertThat(executeCommand(new String[] {RATE_LIMITER_COMMAND, ENABLE_RATE_LIMITER}))
                .isEqualTo(0);
        verify(mRateLimiter).setRateLimiterEnabled(true);
    }

    @Test
    public void rateLimiter_noOption_returnsError() {
        assertThat(executeCommand(new String[] {RATE_LIMITER_COMMAND})).isEqualTo(-1);
        verify(mRateLimiter, never()).setRateLimiterEnabled(anyBoolean());
    }

    @Test
    public void rateLimiter_invalidOption_returnsError() {
        assertThat(executeCommand(new String[] {RATE_LIMITER_COMMAND, "--invalid"})).isEqualTo(-1);
        verify(mRateLimiter, never()).setRateLimiterEnabled(anyBoolean());
    }

    @Test
    public void flush_callsStatsdWrapperFlush() {
        StatsdWrapper.SubscriptionInfo config = new StatsdWrapper.SubscriptionInfo(new HashMap<>());
        StatsdWrapper.updateSubscription(config);
        assertThat(executeCommand(new String[] {FLUSH_COMMAND})).isEqualTo(0);
    }

    @Test
    public void atoms_invalidId_returnsError() {
        assertThat(executeCommand(new String[] {ATOMS_COMMAND, "invalid"})).isEqualTo(-1);
    }

    @Test
    public void atoms_emptyList_callsRemoveAllAtoms() {
        StatsdWrapper.SubscriptionInfo config = new StatsdWrapper.SubscriptionInfo(new HashMap<>());
        StatsdWrapper.updateSubscription(config);
        assertThat(executeCommand(new String[] {ATOMS_COMMAND})).isEqualTo(0);
        assertThat(StatsdWrapper.getActiveConfigForTesting()).isNull();
    }

    @Test
    public void help_runsSuccessfully() {
        StringBuilder out = new StringBuilder();
        StringBuilder err = new StringBuilder();
        int result = executeCommand(new String[] {"help"}, out, err);
        assertThat(result).isEqualTo(-1);
        assertThat(out.toString()).contains("Anomaly Detector");
        assertThat(err.toString()).isEmpty();
    }

    @Test
    public void atoms_stats_runsSuccessfully() {
        Map<Integer, Set<StatsdWrapper.StatsdCallback>> callbacks = new HashMap<>();
        callbacks.put(10009, new HashSet<>());
        StatsdWrapper.SubscriptionInfo config = new StatsdWrapper.SubscriptionInfo(callbacks);
        StatsdWrapper.updateSubscription(config);

        assertThat(executeCommand(new String[] {ATOMS_COMMAND, "--stats"})).isEqualTo(0);
    }

    @Test
    public void atoms_withValidIds_interrupted() throws Exception {
        final int[] result = new int[1];
        Thread thread =
                new Thread(
                        () -> {
                            result[0] = executeCommand(new String[] {ATOMS_COMMAND, "10009"});
                        });

        CountDownLatch latch = new CountDownLatch(1);
        StatsdWrapper.OnSubscriptionUpdatedListener listener =
                activeConfig -> {
                    if (activeConfig != null) {
                        latch.countDown();
                    }
                };
        StatsdWrapper.addOnSubscriptionUpdatedListener(listener);
        try {
            if (StatsdWrapper.getActiveConfigForTesting() != null) {
                latch.countDown();
            }
            thread.start();
            assertThat(latch.await(2000, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            StatsdWrapper.removeOnSubscriptionUpdatedListener(listener);
        }
        StatsdWrapper.SubscriptionInfo activeSub = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeSub).isNotNull();

        // Trigger the callback manually to cover callback and "Atom received" path
        Set<StatsdWrapper.StatsdCallback> callbacks = activeSub.callbacks.get(10009);
        assertThat(callbacks).isNotNull();
        for (StatsdWrapper.StatsdCallback cb : callbacks) {
            cb.onAtom(10009, null);
        }

        // Wait a bit to let it process
        SystemClock.sleep(100);

        thread.interrupt();
        thread.join(2000);

        assertThat(thread.isAlive()).isFalse();
        assertThat(result[0]).isEqualTo(0);
        assertThat(StatsdWrapper.getActiveConfigForTesting()).isNull();
    }

    private int executeCommand(String[] args) {
        return executeCommand(args, null, null);
    }

    private int executeCommand(String[] args, StringBuilder outStr, StringBuilder errStr) {
        ParcelFileDescriptor[] inPipe = null;
        ParcelFileDescriptor[] outPipe = null;
        ParcelFileDescriptor[] errPipe = null;
        try {
            inPipe = ParcelFileDescriptor.createPipe();
            outPipe = ParcelFileDescriptor.createPipe();
            errPipe = ParcelFileDescriptor.createPipe();

            int result =
                    mShellCommandHandler.exec(
                            mBinder,
                            inPipe[0].getFileDescriptor(),
                            outPipe[1].getFileDescriptor(),
                            errPipe[1].getFileDescriptor(),
                            args);

            // Close write ends to signal EOF to readers
            outPipe[1].close();
            errPipe[1].close();

            if (outStr != null) {
                outStr.append(readFromPfd(outPipe[0]));
            }
            if (errStr != null) {
                errStr.append(readFromPfd(errPipe[0]));
            }
            return result;
        } catch (IOException e) {
            throw new RuntimeException(e);
        } finally {
            closeQuietly(inPipe);
            closeQuietly(outPipe);
            closeQuietly(errPipe);
        }
    }

    @SuppressWarnings("EmptyCatch")
    private void closeQuietly(ParcelFileDescriptor[] pipe) {
        if (pipe != null) {
            try {
                pipe[0].close();
            } catch (IOException ignored) {
                // Safe to ignore on close.
            }
            try {
                pipe[1].close();
            } catch (IOException ignored) {
                // Safe to ignore on close.
            }
        }
    }

    private String readFromPfd(ParcelFileDescriptor pfd) throws IOException {
        try (InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(pfd);
                ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int len;
            while ((len = is.read(buffer)) != -1) {
                baos.write(buffer, 0, len);
            }
            return baos.toString("UTF-8");
        }
    }
}
