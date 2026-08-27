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

package com.android.os.profiling.anomaly.detector;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.os.Bundle;
import android.os.profiling.anomaly.Rule;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.collector.FlexibleConfig;
import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.collector.SignalCollector;
import com.android.os.profiling.anomaly.collector.SubscriptionId;
import com.android.os.profiling.anomaly.engine.EvaluationNode;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Tests for {@link EvaluationContextImpl}. */
@RunWith(AndroidJUnit4.class)
public final class EvaluationContextImplTest {

    @org.junit.Rule public MockitoRule mMockitoRule = MockitoJUnit.rule();

    @Mock private Rule mMockRule;
    @Mock private EvaluationNode mMockEvaluationNode;
    @Mock private SignalCollector<FlexibleConfig, FlexibleData> mMockPullCollector;

    private static final String TRIGGER_ALIAS = "trigger_alias";
    private static final String PULL_ALIAS = "pull_alias";
    private static final int TEST_UID = 10042;
    private static final long TEST_TIMESTAMP = 123456789L;

    private FlexibleData mTriggerData;
    private RuleState mRuleState;
    private EvaluationContextImpl mContext;
    private SubscriptionId mPullSubId;

    @Before
    public void setUp() {
        Bundle triggerPayload = new Bundle();
        triggerPayload.putInt("event_code", 42);
        triggerPayload.putString("process_name", "com.example.app");

        Bundle nestedBundle = new Bundle();
        nestedBundle.putString("inner_key", "inner_value");
        triggerPayload.putBundle("nested", nestedBundle);

        mTriggerData = new FlexibleData(TEST_TIMESTAMP, TEST_UID, triggerPayload);
        mPullSubId = SubscriptionId.generateNew();

        mRuleState =
                new RuleState(
                        mMockRule,
                        mMockEvaluationNode,
                        Map.of(),
                        Map.of(PULL_ALIAS, mPullSubId),
                        Map.of(PULL_ALIAS, mMockPullCollector));
        mContext = new EvaluationContextImpl(TRIGGER_ALIAS, mTriggerData, mRuleState);
    }

    @Test
    public void getTriggerData_returnsConstructedTriggerData() {
        assertThat(mContext.getTriggerData()).isEqualTo(mTriggerData);
    }

    @Test
    public void getSignalPayload_triggerAlias_returnsTriggerPayload() {
        Bundle aliasPayload = mContext.getSignalPayload(TRIGGER_ALIAS, null);
        assertThat(aliasPayload).isNotNull();
        assertThat(aliasPayload.getInt("event_code")).isEqualTo(42);

        // Literal "trigger" string is not recognized unless it is the actual trigger alias
        assertThat(mContext.getSignalPayload("trigger", null)).isNull();
    }

    @Test
    public void getSignalPayload_pullAlias_queriesCollector() {
        Bundle pullPayload = new Bundle();
        pullPayload.putString("host", "localhost");
        FlexibleData pullData = new FlexibleData(9999L, TEST_UID, pullPayload);

        Bundle queryParams = new Bundle();
        queryParams.putInt("target_uid", TEST_UID);

        when(mMockPullCollector.getData(eq(mPullSubId), any(Bundle.class))).thenReturn(pullData);

        Bundle resultPayload = mContext.getSignalPayload(PULL_ALIAS, queryParams);
        assertThat(resultPayload).isNotNull();
        assertThat(resultPayload.getString("host")).isEqualTo("localhost");

        ArgumentCaptor<Bundle> captor = ArgumentCaptor.forClass(Bundle.class);
        verify(mMockPullCollector).getData(eq(mPullSubId), captor.capture());
        assertThat(captor.getValue().getInt("target_uid")).isEqualTo(TEST_UID);
        assertThat(captor.getValue().getLong("timestamp")).isEqualTo(TEST_TIMESTAMP);
    }

    @Test
    public void getSignalPayload_unknownAlias_returnsNull() {
        assertThat(mContext.getSignalPayload("unknown_alias", null)).isNull();
    }

    @Test
    public void getTriggerTimestamp_returnsTriggerTimestamp() {
        assertThat(mContext.getTriggerTimestamp()).isEqualTo(TEST_TIMESTAMP);
    }

    @Test
    public void putIntoBundle_supportsPrimitiveScalarTypes() {
        Bundle b = new Bundle();

        mContext.putIntoBundle(b, "int_key", 100);
        mContext.putIntoBundle(b, "long_key", 200L);
        mContext.putIntoBundle(b, "float_key", 2.71f);
        mContext.putIntoBundle(b, "double_key", 3.14);
        mContext.putIntoBundle(b, "bool_key", true);
        mContext.putIntoBundle(b, "string_key", "hello");

        assertThat(b.getInt("int_key")).isEqualTo(100);
        assertThat(b.getLong("long_key")).isEqualTo(200L);
        assertThat(b.getFloat("float_key")).isEqualTo(2.71f);
        assertThat(b.getDouble("double_key")).isEqualTo(3.14);
        assertThat(b.getBoolean("bool_key")).isTrue();
        assertThat(b.getString("string_key")).isEqualTo("hello");
    }

