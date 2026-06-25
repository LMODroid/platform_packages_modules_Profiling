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

package com.android.os.profiling.anomaly.internal;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import android.os.Bundle;
import android.os.OutcomeReceiver;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.collector.FlexibleConfig;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.SignalCollectorConfig;
import com.android.os.profiling.anomaly.collector.SignalCollectorData;
import com.android.os.profiling.anomaly.collector.SubscriptionId;
import com.android.os.profiling.anomaly.core.SignalTypeId;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Tests for {@link SignalCollectorRegistryImpl}. */
@RunWith(AndroidJUnit4.class)
public final class SignalCollectorRegistryImplTests {
    private static final int TIMEOUT_MS = 1000;
    @Rule public MockitoRule mMockitoRule = MockitoJUnit.rule();

    @Mock private SignalCollector<TestConfig, TestData> mTestCollector;
    @Mock private SignalCollector<AnotherConfig, AnotherData> mAnotherTestCollector;
    @Mock private SignalCollector<FlexibleConfig, FlexibleData> mMockCollector;
    @Mock private Consumer<SignalTypeId> mCallback;

    private SignalCollectorRegistryImpl mRegistry;
    private Executor mExecutor;

    // Stub classes for strong typing in tests
    private static final class TestConfig implements SignalCollectorConfig {}

    private static final class TestData implements SignalCollectorData {}

    private static final class AnotherConfig implements SignalCollectorConfig {}

    private static final class AnotherData implements SignalCollectorData {}

    @Before
    public void setUp() {
        mRegistry = new SignalCollectorRegistryImpl();
        mExecutor = Runnable::run; // Direct executor
    }

    @Test
    public void registerSignalCollector_success() {
        mRegistry.registerSignalCollector(TestConfig.class, TestData.class, mTestCollector);
        SignalCollector<TestConfig, TestData> retrieved =
                mRegistry.getSignalCollector(TestConfig.class, TestData.class);
        assertThat(retrieved).isEqualTo(mTestCollector);
    }

