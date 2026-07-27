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

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.StringDef;
import android.os.PersistableBundle;
import android.os.profiling.anomaly.AstNodeInternal;

import com.android.os.profiling.anomaly.util.LogUtil;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Factory class responsible for parsing hierarchical {@link AstNodeInternal} trees into executable
 * {@link EvaluationNode} operational graphs.
 */
@Hide
public final class EvaluationNodeFactory {

    // TODO(b/535765942): Move node type definitions and IntDef mapping to AstNodeInternal.
    @Retention(RetentionPolicy.SOURCE)
    @StringDef({
        NODE_TYPE_CONST,
        NODE_TYPE_BOOLEAN,
        NODE_TYPE_NULL,
        NODE_TYPE_IS_NULL,
        NODE_TYPE_SIGNAL_VALUE,
        NODE_TYPE_SIGNAL_TIMESTAMP,
        NODE_TYPE_AND,
        NODE_TYPE_OR,
        NODE_TYPE_NOT,
        NODE_TYPE_ADD,
        NODE_TYPE_SUB,
        NODE_TYPE_MUL,
        NODE_TYPE_DIV,
        NODE_TYPE_REGEX_MATCH,
    })
    public @interface NodeType {}

    // Literals & Data Structures
    @NodeType public static final String NODE_TYPE_CONST = "CONST";
    @NodeType public static final String NODE_TYPE_BOOLEAN = "BOOLEAN";
    @NodeType public static final String NODE_TYPE_NULL = "NULL";
    @NodeType public static final String NODE_TYPE_IS_NULL = "IS_NULL";

    // Signal Sources & Accessors
    @NodeType public static final String NODE_TYPE_SIGNAL_VALUE = "SIGNAL_VALUE";
    @NodeType public static final String NODE_TYPE_SIGNAL_TIMESTAMP = "SIGNAL_TIMESTAMP";

    // Logical Operators
    @NodeType public static final String NODE_TYPE_AND = "AND";
    @NodeType public static final String NODE_TYPE_OR = "OR";
    @NodeType public static final String NODE_TYPE_NOT = "NOT";

    // Arithmetic Operators
    @NodeType public static final String NODE_TYPE_ADD = "ADD";
    @NodeType public static final String NODE_TYPE_SUB = "SUB";
    @NodeType public static final String NODE_TYPE_MUL = "MUL";
    @NodeType public static final String NODE_TYPE_DIV = "DIV";

    // Pattern & Collection Operators
    @NodeType public static final String NODE_TYPE_REGEX_MATCH = "REGEX_MATCH";

    public static final String PARAM_KEY_VALUE = "value";
    public static final String PARAM_KEY_SOURCE = "source";
    public static final String PARAM_KEY_FIELD = "field";
    public static final String PARAM_KEY_PATTERN = "pattern";
    public static final String PARAM_KEY_QUERY_PARAMS = "query_params";

    private static final Map<String, Function<AstNodeInternal, EvaluationNode>> CREATORS =
            buildCreatorsMap();

    private static final LogUtil sLog = new LogUtil("EvaluationNodeFactory");

    private EvaluationNodeFactory() {
        // Utility class
    }

    private static Map<String, Function<AstNodeInternal, EvaluationNode>> buildCreatorsMap() {
        Map<String, Function<AstNodeInternal, EvaluationNode>> map = new HashMap<>();

        // Literals & Data Structures
        map.put(NODE_TYPE_CONST, ConstNode::from);
        map.put(NODE_TYPE_BOOLEAN, BooleanNode::from);
        map.put(NODE_TYPE_NULL, NullNode::from);
        map.put(NODE_TYPE_IS_NULL, IsNullNode::from);

        // Signal Sources & Accessors
        map.put(NODE_TYPE_SIGNAL_VALUE, SignalValueNode::from);
        map.put(NODE_TYPE_SIGNAL_TIMESTAMP, SignalTimestampNode::from);

        // Logical Operators
        map.put(NODE_TYPE_AND, LogicNode::from);
        map.put(NODE_TYPE_OR, LogicNode::from);
        map.put(NODE_TYPE_NOT, LogicNode::from);

        // Arithmetic Operators
        map.put(NODE_TYPE_ADD, MathNode::from);
        map.put(NODE_TYPE_SUB, MathNode::from);
        map.put(NODE_TYPE_MUL, MathNode::from);
        map.put(NODE_TYPE_DIV, MathNode::from);

        // Pattern & Collection Operators
        map.put(NODE_TYPE_REGEX_MATCH, RegexMatchNode::from);

        return Map.copyOf(map);
    }

    /**
     * Creates an {@link EvaluationNode} evaluation tree from an {@link AstNodeInternal}.
     *
     * @param node the AST internal node to convert
     * @return the corresponding EvaluationNode tree, or NullNode if the AST node type is unknown or
     *     creation fails due to invalid parameters/child counts
     */
    @NonNull
    public static EvaluationNode create(@NonNull AstNodeInternal node) {
        Objects.requireNonNull(node, "AstNodeInternal cannot be null");

        String nodeType = Objects.requireNonNull(node.getNodeType(), "nodeType cannot be null");
        String normalizedType = nodeType.toUpperCase(Locale.ROOT);
        Function<AstNodeInternal, EvaluationNode> creator = CREATORS.get(normalizedType);
        if (creator == null) {
            sLog.w("Unknown node type: " + nodeType + ", returning NullNode");
            return new NullNode();
        }
        try {
            return creator.apply(node);
        } catch (RuntimeException e) {
            sLog.w("Failed to create node of type " + nodeType + ", returning NullNode", e);
            return new NullNode();
        }
    }

    /** Validates that an AST internal node has the expected number of children. */
    static void validateChildCount(@NonNull AstNodeInternal node, int expectedCount) {
        List<AstNodeInternal> children = node.getChildrenInternal();
        if (children.size() != expectedCount) {
            throw new IllegalArgumentException(
                    node.getNodeType()
                            + " node requires exactly "
                            + expectedCount
                            + " child(ren), got "
                            + children.size());
        }
    }

    /** Recursively translates and constructs a list of child {@link EvaluationNode} instances. */
    @NonNull
    static List<EvaluationNode> createChildList(@NonNull List<AstNodeInternal> children) {
        List<EvaluationNode> result = new ArrayList<>(children.size());
        for (AstNodeInternal child : children) {
            result.add(create(child));
        }
        return result;
    }

    /**
     * Extracts a child AST node at the specified index and constructs its {@link EvaluationNode}.
     */
    @NonNull
    static EvaluationNode createChild(@NonNull AstNodeInternal parentNode, int childIndex) {
        return create(parentNode.getChildrenInternal().get(childIndex));
    }

    /** Extracts a String parameter from an AST node's params bundle. */
    @Nullable
    static String getParamString(@NonNull AstNodeInternal node, @NonNull String key) {
        PersistableBundle params = node.getParams();
        return params != null ? params.getString(key) : null;
    }

    /** Extracts nested query_params map from an AST node's params bundle. */
    @Nullable
    static Map<String, String> extractQueryParams(@NonNull AstNodeInternal node) {
        PersistableBundle params = node.getParams();
        if (params == null) {
            return null;
        }
        PersistableBundle nestedBundle = params.getPersistableBundle(PARAM_KEY_QUERY_PARAMS);
        if (nestedBundle == null || nestedBundle.isEmpty()) {
            return null;
        }
        Map<String, String> map = new HashMap<>();
        for (String key : nestedBundle.keySet()) {
            String val = nestedBundle.getString(key);
            if (val != null) {
                map.put(key, val);
            }
        }
        return map.isEmpty() ? null : map;
    }
}