    @Test
    public void putIntoBundle_nullValueOrUnsupportedType_skipsKey() {
        Bundle b = new Bundle();
        Object customObject = new Object();
        Bundle subBundle = new Bundle();
        subBundle.putString("sub", "val");

        mContext.putIntoBundle(b, "null_key", null);
        mContext.putIntoBundle(b, "custom_key", customObject);
        mContext.putIntoBundle(b, "bundle_key", subBundle);
        mContext.putIntoBundle(b, "array_key", new int[] {1, 2, 3});

        assertThat(b.containsKey("null_key")).isFalse();
        assertThat(b.containsKey("custom_key")).isFalse();
        assertThat(b.containsKey("bundle_key")).isFalse();
        assertThat(b.containsKey("array_key")).isFalse();
    }

    @Test
    public void interpolate_singlePlaceholder_returnsRawObject() {
        assertThat(mContext.interpolate("{" + TRIGGER_ALIAS + ".uid}")).isEqualTo(TEST_UID);
        assertThat(mContext.interpolate("{" + TRIGGER_ALIAS + ".timestamp}"))
                .isEqualTo(TEST_TIMESTAMP);
        assertThat(mContext.interpolate("{" + TRIGGER_ALIAS + ".payload.event_code}"))
                .isEqualTo(42);
        assertThat(mContext.interpolate("{" + TRIGGER_ALIAS + ".payload.process_name}"))
                .isEqualTo("com.example.app");
        assertThat(mContext.interpolate("{" + TRIGGER_ALIAS + ".payload.nested.inner_key}"))
                .isEqualTo("inner_value");

        // Literal "trigger" is not recognized when actual trigger alias is TRIGGER_ALIAS
        assertThat(mContext.interpolate("{trigger.uid}")).isNull();
    }

    @Test
    public void interpolate_literalTemplateWithoutBraces_returnsOriginalTemplate() {
        assertThat(mContext.interpolate("10001")).isEqualTo("10001");
        assertThat(mContext.interpolate("true")).isEqualTo("true");
        assertThat(mContext.interpolate("Plain literal string")).isEqualTo("Plain literal string");
        assertThat(mContext.interpolate("  Plain literal string  "))
                .isEqualTo("  Plain literal string  ");
    }

    @Test
    public void interpolate_malformedTemplates_returnsNull() {
        assertThat(mContext.interpolate("{{")).isNull();
        assertThat(mContext.interpolate("{" + TRIGGER_ALIAS + ".uid} {")).isNull();
        assertThat(mContext.interpolate("{" + TRIGGER_ALIAS + ".uid}}")).isNull();
        assertThat(mContext.interpolate("text }")).isNull();
        assertThat(mContext.interpolate("{a{b}}")).isNull();
        assertThat(mContext.interpolate("text {a{b}c} text")).isNull();
    }

    @Test
    public void interpolate_unresolvedPath_returnsNull() {
        assertThat(mContext.interpolate("{" + TRIGGER_ALIAS + ".payload.nonexistent}")).isNull();
        assertThat(mContext.interpolate("{unknown.path}")).isNull();
    }

    @Test
    public void interpolate_mixedTemplate_resolvesToFormattedString() {
        String template =
                "UID {"
                        + TRIGGER_ALIAS
                        + ".uid} in proc {"
                        + TRIGGER_ALIAS
                        + ".payload.process_name} code {"
                        + TRIGGER_ALIAS
                        + ".payload.event_code}";
        assertThat(mContext.interpolate(template))
                .isEqualTo("UID 10042 in proc com.example.app code 42");
    }

    @Test
    public void interpolate_mixedTemplateStartingAndEndingWithBraces_resolvesToFormattedString() {
        String template = "{" + TRIGGER_ALIAS + ".uid}{" + TRIGGER_ALIAS + ".payload.process_name}";
        assertThat(mContext.interpolate(template))
                .isEqualTo(TEST_UID + "com.example.app");
    }

    @Test
    public void interpolate_mixedTemplateWithBracesAndSpace_resolvesToFormattedString() {
        String template = "{" + TRIGGER_ALIAS + ".uid} {"
                + TRIGGER_ALIAS + ".payload.process_name}";
        assertThat(mContext.interpolate(template))
                .isEqualTo(TEST_UID + " com.example.app");
    }


    @Test
    public void interpolate_mixedTemplate_preservesWhitespace() {
        String template = "  UID {" + TRIGGER_ALIAS + ".uid}  ";
        assertThat(mContext.interpolate(template)).isEqualTo("  UID " + TEST_UID + "  ");
    }

    @Test
    public void interpolate_mixedTemplate_missingVariable_returnsNull() {
        String template =
                "UID {"
                        + TRIGGER_ALIAS
                        + ".uid} in proc {"
                        + TRIGGER_ALIAS
                        + ".payload.nonexistent}";
        assertThat(mContext.interpolate(template)).isNull();
    }