    @Test
    public void registerSignalCollector_duplicate_throwsException() {
        mRegistry.registerSignalCollector(TestConfig.class, TestData.class, mTestCollector);
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        mRegistry.registerSignalCollector(
                                TestConfig.class, TestData.class, mTestCollector));
    }

    @Test
    public void registerSignalCollector_nullArgs_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.registerSignalCollector(null, TestData.class, mTestCollector));
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.registerSignalCollector(TestConfig.class, null, mTestCollector));
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.registerSignalCollector(TestConfig.class, TestData.class, null));
    }

    @Test
    public void unregisterSignalCollector_success() {
        mRegistry.registerSignalCollector(TestConfig.class, TestData.class, mTestCollector);
        mRegistry.unregisterSignalCollector(TestConfig.class, TestData.class);
        SignalCollector<TestConfig, TestData> retrieved =
                mRegistry.getSignalCollector(TestConfig.class, TestData.class);
        assertThat(retrieved).isNull();
    }

    @Test
    public void unregisterSignalCollector_notFound_doesNotThrow() {
        // Unregistering a non-existent collector should not throw an exception.
        mRegistry.unregisterSignalCollector(TestConfig.class, TestData.class);
    }

    @Test
    public void unregisterSignalCollector_nullArgs_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.unregisterSignalCollector(null, TestData.class));
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.unregisterSignalCollector(TestConfig.class, null));
    }

    @Test
    public void getSignalCollector_notFound_returnsNull() {
        SignalCollector<TestConfig, TestData> retrieved =
                mRegistry.getSignalCollector(TestConfig.class, TestData.class);
        assertThat(retrieved).isNull();
    }

    @Test
    public void getSignalCollector_dataTypeMismatch_returnsNull() {
        mRegistry.registerSignalCollector(TestConfig.class, TestData.class, mTestCollector);
        // Request with a different data type
        SignalCollector<TestConfig, AnotherData> retrieved =
                mRegistry.getSignalCollector(TestConfig.class, AnotherData.class);
        assertThat(retrieved).isNull();
    }

    @Test
    public void addCollectorRegisteredCallback_invokedForExistingCollectors() {
        mRegistry.registerSignalCollector(TestConfig.class, TestData.class, mTestCollector);
        mRegistry.registerSignalCollector(
                AnotherConfig.class, AnotherData.class, mAnotherTestCollector);

        mRegistry.addCollectorRegisteredCallback(mExecutor, mCallback);

        verify(mCallback, timeout(TIMEOUT_MS))
                .accept(new SignalTypeId(TestConfig.class, TestData.class));
        verify(mCallback, timeout(TIMEOUT_MS))
                .accept(new SignalTypeId(AnotherConfig.class, AnotherData.class));
    }

    @Test
    public void addCollectorRegisteredCallback_invokedForNewCollectors() {
        mRegistry.addCollectorRegisteredCallback(mExecutor, mCallback);

        mRegistry.registerSignalCollector(TestConfig.class, TestData.class, mTestCollector);
        verify(mCallback, timeout(TIMEOUT_MS))
                .accept(new SignalTypeId(TestConfig.class, TestData.class));

        mRegistry.registerSignalCollector(
                AnotherConfig.class, AnotherData.class, mAnotherTestCollector);
        verify(mCallback, timeout(TIMEOUT_MS))
                .accept(new SignalTypeId(AnotherConfig.class, AnotherData.class));
    }

    @Test
    public void removeCollectorRegisteredCallback_notInvoked() {
        mRegistry.addCollectorRegisteredCallback(mExecutor, mCallback);
        mRegistry.removeCollectorRegisteredCallback(mCallback);

        mRegistry.registerSignalCollector(TestConfig.class, TestData.class, mTestCollector);

        verify(mCallback, never()).accept(any(SignalTypeId.class));
    }

    @Test
    public void addCollectorUnregisteredCallback_invoked() {
        mRegistry.registerSignalCollector(TestConfig.class, TestData.class, mTestCollector);
        mRegistry.addCollectorUnregisteredCallback(mExecutor, mCallback);

        mRegistry.unregisterSignalCollector(TestConfig.class, TestData.class);
        verify(mCallback, timeout(TIMEOUT_MS))
                .accept(new SignalTypeId(TestConfig.class, TestData.class));
    }

    @Test
    public void removeCollectorUnregisteredCallback_notInvoked() {
        mRegistry.registerSignalCollector(TestConfig.class, TestData.class, mTestCollector);
        mRegistry.addCollectorUnregisteredCallback(mExecutor, mCallback);
        mRegistry.removeCollectorUnregisteredCallback(mCallback);

        mRegistry.unregisterSignalCollector(TestConfig.class, TestData.class);
        verify(mCallback, never()).accept(any());
    }

    @Test
    public void removeCollectorUnregisteredCallback_twice_doesNotThrow() {
        mRegistry.addCollectorUnregisteredCallback(mExecutor, mCallback);
        mRegistry.removeCollectorUnregisteredCallback(mCallback);
        mRegistry.removeCollectorUnregisteredCallback(mCallback); // Remove a second time
        mRegistry.registerSignalCollector(TestConfig.class, TestData.class, mTestCollector);
        mRegistry.unregisterSignalCollector(TestConfig.class, TestData.class);

        verify(mCallback, never()).accept(any());
    }

    @Test
    public void addCollectorRegisteredCallback_nullArgs_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.addCollectorRegisteredCallback(null, mCallback));
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.addCollectorRegisteredCallback(mExecutor, null));
    }

    @Test
    public void removeCollectorRegisteredCallback_nullArgs_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.removeCollectorRegisteredCallback(null));
    }

    @Test
    public void addCollectorUnregisteredCallback_nullArgs_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.addCollectorUnregisteredCallback(null, mCallback));
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.addCollectorUnregisteredCallback(mExecutor, null));
    }

    @Test
    public void removeCollectorUnregisteredCallback_nullArgs_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.removeCollectorUnregisteredCallback(null));
    }

    @Test
    public void getSignalCollector_nullArgs_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.getSignalCollector(null, TestData.class));
        assertThrows(
                NullPointerException.class,
                () -> mRegistry.getSignalCollector(TestConfig.class, null));
    }

    @Test
    public void registerSignalCollector_flexible_success() {
        mRegistry.registerSignalCollector("test_collector", mMockCollector);
        SignalCollector<FlexibleConfig, FlexibleData> retrieved =
                mRegistry.getSignalCollector("test_collector");
        assertThat(retrieved).isSameInstanceAs(mMockCollector);
    }

    @Test
    public void registerSignalCollector_flexible_duplicate_throwsException() {
        mRegistry.registerSignalCollector("test_collector", mMockCollector);
        assertThrows(
                IllegalArgumentException.class,
                () -> mRegistry.registerSignalCollector("test_collector", mMockCollector));
    }

    @Test
    public void unregisterSignalCollector_flexible_success() {
        mRegistry.registerSignalCollector("test_collector", mMockCollector);
        mRegistry.unregisterSignalCollector("test_collector");
        SignalCollector<FlexibleConfig, FlexibleData> retrieved =
                mRegistry.getSignalCollector("test_collector");
        assertThat(retrieved).isNull();
    }

    @Test
    public void registerSignalCollector_flexible_triggersCallback() {
        mRegistry.addCollectorRegisteredCallback(mExecutor, mCallback);
        mRegistry.registerSignalCollector("test_collector", mMockCollector);

        SignalTypeId expectedTypeId = new SignalTypeId("test_collector");
        verify(mCallback, timeout(TIMEOUT_MS)).accept(expectedTypeId);
    }

    @Test
    public void unregisterSignalCollector_flexible_triggersCallback() {
        mRegistry.registerSignalCollector("test_collector", mMockCollector);
        mRegistry.addCollectorUnregisteredCallback(mExecutor, mCallback);
        mRegistry.unregisterSignalCollector("test_collector");

        SignalTypeId expectedTypeId = new SignalTypeId("test_collector");
        verify(mCallback, timeout(TIMEOUT_MS)).accept(expectedTypeId);
    }

    @Test
    public void registerMultipleFlexibleCollectors_independentCallbacks() {
        mRegistry.addCollectorRegisteredCallback(mExecutor, mCallback);

        mRegistry.registerSignalCollector("collector_a", mMockCollector);
        mRegistry.registerSignalCollector("collector_b", mMockCollector);

        verify(mCallback, timeout(TIMEOUT_MS)).accept(new SignalTypeId("collector_a"));
        verify(mCallback, timeout(TIMEOUT_MS)).accept(new SignalTypeId("collector_b"));

        // Use a separate mock for unregistration to avoid invocation count conflicts
        @SuppressWarnings("unchecked")
        Consumer<SignalTypeId> unregisterCallback = mock(Consumer.class);
        mRegistry.addCollectorUnregisteredCallback(mExecutor, unregisterCallback);

        mRegistry.unregisterSignalCollector("collector_a");
        verify(unregisterCallback, timeout(TIMEOUT_MS)).accept(new SignalTypeId("collector_a"));
        verify(unregisterCallback, never()).accept(new SignalTypeId("collector_b"));
    }

    @Test
    public void getDataFallback_emptyParams_success() {
        SubscriptionId subId = SubscriptionId.generateNew();
        SignalCollector<FlexibleConfig, FlexibleData> defaultCollector =
                new DefaultSignalCollector();

        FlexibleData data = defaultCollector.getData(subId, /* queryParams= */ null);
        assertThat(data).isNotNull();
        assertThat(data.getTimestampMillis()).isEqualTo(12345L);

        data = defaultCollector.getData(subId, new Bundle());
        assertThat(data).isNotNull();
        assertThat(data.getTimestampMillis()).isEqualTo(12345L);
    }

    @Test
    public void getDataFallback_withParams_fallsBackToGetData() {
        SubscriptionId subId = SubscriptionId.generateNew();
        SignalCollector<FlexibleConfig, FlexibleData> defaultCollector =
                new DefaultSignalCollector();

        Bundle params = new Bundle();
        params.putString("key", "value");

        FlexibleData data = defaultCollector.getData(subId, params);
        assertThat(data).isNotNull();
        assertThat(data.getTimestampMillis()).isEqualTo(12345L);
    }

    @Test
    public void subscribeDefaultPullOnlyThrowsException() {
        SignalCollector<FlexibleConfig, FlexibleData> defaultCollector =
                new DefaultSignalCollector();
        FlexibleConfig config = new FlexibleConfig(new Bundle());
        assertThrows(UnsupportedOperationException.class, () -> defaultCollector.subscribe(config));
    }

    @Test
    public void flexibleConfigConstructorSuccess() {
        Bundle params = new Bundle();
        params.putString("key", "value");
        FlexibleConfig config = new FlexibleConfig(params);
        assertThat(config.getParams().getString("key")).isEqualTo("value");
    }

    @Test
    public void registerSignalCollector_flexibleClass_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        mRegistry.registerSignalCollector(
                                FlexibleConfig.class, FlexibleData.class, mMockCollector));
    }

    @Test
    public void unregisterSignalCollector_flexibleClass_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        mRegistry.unregisterSignalCollector(
                                FlexibleConfig.class, FlexibleData.class));
    }

    // A minimal implementation of SignalCollector to test default interface methods
    private static class DefaultSignalCollector
            implements SignalCollector<FlexibleConfig, FlexibleData> {
        @Override
        public SubscriptionId subscribe(
                FlexibleConfig config, OutcomeReceiver<FlexibleData, Throwable> callback) {
            return null;
        }

        @Override
        public void unsubscribe(SubscriptionId subscriptionId) {}

        @Override
        public void requestUpdate(SubscriptionId subscriptionId) {}

        @Override
        public FlexibleData getData(SubscriptionId subscriptionId) {
            return new FlexibleData(12345L, 100, new Bundle());
        }
    }
}
