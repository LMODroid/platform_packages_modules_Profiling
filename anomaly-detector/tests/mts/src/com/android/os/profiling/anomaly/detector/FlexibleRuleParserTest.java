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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.os.PersistableBundle;
import android.os.ProfilingManager;
import android.os.profiling.anomaly.Rule;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.core.RuleDataSource;

import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@RunWith(AndroidJUnit4.class)
public class FlexibleRuleParserTest {

    @Test
    public void parseConfig_nullOrEmpty_throwsException() {
        assertThrows(org.json.JSONException.class, () -> FlexibleRuleParser.parseConfig(null));
        assertThrows(
                org.json.JSONException.class, () -> FlexibleRuleParser.parseConfig(new byte[0]));
    }

    @Test
    public void parseConfig_invalidJson_throwsException() {
        assertThrows(
                JSONException.class,
                () -> FlexibleRuleParser.parseConfig("invalid".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void parseConfig_missingSources_throwsException() {
        String json = "{\"logic\": {\"node_type\": 1}}";
        assertThrows(
                JSONException.class,
                () -> FlexibleRuleParser.parseConfig(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void parseConfig_missingLogic_throwsException() {
        String json = "{\"sources\": []}";
        assertThrows(
                JSONException.class,
                () -> FlexibleRuleParser.parseConfig(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void parseConfig_validConfig_parsesCorrectly() throws Exception {
        String json =
                "{"
                        + "\"sources\": [{"
                        + "  \"alias\": \"my_alias\","
                        + "  \"collector\": \"my_collector\","
                        + "  \"is_trigger\": true,"
                        + "  \"config\": {\"key1\": \"value1\", \"key2\": 42, \"key3\": true}"
                        + "}],"
                        + "\"logic\": {"
                        + "  \"node_type\": 1,"
                        + "  \"params\": {\"p1\": \"abc\"},"
                        + "  \"children\": [{"
                        + "    \"node_type\": 2"
                        + "  }]"
                        + "}"
                        + "}";

        FlexibleRuleParser.ParsedRuleConfig config =
                FlexibleRuleParser.parseConfig(json.getBytes(StandardCharsets.UTF_8));

        // Check data sources
        assertNotNull(config.dataSources);
        assertEquals(1, config.dataSources.size());
        RuleDataSource ds = config.dataSources.iterator().next();
        assertEquals("my_alias", ds.getAlias());
        assertEquals("my_collector", ds.getCollectorName());
        assertTrue(ds.isTrigger());
        PersistableBundle bundle = ds.getConfigParams();
        assertNotNull(bundle);
        assertEquals("value1", bundle.getString("key1"));
        assertEquals(42, bundle.getInt("key2"));
        assertTrue(bundle.getBoolean("key3"));

        // Check AST
        assertNotNull(config.conditionTree);
        assertEquals(1, config.conditionTree.getNodeType());
        assertEquals("abc", config.conditionTree.getParamsInternal().getString("p1"));
        assertEquals(1, config.conditionTree.getChildren().size());
        assertEquals(2, config.conditionTree.getChildren().get(0).getNodeType());
    }

    @Test
    public void parseConfig_deepBundleAndArrays_parsesCorrectly() throws Exception {
        String json =
                "{"
                        + "\"sources\": [{"
                        + "  \"alias\": \"my_alias\","
                        + "  \"collector\": \"my_collector\","
                        + "  \"is_trigger\": true,"
                        + "  \"config\": {"
                        + "    \"long_array\": [10000000000, 20000000000],"
                        + "    \"double_array\": [3.14, 2.71],"
                        + "    \"bool_array\": [true, false],"
                        + "    \"int_array\": [1, 2, 3],"
                        + "    \"mixed_string_array\": [\"a\", true, 1.0],"
                        + "    \"empty_array\": [],"
                        + "    \"null_array_item\": [null],"
                        + "    \"nested_obj\": {\"key\": \"val\"},"
                        + "    \"null_val\": null"
                        + "  }"
                        + "}],"
                        + "\"logic\": {"
                        + "  \"node_type\": 1,"
                        + "  \"children\": []"
                        + "}"
                        + "}";

        FlexibleRuleParser.ParsedRuleConfig config =
                FlexibleRuleParser.parseConfig(
                        json.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        RuleDataSource ds = config.dataSources.iterator().next();
        android.os.PersistableBundle bundle = ds.getConfigParams();

        android.os.PersistableBundle inner = bundle.getPersistableBundle("nested_obj");
        assertEquals("val", inner.getString("key"));

        long[] la = bundle.getLongArray("long_array");
        assertEquals(10000000000L, la[0]);

        double[] da = bundle.getDoubleArray("double_array");
        assertEquals(3.14, da[0], 0.001);

        boolean[] ba = bundle.getBooleanArray("bool_array");
        assertEquals(true, ba[0]);

        int[] ia = bundle.getIntArray("int_array");
        assertEquals(1, ia[0]);

        String[] sa = bundle.getStringArray("mixed_string_array");
        assertEquals("a", sa[0]);
        assertEquals("true", sa[1]);

        String[] ea = bundle.getStringArray("empty_array");
        assertEquals(0, ea.length);

        String[] na = bundle.getStringArray("null_array_item");
        assertEquals(null, na[0]);
    }

    @Test
    public void parseConfig_withReporting_parsesCorrectly() throws Exception {
        String json =
                "{"
                        + "\"sources\": [{"
                        + "  \"alias\": \"my_alias\","
                        + "  \"collector\": \"my_collector\","
                        + "  \"is_trigger\": true"
                        + "}],"
                        + "\"logic\": {"
                        + "  \"node_type\": 1,"
                        + "  \"children\": []"
                        + "},"
                        + "\"reporting\": {"
                        + "  \"summary_template\": \"My template: {val}\","
                        + "  \"signature_fields\": [\"field1\", \"field2\"]"
                        + "}"
                        + "}";

        FlexibleRuleParser.ParsedRuleConfig config =
                FlexibleRuleParser.parseConfig(json.getBytes(StandardCharsets.UTF_8));

        assertNotNull(config.reportingConfig);
        assertEquals("My template: {val}", config.reportingConfig.getString("summary_template"));
        String[] signatureFields = config.reportingConfig.getStringArray("signature_fields");
        assertNotNull(signatureFields);
        assertEquals(2, signatureFields.length);
        assertEquals("field1", signatureFields[0]);
        assertEquals("field2", signatureFields[1]);
    }

    @Test
    public void parseConfig_invalidReportingType_throwsException() {
        String json =
                "{"
                        + "\"sources\": [{"
                        + "  \"alias\": \"my_alias\","
                        + "  \"collector\": \"my_collector\","
                        + "  \"is_trigger\": true"
                        + "}],"
                        + "\"logic\": {"
                        + "  \"node_type\": 1,"
                        + "  \"children\": []"
                        + "},"
                        + "\"reporting\": \"invalid_type_string\""
                        + "}";

        assertThrows(
                JSONException.class,
                () -> FlexibleRuleParser.parseConfig(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void parseConfig_withProfilingType_normalizesToInteger() throws Exception {
        Map<String, Integer> stringTypeMapping =
                Map.of(
                        "PROFILING_TYPE_JAVA_HEAP_DUMP",
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        "JAVA_HEAP_DUMP",
                        ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP,
                        "PROFILING_TYPE_HEAP_PROFILE",
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        "HEAP_PROFILE",
                        ProfilingManager.PROFILING_TYPE_HEAP_PROFILE,
                        "PROFILING_TYPE_STACK_SAMPLING",
                        ProfilingManager.PROFILING_TYPE_STACK_SAMPLING,
                        "STACK_SAMPLING",
                        ProfilingManager.PROFILING_TYPE_STACK_SAMPLING,
                        "PROFILING_TYPE_SYSTEM_TRACE",
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                        "SYSTEM_TRACE",
                        ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE);

        for (Map.Entry<String, Integer> entry : stringTypeMapping.entrySet()) {
            String json =
                    "{"
                            + "\"sources\": [{\"alias\": \"a\", \"collector\": \"c\"}],"
                            + "\"logic\": {\"node_type\": 1, \"children\": []},"
                            + "\"reporting\": {\"profiling_type\": \"" + entry.getKey() + "\"}"
                            + "}";
            FlexibleRuleParser.ParsedRuleConfig config =
                    FlexibleRuleParser.parseConfig(json.getBytes(StandardCharsets.UTF_8));
            assertNotNull(config.reportingConfig);
            assertEquals(
                    (int) entry.getValue(),
                    config.reportingConfig.getInt(Rule.REPORT_KEY_PROFILING_TYPE));
        }

        // Numeric string "3" -> STACK_SAMPLING
        String jsonNumericStr =
                "{"
                        + "\"sources\": [{\"alias\": \"a\", \"collector\": \"c\"}],"
                        + "\"logic\": {\"node_type\": 1, \"children\": []},"
                        + "\"reporting\": {\"profiling_type\": \"3\"}"
                        + "}";
        FlexibleRuleParser.ParsedRuleConfig configNumericStr =
                FlexibleRuleParser.parseConfig(jsonNumericStr.getBytes(StandardCharsets.UTF_8));
        assertNotNull(configNumericStr.reportingConfig);
        assertEquals(
                ProfilingManager.PROFILING_TYPE_STACK_SAMPLING,
                configNumericStr.reportingConfig.getInt(Rule.REPORT_KEY_PROFILING_TYPE));

        // Unknown string falls back to SYSTEM_TRACE
        String jsonUnknown =
                "{"
                        + "\"sources\": [{\"alias\": \"a\", \"collector\": \"c\"}],"
                        + "\"logic\": {\"node_type\": 1, \"children\": []},"
                        + "\"reporting\": {\"profiling_type\": \"UNKNOWN_TYPE\"}"
                        + "}";
        FlexibleRuleParser.ParsedRuleConfig configUnknown =
                FlexibleRuleParser.parseConfig(jsonUnknown.getBytes(StandardCharsets.UTF_8));
        assertNotNull(configUnknown.reportingConfig);
        assertEquals(
                ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE,
                configUnknown.reportingConfig.getInt(Rule.REPORT_KEY_PROFILING_TYPE));
    }

    @Test
    public void parseConfig_withProfilingDuration_normalizesToLong() throws Exception {
        // Integer duration
        String jsonInt =
                "{"
                        + "\"sources\": [{\"alias\": \"a\", \"collector\": \"c\"}],"
                        + "\"logic\": {\"node_type\": 1, \"children\": []},"
                        + "\"reporting\": {\"profiling_duration_ms\": 10000}"
                        + "}";
        FlexibleRuleParser.ParsedRuleConfig configInt =
                FlexibleRuleParser.parseConfig(jsonInt.getBytes(StandardCharsets.UTF_8));
        assertNotNull(configInt.reportingConfig);
        assertEquals(
                10_000L,
                configInt.reportingConfig.getLong(Rule.REPORT_KEY_PROFILING_DURATION_MILLIS));

        // String duration
        String jsonStr =
                "{"
                        + "\"sources\": [{\"alias\": \"a\", \"collector\": \"c\"}],"
                        + "\"logic\": {\"node_type\": 1, \"children\": []},"
                        + "\"reporting\": {\"profiling_duration_ms\": \" 25000 \"}"
                        + "}";
        FlexibleRuleParser.ParsedRuleConfig configStr =
                FlexibleRuleParser.parseConfig(jsonStr.getBytes(StandardCharsets.UTF_8));
        assertNotNull(configStr.reportingConfig);
        assertEquals(
                25_000L,
                configStr.reportingConfig.getLong(Rule.REPORT_KEY_PROFILING_DURATION_MILLIS));

        // Invalid string falls back to default 20_000L
        String jsonInvalid =
                "{"
                        + "\"sources\": [{\"alias\": \"a\", \"collector\": \"c\"}],"
                        + "\"logic\": {\"node_type\": 1, \"children\": []},"
                        + "\"reporting\": {\"profiling_duration_ms\": \"not_a_number\"}"
                        + "}";
        FlexibleRuleParser.ParsedRuleConfig configInvalid =
                FlexibleRuleParser.parseConfig(jsonInvalid.getBytes(StandardCharsets.UTF_8));
        assertNotNull(configInvalid.reportingConfig);
        assertEquals(
                Rule.DEFAULT_PROFILING_DURATION_MS,
                configInvalid.reportingConfig.getLong(Rule.REPORT_KEY_PROFILING_DURATION_MILLIS));
    }
}