    @Test
    public void getSignalPayload_queriesCollectorOnDemand() {
        Bundle pullPayload = new Bundle();
        pullPayload.putString("val", "test");
        FlexibleData pullData = new FlexibleData(8888L, 20050, pullPayload);
        when(mMockPullCollector.getData(eq(mPullSubId), any())).thenReturn(pullData);

        // Access payload multiple times
        Bundle payload1 = mContext.getSignalPayload(PULL_ALIAS, null);
        Bundle payload2 = mContext.getSignalPayload(PULL_ALIAS, null);

        assertThat(payload1.getString("val")).isEqualTo("test");
        assertThat(payload2.getString("val")).isEqualTo("test");

        // Verify collector.getData was invoked on demand for each getSignalPayload query
        verify(mMockPullCollector, times(2)).getData(eq(mPullSubId), any());
    }

    @Test
    public void interpolate_aliasWithoutDot_returnsPayloadBundle() {
        Bundle pullPayload = new Bundle();
        pullPayload.putString("key", "val");
        FlexibleData pullData = new FlexibleData(7777L, 54321, pullPayload);
        when(mMockPullCollector.getData(eq(mPullSubId), any())).thenReturn(pullData);

        Object triggerAliasResult = mContext.interpolate("{" + TRIGGER_ALIAS + "}");
        assertThat(triggerAliasResult).isInstanceOf(Bundle.class);
        assertThat(((Bundle) triggerAliasResult).getInt("event_code")).isEqualTo(42);

        Object pullResult = mContext.interpolate("{pull_alias}");
        assertThat(pullResult).isInstanceOf(Bundle.class);
        assertThat(((Bundle) pullResult).getString("key")).isEqualTo("val");
    }

    @Test
    public void interpolate_unprefixedPath_returnsNull() {
        assertThat(mContext.interpolate("{nested.inner_key}")).isNull();
        assertThat(mContext.interpolate("{timestamp}")).isNull();
        assertThat(mContext.interpolate("{uid}")).isNull();
    }

    @Test
    public void interpolate_pullAliasMetadata_returnsPullUidAndTimestamp() {
        Bundle pullPayload = new Bundle();
        pullPayload.putString("key", "val");
        FlexibleData pullData = new FlexibleData(7777L, 54321, pullPayload);
        when(mMockPullCollector.getData(eq(mPullSubId), any())).thenReturn(pullData);

        assertThat(mContext.interpolate("{pull_alias.uid}")).isEqualTo(54321);
        assertThat(mContext.interpolate("{pull_alias.timestamp}")).isEqualTo(7777L);
    }

    @Test
    public void getPullData_collectorThrowsException_returnsNull() {
        when(mMockPullCollector.getData(eq(mPullSubId), any()))
                .thenThrow(new RuntimeException("Collector failure"));

        assertThat(mContext.getSignalPayload(PULL_ALIAS, null)).isNull();
    }

    @Test
    public void interpolate_edgeCases_returnsExpectedResults() {
        // Blank or empty braces
        assertThat(mContext.interpolate("{}")).isNull();
        assertThat(mContext.interpolate("{ }")).isNull();

        // Whitespace outside braces makes it a mixed template, returning String
        assertThat(mContext.interpolate("  {trigger_alias.uid}  "))
                .isEqualTo("  " + TEST_UID + "  ");

        // Paths ending with dots
        assertThat(mContext.interpolate("{trigger_alias.}")).isNull();
    }

    @Test
    public void putIntoBundle_shortByteChar_putsNativeTypes() {
        Bundle b = new Bundle();
        mContext.putIntoBundle(b, "short_val", (short) 10);
        mContext.putIntoBundle(b, "byte_val", (byte) 20);
        mContext.putIntoBundle(b, "char_val", 'A');
        mContext.putIntoBundle(b, "bytes_val", "hello".getBytes(StandardCharsets.UTF_8));

        assertThat(b.getShort("short_val")).isEqualTo((short) 10);
        assertThat(b.getByte("byte_val")).isEqualTo((byte) 20);
        assertThat(b.getChar("char_val")).isEqualTo('A');
        assertThat(b.getByteArray("bytes_val"))
                .isEqualTo("hello".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void interpolate_byteArrayField_decodesAsUtf8String() {
        Bundle triggerPayload = new Bundle();
        triggerPayload.putByteArray(
                "class_name_bytes",
                "android.graphics.Bitmap".getBytes(StandardCharsets.UTF_8));
        FlexibleData triggerData = new FlexibleData(TEST_TIMESTAMP, TEST_UID, triggerPayload);
        EvaluationContextImpl context =
                new EvaluationContextImpl(TRIGGER_ALIAS, triggerData, mRuleState);

        // Single placeholder
        Object singleResult = context.interpolate("{" + TRIGGER_ALIAS + ".class_name_bytes}");
        assertThat(singleResult).isEqualTo("android.graphics.Bitmap");

        // Mixed template
        Object mixedResult =
                context.interpolate(
                        "Allocated {"
                                + TRIGGER_ALIAS
                                + ".class_name_bytes} in UID {"
                                + TRIGGER_ALIAS
                                + ".uid}");
        assertThat(mixedResult).isEqualTo("Allocated android.graphics.Bitmap in UID " + TEST_UID);
    }
}
