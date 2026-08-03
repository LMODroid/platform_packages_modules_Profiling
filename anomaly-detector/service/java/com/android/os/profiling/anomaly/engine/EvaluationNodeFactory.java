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
import android.os.PersistableBundle;
import android.os.profiling.anomaly.AstNode;

import com.android.os.profiling.anomaly.util.LogUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Factory class responsible for parsing hierarchical {@link AstNode} trees into executable {@link
 * EvaluationNode} operational graphs.
 */
@Hide
public final class EvaluationNodeFactory {

    public static final String PARAM_KEY_VALUE = "value";
    public static final String PARAM_KEY_SOURCE = "source";
    public static final String PARAM_KEY_FIELD = "field";
    public static final String PARAM_KEY_PATTERN = "pattern";
    public static final String PARAM_KEY_QUERY_PARAMS = "query_params";

    // Internal node types for collection and set operations not yet in public AstNode API
    static final int NODE_TYPE_COLLECTION = 100;
    static final int NODE_TYPE_IN = 101;
    static final int NODE_TYPE_NOT_IN = 102;
    static final int NODE_TYPE_CONTAINS_ANY = 103;
    static final int NODE_TYPE_CONTAINS_ALL = 104;
    static final int NODE_TYPE_SIZE = 105;

    private static final Map<Integer, Function<AstNode, EvaluationNode>> CREATORS =
            buildCreatorsMap();

    private static final LogUtil sLog = new LogUtil("EvaluationNodeFactory");

    private EvaluationNodeFactory() {
        // Utility class
    }

    private static Map<Integer, Function<AstNode, EvaluationNode>> buildCreatorsMap() {
        Map<Integer, Function<AstNode, EvaluationNode>> map = new HashMap<>();

        // Literals & Data Structures
        map.put(AstNode.NODE_TYPE_CONST, ConstNode::from);
        map.put(AstNode.NODE_TYPE_BOOLEAN, BooleanNode::from);
        map.put(AstNode.NODE_TYPE_NULL, NullNode::from);
        map.put(AstNode.NODE_TYPE_IS_NULL, IsNullNode::from);
        map.put(NODE_TYPE_COLLECTION, CollectionNode::from);

        // Signal Sources & Accessors
        map.put(AstNode.NODE_TYPE_SIGNAL_VALUE, SignalValueNode::from);
        map.put(AstNode.NODE_TYPE_SIGNAL_TIMESTAMP, SignalTimestampNode::from);

        // Logical Operators
        map.put(
                AstNode.NODE_TYPE_AND,
                node -> new LogicNode(LogicNode.OP_AND, createChildList(node.getChildren())));
        map.put(
                AstNode.NODE_TYPE_OR,
                node -> new LogicNode(LogicNode.OP_OR, createChildList(node.getChildren())));
        map.put(
                AstNode.NODE_TYPE_NOT,
                node -> {
                    validateChildCount(node, 1);
                    return new LogicNode(LogicNode.OP_NOT, createChildList(node.getChildren()));
                });

        // Relational Operators
        map.put(AstNode.NODE_TYPE_GT, RelationalNode::from);
        map.put(AstNode.NODE_TYPE_LT, RelationalNode::from);
        map.put(AstNode.NODE_TYPE_GTE, RelationalNode::from);
        map.put(AstNode.NODE_TYPE_LTE, RelationalNode::from);
        map.put(AstNode.NODE_TYPE_EQ, RelationalNode::from);
        map.put(AstNode.NODE_TYPE_NEQ, RelationalNode::from);

        // Arithmetic Operators
        map.put(AstNode.NODE_TYPE_ADD, MathNode::from);
        map.put(AstNode.NODE_TYPE_SUB, MathNode::from);
        map.put(AstNode.NODE_TYPE_MUL, MathNode::from);
        map.put(AstNode.NODE_TYPE_DIV, MathNode::from);

        // Set Operators
        map.put(NODE_TYPE_IN, InNode::from);
        map.put(NODE_TYPE_NOT_IN, NotInNode::from);
        map.put(NODE_TYPE_CONTAINS_ANY, ContainsAnyNode::from);
        map.put(NODE_TYPE_CONTAINS_ALL, ContainsAllNode::from);
        map.put(NODE_TYPE_SIZE, SizeNode::from);

        // Pattern & Collection Operators
        map.put(AstNode.NODE_TYPE_REGEX_MATCH, RegexMatchNode::from);

        // Array Reduction Operators
        map.put(AstNode.NODE_TYPE_ARRAY_MAX, ArrayReductionNode::from);
        map.put(AstNode.NODE_TYPE_ARRAY_MIN, ArrayReductionNode::from);
        map.put(AstNode.NODE_TYPE_ARRAY_SUM, ArrayReductionNode::from);

        return Map.copyOf(map);
    }

    /**
     * Creates an {@link EvaluationNode} evaluation tree from an {@link AstNode}.
     *
     * @param node the AST internal node to convert
     * @return the corresponding EvaluationNode tree, or NullNode if the AST node type is unknown or
     *     creation fails due to invalid parameters/child counts
     */
    @NonNull
    public static EvaluationNode create(@NonNull AstNode node) {
        Objects.requireNonNull(node, "AstNode cannot be null");

        int nodeType = node.getNodeType();
        Function<AstNode, EvaluationNode> creator = CREATORS.get(nodeType);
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
    static void validateChildCount(@NonNull AstNode node, int expectedCount) {
        List<AstNode> children = node.getChildren();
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
    static List<EvaluationNode> createChildList(@NonNull List<AstNode> children) {
        List<EvaluationNode> result = new ArrayList<>(children.size());
        for (AstNode child : children) {
            result.add(create(child));
        }
        return result;
    }

    /**
     * Extracts a child AST node at the specified index and constructs its {@link EvaluationNode}.
     */
    @NonNull
    static EvaluationNode createChild(@NonNull AstNode parentNode, int childIndex) {
        return create(parentNode.getChildren().get(childIndex));
    }

    /** Extracts a String parameter from an AST node's params bundle. */
    @Nullable
    static String getParamString(@NonNull AstNode node, @NonNull String key) {
        PersistableBundle params = node.getParamsInternal();
        return params != null ? params.getString(key) : null;
    }

    /** Extracts nested query_params map from an AST node's params bundle. */
    @Nullable
    static Map<String, String> extractQueryParams(@NonNull AstNode node) {
        PersistableBundle params = node.getParamsInternal();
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
