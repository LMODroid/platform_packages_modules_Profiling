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

import android.annotation.Hide;
import android.os.PersistableBundle;

import com.android.os.profiling.anomaly.core.AstNode;
import com.android.os.profiling.anomaly.core.RuleDataSource;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Set;

@Hide
public final class FlexibleRuleParser {

    public static class ParsedRuleConfig {
        public final Set<RuleDataSource> dataSources;
        public final AstNode conditionTree;
        public final PersistableBundle reportingConfig;

        public ParsedRuleConfig(
                Set<RuleDataSource> dataSources,
                AstNode conditionTree,
                PersistableBundle reportingConfig) {
            this.dataSources = dataSources;
            this.conditionTree = conditionTree;
            this.reportingConfig = reportingConfig;
        }
    }

    /** Parses the flexible rule config payload. */
    public static ParsedRuleConfig parseConfig(byte[] configBytes) throws JSONException {
        if (configBytes == null || configBytes.length == 0) {
            throw new JSONException("Config byte array is empty");
        }

        String jsonString = new String(configBytes, java.nio.charset.StandardCharsets.UTF_8);
        JSONObject root = new JSONObject(jsonString);

        JSONArray sourcesArray = root.optJSONArray("sources");
        if (sourcesArray == null) {
            throw new JSONException("Missing or invalid 'sources' array");
        }
        JSONObject logicObject = root.optJSONObject("logic");
        if (logicObject == null) {
            throw new JSONException("Missing or invalid 'logic' object");
        }

        Set<RuleDataSource> parsedSources = parseSources(sourcesArray);
        AstNode parsedAst = parseAstNode(logicObject, 1);

        PersistableBundle parsedReportingConfig = null;
        if (root.has("reporting")) {
            JSONObject reportingObj = root.getJSONObject("reporting");
            parsedReportingConfig = jsonObjectToBundle(reportingObj, 1);
        }

        return new ParsedRuleConfig(parsedSources, parsedAst, parsedReportingConfig);
    }

    private static Set<RuleDataSource> parseSources(JSONArray sourcesArray) throws JSONException {
        Set<RuleDataSource> sources = new java.util.LinkedHashSet<>();
        for (int i = 0; i < sourcesArray.length(); i++) {
            JSONObject obj = sourcesArray.getJSONObject(i);
            String alias = obj.getString("alias");
            String collectorName = obj.getString("collector");
            boolean isTrigger = obj.optBoolean("is_trigger", false);

            RuleDataSource.Builder builder =
                    new RuleDataSource.Builder(alias, collectorName).setTrigger(isTrigger);

            if (obj.has("config")) {
                builder.setConfigParams(jsonObjectToBundle(obj.getJSONObject("config"), 1));
            }

            sources.add(builder.build());
        }
        return sources;
    }

    private static AstNode parseAstNode(JSONObject nodeObj, int depth) throws JSONException {
        if (depth > AstNode.MAX_AST_TREE_DEPTH) {
            throw new JSONException("AST tree depth exceeded maximum limit");
        }
        int nodeType = nodeObj.getInt("node_type");
        AstNode.Builder builder = new AstNode.Builder(nodeType);

        if (nodeObj.has("params")) {
            builder.setParamsInternal(jsonObjectToBundle(nodeObj.getJSONObject("params"), 1));
        }

        if (nodeObj.has("children")) {
            JSONArray children = nodeObj.getJSONArray("children");
            for (int i = 0; i < children.length(); i++) {
                builder.addChild(parseAstNode(children.getJSONObject(i), depth + 1));
            }
        }

        return builder.build();
    }

    private static final int MAX_BUNDLE_DEPTH = 50;

    private static PersistableBundle jsonObjectToBundle(JSONObject obj, int depth)
            throws JSONException {
        if (depth > MAX_BUNDLE_DEPTH) {
            throw new JSONException("JSON bundle depth exceeded limit");
        }
        PersistableBundle bundle = new PersistableBundle();
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = obj.get(key);
            if (value instanceof String) {
                bundle.putString(key, (String) value);
            } else if (value instanceof Integer) {
                bundle.putInt(key, (Integer) value);
            } else if (value instanceof Long) {
                bundle.putLong(key, (Long) value);
            } else if (value instanceof Double) {
                bundle.putDouble(key, (Double) value);
            } else if (value instanceof Boolean) {
                bundle.putBoolean(key, (Boolean) value);
            } else if (value instanceof JSONObject) {
                bundle.putPersistableBundle(key, jsonObjectToBundle((JSONObject) value, depth + 1));
            } else if (value == JSONObject.NULL) {
                // skip
            } else if (value instanceof JSONArray) {
                JSONArray jsonArray = (JSONArray) value;
                if (jsonArray.length() == 0) {
                    bundle.putStringArray(key, new String[0]);
                } else {
                    boolean hasDouble = false;
                    boolean hasLong = false;
                    boolean hasString = false;
                    boolean hasBoolean = false;
                    boolean hasInteger = false;

                    for (int i = 0; i < jsonArray.length(); i++) {
                        Object item = jsonArray.get(i);
                        if (item instanceof Double) {
                            hasDouble = true;
                        } else if (item instanceof Long) {
                            hasLong = true;
                        } else if (item instanceof Integer) {
                            hasInteger = true;
                        } else if (item instanceof Boolean) {
                            hasBoolean = true;
                        } else {
                            hasString = true;
                        }
                    }

                    if (hasString || (hasBoolean && (hasInteger || hasLong || hasDouble))) {
                        String[] arr = new String[jsonArray.length()];
                        for (int i = 0; i < jsonArray.length(); i++) {
                            Object item = jsonArray.get(i);
                            arr[i] = (item == JSONObject.NULL) ? null : String.valueOf(item);
                        }
                        bundle.putStringArray(key, arr);
                    } else if (hasDouble) {
                        double[] arr = new double[jsonArray.length()];
                        for (int i = 0; i < jsonArray.length(); i++) {
                            arr[i] = jsonArray.getDouble(i);
                        }
                        bundle.putDoubleArray(key, arr);
                    } else if (hasLong) {
                        long[] arr = new long[jsonArray.length()];
                        for (int i = 0; i < jsonArray.length(); i++) {
                            arr[i] = jsonArray.getLong(i);
                        }
                        bundle.putLongArray(key, arr);
                    } else if (hasBoolean) {
                        boolean[] arr = new boolean[jsonArray.length()];
                        for (int i = 0; i < jsonArray.length(); i++) {
                            arr[i] = jsonArray.getBoolean(i);
                        }
                        bundle.putBooleanArray(key, arr);
                    } else {
                        int[] arr = new int[jsonArray.length()];
                        for (int i = 0; i < jsonArray.length(); i++) {
                            arr[i] = jsonArray.getInt(i);
                        }
                        bundle.putIntArray(key, arr);
                    }
                }
            } else {
                bundle.putString(key, value.toString());
            }
        }
        return bundle;
    }
}
