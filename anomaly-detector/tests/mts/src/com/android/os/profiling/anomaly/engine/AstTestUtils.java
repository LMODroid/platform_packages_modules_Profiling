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

package com.android.os.profiling.anomaly.engine;

import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_BOOLEAN;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_CONST;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_NULL;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_SIGNAL_TIMESTAMP;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_SIGNAL_VALUE;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_COLLECTION;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.PARAM_KEY_FIELD;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.PARAM_KEY_QUERY_PARAMS;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.PARAM_KEY_SOURCE;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.PARAM_KEY_VALUE;

import android.os.PersistableBundle;

import com.android.os.profiling.anomaly.core.AstNode;

import java.util.Map;

/** Helper utilities for building test {@link AstNode} graphs in unit test suites. */
final class AstTestUtils {

    private AstTestUtils() {
        // Utility class
    }

    static AstNode constNode(int value) {
        PersistableBundle params = new PersistableBundle();
        params.putInt(PARAM_KEY_VALUE, value);
        return new AstNode.Builder(NODE_TYPE_CONST).setParamsInternal(params).build();
    }

    static AstNode constNode(long value) {
        PersistableBundle params = new PersistableBundle();
        params.putLong(PARAM_KEY_VALUE, value);
        return new AstNode.Builder(NODE_TYPE_CONST).setParamsInternal(params).build();
    }

    static AstNode constNode(double value) {
        PersistableBundle params = new PersistableBundle();
        params.putDouble(PARAM_KEY_VALUE, value);
        return new AstNode.Builder(NODE_TYPE_CONST).setParamsInternal(params).build();
    }

    static AstNode constNode(String value) {
        PersistableBundle params = new PersistableBundle();
        params.putString(PARAM_KEY_VALUE, value);
        return new AstNode.Builder(NODE_TYPE_CONST).setParamsInternal(params).build();
    }

    static AstNode constNode(int[] value) {
        PersistableBundle params = new PersistableBundle();
        params.putIntArray(PARAM_KEY_VALUE, value);
        return new AstNode.Builder(NODE_TYPE_CONST).setParamsInternal(params).build();
    }

    static AstNode constNode(double[] value) {
        PersistableBundle params = new PersistableBundle();
        params.putDoubleArray(PARAM_KEY_VALUE, value);
        return new AstNode.Builder(NODE_TYPE_CONST).setParamsInternal(params).build();
    }

    static AstNode constNode(String[] value) {
        PersistableBundle params = new PersistableBundle();
        params.putStringArray(PARAM_KEY_VALUE, value);
        return new AstNode.Builder(NODE_TYPE_CONST).setParamsInternal(params).build();
    }

    static AstNode booleanNode(boolean value) {
        PersistableBundle params = new PersistableBundle();
        params.putBoolean(PARAM_KEY_VALUE, value);
        return new AstNode.Builder(NODE_TYPE_BOOLEAN).setParamsInternal(params).build();
    }

    static AstNode nullNode() {
        return new AstNode.Builder(NODE_TYPE_NULL).build();
    }

    static AstNode signalValueNode(String source, String field) {
        return signalValueNode(source, field, null);
    }

    static AstNode signalValueNode(String source, String field, Map<String, String> queryParams) {
        PersistableBundle params = new PersistableBundle();
        params.putString(PARAM_KEY_SOURCE, source);
        params.putString(PARAM_KEY_FIELD, field);
        if (queryParams != null) {
            PersistableBundle qBundle = new PersistableBundle();
            queryParams.forEach(qBundle::putString);
            params.putPersistableBundle(PARAM_KEY_QUERY_PARAMS, qBundle);
        }
        return new AstNode.Builder(NODE_TYPE_SIGNAL_VALUE).setParamsInternal(params).build();
    }

    static AstNode signalTimestampNode() {
        return new AstNode.Builder(NODE_TYPE_SIGNAL_TIMESTAMP).build();
    }

    static AstNode collectionNode(AstNode... elements) {
        AstNode.Builder builder = new AstNode.Builder(NODE_TYPE_COLLECTION);
        for (AstNode element : elements) {
            builder.addChild(element);
        }
        return builder.build();
    }

    static AstNode astNode(int nodeType, AstNode... children) {
        AstNode.Builder builder = new AstNode.Builder(nodeType);
        for (AstNode child : children) {
            builder.addChild(child);
        }
        return builder.build();
    }

    static AstNode astNodeWithParams(int nodeType, PersistableBundle params, AstNode... children) {
        AstNode.Builder builder = new AstNode.Builder(nodeType).setParamsInternal(params);
        for (AstNode child : children) {
            builder.addChild(child);
        }
        return builder.build();
    }
}
