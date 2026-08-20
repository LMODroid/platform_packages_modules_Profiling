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

package com.android.os.profiling.anomaly.collector.statsd;

import static android.os.profiling.anomaly.flags.Flags.FLAG_ANOMALY_DETECTOR_CORE_C;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.os.PersistableBundle;
import android.os.Process;
import android.os.profiling.anomaly.beta.flags.Flags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.util.SparseArray;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.os.profiling.anomaly.collector.FlexibleConfig;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SubscriptionId;
import com.android.os.profiling.anomaly.core.RuleDataSource;
import com.android.os.profiling.anomaly.internal.StatsdWrapper;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

@RunWith(AndroidJUnit4.class)
public final class StatsdAtomCollectorTest {
    private static final int MOCK_ATOM_ID_1 = 10001;
    private static final int MOCK_ATOM_ID_2 = 10002;
    private static final int PROTO_PAYLOAD_ATOM_ID = 1;
    private static final int MULTI_SUB_ATOM_ID = 99;
    private static final int PROTO_PAYLOAD_REASON = 1;
    private static final int PROTO_PAYLOAD_FLAGS = 0;

    // Minimal valid Base64-encoded proto payload for atom 1 with scalar fields
    private static final String BASE64_PAYLOAD = "Cg4KDAoKCgEBEgYKBDIwMjQ=";

    private static final String FIELD_1 = "f1";
    private static final String FIELD_2 = "f2";
    private static final String FIELD_3 = "f3";
    private static final String FIELD_4 = "f4";
    private static final String FIELD_5 = "f5";
    private static final String FIELD_6 = "f6";
    private static final String FIELD_7 = "f7";
    private static final String FIELD_8 = "f8";
    private static final String FIELD_9 = "f9";
    private static final String SOURCE_STATSD = "statsd_source";
    private static final String VAL_TEST_STRING = "test_string_value";
    private static final String VAL_SIMPLE = "val";
    private static final String VAL_OVERLAP = "overlap";
    private static final String VAL_FIRST = "first";
    private static final String VAL_FALLBACK_STRING = "FallbackCustomObject";
    private static final String MSG_SIMULATED_ERROR = "Simulated extraction error";

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private StatsdAtomCollector mCollector;
    private TestReceiver mReceiver;

    private static final class CustomFallbackObject {
        @Override
        public String toString() {
            return VAL_FALLBACK_STRING;
        }
    }

    private static final class ThrowingSparseArray extends SparseArray<Object> {
        ThrowingSparseArray() {
            super();
            put(1, VAL_TEST_STRING);
        }

        @Override
        public Object valueAt(int index) {
            throw new RuntimeException(MSG_SIMULATED_ERROR);
        }
    }

    private static final class TestReceiver implements OutcomeReceiver<FlexibleData, Throwable> {
        final List<FlexibleData> mReceivedData = new CopyOnWriteArrayList<>();
        final List<Throwable> mReceivedErrors = new CopyOnWriteArrayList<>();

        @Override
        public void onResult(FlexibleData result) {
            mReceivedData.add(result);
        }

        @Override
        public void onError(Throwable error) {
            mReceivedErrors.add(error);
        }
    }

    @Before
    public void setUp() {
        mSetFlagsRule.enableFlags(
                Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE, FLAG_ANOMALY_DETECTOR_CORE_C);
        StatsdWrapper.resetForTesting();
        StatsdWrapper.setSkipNativeForTesting(true);

        mCollector = new StatsdAtomCollector();
        mReceiver = new TestReceiver();
    }

    @After
    public void tearDown() {
        StatsdAtomCollector.resetForTesting();
        StatsdWrapper.resetForTesting();
    }

    @Test
    public void subscribeAndReceiveMockAtomCallback() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        FlexibleConfig config = new FlexibleConfig(params);

        SubscriptionId subId = mCollector.subscribe(config, mReceiver);
        assertThat(subId).isNotNull();

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();
        assertThat(activeInfo.callbacks).containsKey(MOCK_ATOM_ID_1);

        // Inject mock atom entry directly via the registered callback
        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, VAL_TEST_STRING);
        atomFields.put(2, 42L);
        atomFields.put(3, 3.14f);

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(mReceiver.mReceivedErrors).isEmpty();
        assertThat(mReceiver.mReceivedData).hasSize(1);

        FlexibleData data = mReceiver.mReceivedData.get(0);
        Bundle payload = data.getPayload();
        assertThat(payload.getInt(StatsdAtomCollector.KEY_ATOM_ID)).isEqualTo(MOCK_ATOM_ID_1);
        assertThat(payload.getString(FIELD_1)).isEqualTo(VAL_TEST_STRING);
        assertThat(payload.getLong(FIELD_2)).isEqualTo(42L);
        assertThat(payload.getFloat(FIELD_3)).isEqualTo(3.14f);
    }

    @Test
    public void subscribeAndReceiveProtoPayloadViaOnSubscriptionDataStatic() {
        Bundle params = StatsdAtomConfig.createBundle(PROTO_PAYLOAD_ATOM_ID);
        FlexibleConfig config = new FlexibleConfig(params);

        mCollector.subscribe(config, mReceiver);
        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        // Inject Base64 proto payload containing atom 10
        byte[] payload = Base64.getDecoder().decode(BASE64_PAYLOAD);
        StatsdWrapper.onSubscriptionDataStatic(
                activeInfo.getSubscriptionId(), PROTO_PAYLOAD_REASON, payload, PROTO_PAYLOAD_FLAGS);

        assertThat(mReceiver.mReceivedErrors).isEmpty();
        assertThat(mReceiver.mReceivedData).isNotEmpty();

        FlexibleData data = mReceiver.mReceivedData.get(0);
        Bundle payloadBundle = data.getPayload();
        assertThat(payloadBundle.getInt(StatsdAtomCollector.KEY_ATOM_ID))
                .isEqualTo(PROTO_PAYLOAD_ATOM_ID);
    }

    @Test
    public void ruleDataSourceIntegration() {
        PersistableBundle configParams =
                StatsdAtomConfig.createPersistableBundle(MOCK_ATOM_ID_1);
        RuleDataSource dataSource =
                new RuleDataSource.Builder(SOURCE_STATSD, StatsdAtomCollector.COLLECTOR_NAME)
                        .setTrigger(true)
                        .setConfigParams(configParams)
                        .build();

        assertThat(dataSource.getAlias()).isEqualTo(SOURCE_STATSD);
        assertThat(dataSource.getCollectorName()).isEqualTo(StatsdAtomCollector.COLLECTOR_NAME);
        assertThat(dataSource.isTrigger()).isTrue();
        assertThat(dataSource.getConfigParams().getInt(StatsdAtomConfig.KEY_ATOM_ID))
                .isEqualTo(MOCK_ATOM_ID_1);
    }

    @Test
    public void subscribe_invalidAtomId_throwsIllegalArgumentException() {
        Bundle emptyParams = new Bundle();
        FlexibleConfig config = new FlexibleConfig(emptyParams);

        assertThrows(IllegalArgumentException.class, () -> mCollector.subscribe(config, mReceiver));
    }

    @Test
    public void subscribe_negativeAtomId_throwsIllegalArgumentException() {
        Bundle params = new Bundle();
        params.putInt(StatsdAtomConfig.KEY_ATOM_ID, -100);
        FlexibleConfig config = new FlexibleConfig(params);

        assertThrows(IllegalArgumentException.class, () -> mCollector.subscribe(config, mReceiver));
    }

    @Test
    public void unsubscribe_stopsDelivery() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        FlexibleConfig config = new FlexibleConfig(params);

        SubscriptionId subId = mCollector.subscribe(config, mReceiver);
        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        mCollector.unsubscribe(subId);

        // Inject atom data after unsubscription; verify no callbacks delivered
        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, VAL_SIMPLE);
        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, atomFields);

        Set<StatsdWrapper.StatsdCallback> callbacks = activeInfo.callbacks.get(MOCK_ATOM_ID_1);
        if (callbacks != null) {
            for (StatsdWrapper.StatsdCallback cb : callbacks) {
                cb.onAtom(MOCK_ATOM_ID_1, entry);
            }
        }

        assertThat(mReceiver.mReceivedData).isEmpty();
    }

    @Test
    public void unsubscribe_unknownId_idempotent() {
        // Unsubscribing an unknown or already-removed ID should not throw an exception
        SubscriptionId unknownId = SubscriptionId.generateNew();
        mCollector.unsubscribe(unknownId);
    }

    @Test
    public void getData_returnsNull() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        FlexibleConfig config = new FlexibleConfig(params);
        SubscriptionId subId = mCollector.subscribe(config, mReceiver);

        assertThat(mCollector.getData(subId)).isNull();
    }

    @Test
    public void requestUpdate_unknownId_noThrow() {
        SubscriptionId unknownId = SubscriptionId.generateNew();
        mCollector.requestUpdate(unknownId);
    }

    @Test
    public void multiSubscriberFanOut() {
        Bundle params = StatsdAtomConfig.createBundle(MULTI_SUB_ATOM_ID);
        FlexibleConfig config1 = new FlexibleConfig(params);
        FlexibleConfig config2 = new FlexibleConfig(params);

        TestReceiver receiver1 = new TestReceiver();
        TestReceiver receiver2 = new TestReceiver();

        mCollector.subscribe(config1, receiver1);
        mCollector.subscribe(config2, receiver2);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();
        assertThat(activeInfo.callbacks).containsKey(MULTI_SUB_ATOM_ID);
        // The collector uses a process-wide singleton StatsdDispatcherCallback registered with
        // StatsdWrapper, which dispatches to each individual subscription OutcomeReceiver.
        assertThat(activeInfo.callbacks.get(MULTI_SUB_ATOM_ID)).hasSize(1);

        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, 100L);
        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MULTI_SUB_ATOM_ID, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MULTI_SUB_ATOM_ID)) {
            cb.onAtom(MULTI_SUB_ATOM_ID, entry);
        }

        assertThat(receiver1.mReceivedData).hasSize(1);
        assertThat(receiver2.mReceivedData).hasSize(1);
        assertThat(receiver1.mReceivedData.get(0).getPayload().getLong(FIELD_1)).isEqualTo(100L);
        assertThat(receiver2.mReceivedData.get(0).getPayload().getLong(FIELD_1)).isEqualTo(100L);
    }

    @Test
    public void twoSubscriptionsWithDifferentAndOverlappingAtoms() {
        final int atom100 = 100;
        final int atom101 = 101;

        FlexibleConfig config1 =
                new FlexibleConfig(StatsdAtomConfig.createBundle(atom100));
        FlexibleConfig config2 =
                new FlexibleConfig(StatsdAtomConfig.createBundle(atom101));
        FlexibleConfig config3 =
                new FlexibleConfig(StatsdAtomConfig.createBundle(atom101));

        TestReceiver receiver1 = new TestReceiver();
        TestReceiver receiver2 = new TestReceiver();
        TestReceiver receiver3 = new TestReceiver();

        SubscriptionId sub1 = mCollector.subscribe(config1, receiver1);
        SubscriptionId sub2 = mCollector.subscribe(config2, receiver2);
        SubscriptionId sub3 = mCollector.subscribe(config3, receiver3);
        assertThat(sub1).isNotEqualTo(sub2);
        assertThat(sub2).isNotEqualTo(sub3);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();
        assertThat(activeInfo.callbacks).containsKey(atom100);
        assertThat(activeInfo.callbacks).containsKey(atom101);
        assertThat(activeInfo.callbacks.get(atom101)).hasSize(1); // Singleton dispatcher

        // 1. Deliver overlapping atom 101 -> receiver2 and receiver3 should get it
        SparseArray<Object> fields101 = new SparseArray<>();
        fields101.put(1, VAL_OVERLAP);
        SparseArray<Object> entry101 = new SparseArray<>();
        entry101.put(atom101, fields101);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(atom101)) {
            cb.onAtom(atom101, entry101);
        }
        assertThat(receiver1.mReceivedData).isEmpty();
        assertThat(receiver2.mReceivedData).hasSize(1);
        assertThat(receiver3.mReceivedData).hasSize(1);
        assertThat(receiver2.mReceivedData.get(0).getPayload().getString(FIELD_1))
                .isEqualTo(VAL_OVERLAP);
        assertThat(receiver3.mReceivedData.get(0).getPayload().getString(FIELD_1))
                .isEqualTo(VAL_OVERLAP);

        // 2. Deliver atom 100 -> only receiver 1 should get it
        SparseArray<Object> fields100 = new SparseArray<>();
        fields100.put(1, VAL_FIRST);
        SparseArray<Object> entry100 = new SparseArray<>();
        entry100.put(atom100, fields100);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(atom100)) {
            cb.onAtom(atom100, entry100);
        }
        assertThat(receiver1.mReceivedData).hasSize(1);
        assertThat(receiver2.mReceivedData).hasSize(1);
        assertThat(receiver3.mReceivedData).hasSize(1);

        // 3. Unsubscribe sub2 and deliver atom 101 -> only receiver 3 should get it now
        mCollector.unsubscribe(sub2);
        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(atom101)) {
            cb.onAtom(atom101, entry101);
        }
        assertThat(receiver1.mReceivedData).hasSize(1);
        assertThat(receiver2.mReceivedData).hasSize(1); // No new delivery to sub2
        assertThat(receiver3.mReceivedData).hasSize(2); // Delivered to sub3
    }

    @Test
    public void primitiveAndBinaryTypePreservation() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        mCollector.subscribe(new FlexibleConfig(params), mReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        byte[] binaryBlob = new byte[] {0x01, 0x02, (byte) 0xFF};
        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, 123456789L);
        atomFields.put(2, 2.718f);
        atomFields.put(3, 1.414d);
        atomFields.put(4, 99);
        atomFields.put(5, binaryBlob);

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(mReceiver.mReceivedData).hasSize(1);
        Bundle payload = mReceiver.mReceivedData.get(0).getPayload();
        assertThat(payload.getLong(FIELD_1)).isEqualTo(123456789L);
        assertThat(payload.getFloat(FIELD_2)).isEqualTo(2.718f);
        assertThat(payload.getDouble(FIELD_3)).isEqualTo(1.414d);
        assertThat(payload.getInt(FIELD_4)).isEqualTo(99);
        assertThat(payload.getByteArray(FIELD_5)).isEqualTo(binaryBlob);
    }

    @Test
    public void skipNestedAndArrayFieldTypes() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        mCollector.subscribe(new FlexibleConfig(params), mReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, VAL_TEST_STRING);
        atomFields.put(6, new SparseArray<Object>());
        atomFields.put(7, new CopyOnWriteArrayList<Object>());
        atomFields.put(8, new int[] {1, 2, 3});
        atomFields.put(9, new CustomFallbackObject());

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(mReceiver.mReceivedData).hasSize(1);
        Bundle payload = mReceiver.mReceivedData.get(0).getPayload();
        assertThat(payload.getString(FIELD_1)).isEqualTo(VAL_TEST_STRING);
        assertThat(payload.containsKey(FIELD_6)).isFalse();
        assertThat(payload.containsKey(FIELD_7)).isFalse();
        assertThat(payload.containsKey(FIELD_8)).isFalse();
        assertThat(payload.getString(FIELD_9)).isEqualTo(VAL_FALLBACK_STRING);
    }

    @Test
    public void onAtom_invalidContainerType_dropsPayload() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        mCollector.subscribe(new FlexibleConfig(params), mReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        SparseArray<Object> invalidEntry = new SparseArray<>();
        invalidEntry.put(MOCK_ATOM_ID_1, VAL_TEST_STRING);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, invalidEntry);
        }

        assertThat(mReceiver.mReceivedData).isEmpty();
        assertThat(mReceiver.mReceivedErrors).isEmpty();
    }

    @Test
    public void onAtom_extractionException_invokesOnError() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        mCollector.subscribe(new FlexibleConfig(params), mReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, new ThrowingSparseArray());

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(mReceiver.mReceivedData).isEmpty();
        assertThat(mReceiver.mReceivedErrors).hasSize(1);
        assertThat(mReceiver.mReceivedErrors.get(0)).isInstanceOf(RuntimeException.class);
        assertThat(mReceiver.mReceivedErrors.get(0).getMessage()).isEqualTo(MSG_SIMULATED_ERROR);
    }

    @Test
    public void onResult_listenerThrowsException_doesNotDisruptOthers() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        FlexibleConfig config1 = new FlexibleConfig(params);
        FlexibleConfig config2 = new FlexibleConfig(params);

        OutcomeReceiver<FlexibleData, Throwable> throwingReceiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(FlexibleData result) {
                        throw new RuntimeException(MSG_SIMULATED_ERROR);
                    }

                    @Override
                    public void onError(Throwable error) {}
                };

        TestReceiver validReceiver = new TestReceiver();

        mCollector.subscribe(config1, throwingReceiver);
        mCollector.subscribe(config2, validReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, VAL_SIMPLE);
        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(validReceiver.mReceivedData).hasSize(1);
        assertThat(validReceiver.mReceivedData.get(0).getPayload().getString(FIELD_1))
                .isEqualTo(VAL_SIMPLE);
    }

    @Test
    public void onError_listenerThrowsException_doesNotDisruptOthers() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        FlexibleConfig config1 = new FlexibleConfig(params);
        FlexibleConfig config2 = new FlexibleConfig(params);

        OutcomeReceiver<FlexibleData, Throwable> throwingReceiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(FlexibleData result) {}

                    @Override
                    public void onError(Throwable error) {
                        throw new RuntimeException(MSG_SIMULATED_ERROR);
                    }
                };

        TestReceiver validReceiver = new TestReceiver();

        mCollector.subscribe(config1, throwingReceiver);
        mCollector.subscribe(config2, validReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, new ThrowingSparseArray());

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(validReceiver.mReceivedErrors).hasSize(1);
        assertThat(validReceiver.mReceivedErrors.get(0).getMessage())
                .isEqualTo(MSG_SIMULATED_ERROR);
    }

    @Test
    public void requestUpdate_activeSubscription_noOp() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        SubscriptionId subId = mCollector.subscribe(new FlexibleConfig(params), mReceiver);

        mCollector.requestUpdate(subId);
        assertThat(mReceiver.mReceivedErrors).isEmpty();
    }

    @Test
    public void getData_unknownId_returnsNull() {
        SubscriptionId unknownId = SubscriptionId.generateNew();
        assertThat(mCollector.getData(unknownId)).isNull();
    }

    @Test
    public void subscribeWithUidMappingAndReceiveAtom_integerUid() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1, 2);
        FlexibleConfig config = new FlexibleConfig(params);

        mCollector.subscribe(config, mReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        // Inject mock atom entry with UID=10150 in field 2
        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, VAL_TEST_STRING);
        atomFields.put(2, 10150); // UID field

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(mReceiver.mReceivedErrors).isEmpty();
        assertThat(mReceiver.mReceivedData).hasSize(1);

        FlexibleData data = mReceiver.mReceivedData.get(0);
        assertThat(data.getUid()).isEqualTo(10150);
    }

    @Test
    public void subscribeWithUidMappingAndReceiveAtom_longUid() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1, 3);
        FlexibleConfig config = new FlexibleConfig(params);

        mCollector.subscribe(config, mReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        // Inject mock atom entry with UID=10150L in field 3
        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, VAL_TEST_STRING);
        atomFields.put(3, 10150L); // UID field as Long

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(mReceiver.mReceivedErrors).isEmpty();
        assertThat(mReceiver.mReceivedData).hasSize(1);

        FlexibleData data = mReceiver.mReceivedData.get(0);
        assertThat(data.getUid()).isEqualTo(10150);
    }

    @Test
    public void subscribeWithUidMappingAndReceiveAtom_missingUidField_defaultsToInvalidUid() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1, 2);
        FlexibleConfig config = new FlexibleConfig(params);

        mCollector.subscribe(config, mReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        // Inject mock atom entry without field 2
        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, VAL_TEST_STRING);

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(mReceiver.mReceivedErrors).isEmpty();
        assertThat(mReceiver.mReceivedData).hasSize(1);

        FlexibleData data = mReceiver.mReceivedData.get(0);
        assertThat(data.getUid()).isEqualTo(Process.INVALID_UID);
    }

    @Test
    public void subscribeWithUidMappingAndReceiveAtom_invalidUidType_defaultsToInvalidUid() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1, 2);
        FlexibleConfig config = new FlexibleConfig(params);

        mCollector.subscribe(config, mReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        // Inject mock atom entry with String in field 2
        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, VAL_TEST_STRING);
        atomFields.put(2, "not_a_uid");

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(mReceiver.mReceivedErrors).isEmpty();
        assertThat(mReceiver.mReceivedData).hasSize(1);

        FlexibleData data = mReceiver.mReceivedData.get(0);
        assertThat(data.getUid()).isEqualTo(Process.INVALID_UID);
    }

    @Test
    public void subscribeWithoutUidField_defaultsToInvalidUid() {
        Bundle params = StatsdAtomConfig.createBundle(MOCK_ATOM_ID_1);
        FlexibleConfig config = new FlexibleConfig(params);

        mCollector.subscribe(config, mReceiver);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, 10150);

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MOCK_ATOM_ID_1, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MOCK_ATOM_ID_1)) {
            cb.onAtom(MOCK_ATOM_ID_1, entry);
        }

        assertThat(mReceiver.mReceivedErrors).isEmpty();
        assertThat(mReceiver.mReceivedData).hasSize(1);

        FlexibleData data = mReceiver.mReceivedData.get(0);
        assertThat(data.getUid()).isEqualTo(Process.INVALID_UID);
    }

    @Test
    public void multiSubscriberWithSameAtomAndUidField() {
        Bundle params1 = StatsdAtomConfig.createBundle(MULTI_SUB_ATOM_ID, 2);
        Bundle params2 = StatsdAtomConfig.createBundle(MULTI_SUB_ATOM_ID, 2);

        TestReceiver receiver1 = new TestReceiver();
        TestReceiver receiver2 = new TestReceiver();

        mCollector.subscribe(new FlexibleConfig(params1), receiver1);
        mCollector.subscribe(new FlexibleConfig(params2), receiver2);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, VAL_TEST_STRING);
        atomFields.put(2, 10001);

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MULTI_SUB_ATOM_ID, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MULTI_SUB_ATOM_ID)) {
            cb.onAtom(MULTI_SUB_ATOM_ID, entry);
        }

        assertThat(receiver1.mReceivedData).hasSize(1);
        assertThat(receiver2.mReceivedData).hasSize(1);
        assertThat(receiver1.mReceivedData.get(0).getUid()).isEqualTo(10001);
        assertThat(receiver2.mReceivedData.get(0).getUid()).isEqualTo(10001);
    }

    @Test
    public void multiSubscriber_oneWithUidFieldAndOneWithout_eachReceivesOwnConfiguredUid() {
        // First subscriber does not specify a UID field (defaults to 0 / unconfigured)
        Bundle params1 = StatsdAtomConfig.createBundle(MULTI_SUB_ATOM_ID);
        // Second subscriber specifies field 2
        Bundle params2 = StatsdAtomConfig.createBundle(MULTI_SUB_ATOM_ID, 2);

        TestReceiver receiver1 = new TestReceiver();
        TestReceiver receiver2 = new TestReceiver();

        mCollector.subscribe(new FlexibleConfig(params1), receiver1);
        mCollector.subscribe(new FlexibleConfig(params2), receiver2);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, VAL_TEST_STRING);
        atomFields.put(2, 10001);

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MULTI_SUB_ATOM_ID, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MULTI_SUB_ATOM_ID)) {
            cb.onAtom(MULTI_SUB_ATOM_ID, entry);
        }

        assertThat(receiver1.mReceivedData).hasSize(1);
        assertThat(receiver2.mReceivedData).hasSize(1);
        assertThat(receiver1.mReceivedData.get(0).getUid()).isEqualTo(Process.INVALID_UID);
        assertThat(receiver2.mReceivedData.get(0).getUid()).isEqualTo(10001);
    }

    @Test
    public void multiSubscriber_differentUidFields_eachReceivesConfiguredUid() {
        // First subscriber specifies field 1
        Bundle params1 = StatsdAtomConfig.createBundle(MULTI_SUB_ATOM_ID, 1);
        // Second subscriber specifies field 2
        Bundle params2 = StatsdAtomConfig.createBundle(MULTI_SUB_ATOM_ID, 2);

        TestReceiver receiver1 = new TestReceiver();
        TestReceiver receiver2 = new TestReceiver();

        mCollector.subscribe(new FlexibleConfig(params1), receiver1);
        mCollector.subscribe(new FlexibleConfig(params2), receiver2);

        StatsdWrapper.SubscriptionInfo activeInfo = StatsdWrapper.getActiveConfigForTesting();
        assertThat(activeInfo).isNotNull();

        SparseArray<Object> atomFields = new SparseArray<>();
        atomFields.put(1, 10001);
        atomFields.put(2, 10002);

        SparseArray<Object> entry = new SparseArray<>();
        entry.put(MULTI_SUB_ATOM_ID, atomFields);

        for (StatsdWrapper.StatsdCallback cb : activeInfo.callbacks.get(MULTI_SUB_ATOM_ID)) {
            cb.onAtom(MULTI_SUB_ATOM_ID, entry);
        }

        assertThat(receiver1.mReceivedData).hasSize(1);
        assertThat(receiver2.mReceivedData).hasSize(1);
        assertThat(receiver1.mReceivedData.get(0).getUid()).isEqualTo(10001);
        assertThat(receiver2.mReceivedData.get(0).getUid()).isEqualTo(10002);
    }
}
