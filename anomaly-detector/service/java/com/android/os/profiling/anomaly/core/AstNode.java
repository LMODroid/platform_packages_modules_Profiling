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

package com.android.os.profiling.anomaly.core;

import android.annotation.Hide;
import android.annotation.IntDef;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.SuppressLint;
import android.os.Bundle;
import android.os.PersistableBundle;

import com.android.os.profiling.anomaly.util.BundleUtils;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Represents a single node in the Abstract Syntax Tree (AST) used by the flexible anomaly detector
 * rule engine.
 *
 * <p>The AST allows for declarative, dynamic definition of anomaly rules on the server without
 * requiring client-side or platform updates. Each node in the tree specifies an operation or a
 * value. When the rule is executed, the tree is traversed from the root downward to evaluate
 * complex, multi-variable conditions.
 *
 * <p>Nodes fall into several general categories:
 *
 * <ul>
 *   <li><b>Logical operations:</b> Such as AstNode.NODE_TYPE_AND, AstNode.NODE_TYPE_OR, or
 *       AstNode.NODE_TYPE_NOT, which combine the boolean results of their children.
 *   <li><b>Relational operators:</b> Such as AstNode.NODE_TYPE_GT or AstNode.NODE_TYPE_EQ, which
 *       compare the outputs of two child nodes.
 *   <li><b>Mathematical aggregations:</b> Such as AstNode.NODE_TYPE_ARRAY_SUM, which maintain state
 *       across multiple events over time based on the values returned by its child node.
 *   <li><b>Leaf nodes:</b> Such as AstNode.NODE_TYPE_NUMBER or AstNode.NODE_TYPE_SIGNAL_VALUE,
 *       which do not have children and instead provide the raw data inputs for the tree to process.
 * </ul>
 *
 * <p>For example, a complex condition like {@code (cpu_usage > 90.0) && (battery_temp > 40.0)} can
 * be represented as the following tree structure:
 *
 * <pre>
 *               [AND]
 *              /     \
 *          [GT]       [GT]
 *          /  \       /  \
 *     [cpu] [90]  [temp] [40]
 * </pre>
 *
 * Where:
 *
 * <ul>
 *   <li>{@code [AND]} and {@code [GT]} (Greater Than) are operator nodes.
 *   <li>{@code [cpu]} and {@code [temp]} are {@code SIGNAL_VALUE} leaf nodes representing telemetry
 *       inputs.
 *   <li>{@code [90]} and {@code [40]} are {@code NUMBER} leaf nodes.
 * </ul>
 *
 * <p>To ensure forward-compatibility with future node types, specific configuration values (like
 * the value of a constant) are passed via a generic {@link Bundle} rather than strongly-typed
 * fields.
 */
@Hide
public final class AstNode {
    @Hide public static final int MAX_AST_TREE_DEPTH = 100;

    @Hide
    @IntDef(
            prefix = {"NODE_TYPE_"},
            value = {
                NODE_TYPE_UNKNOWN,
                NODE_TYPE_AND,
                NODE_TYPE_OR,
                NODE_TYPE_NOT,
                NODE_TYPE_GT,
                NODE_TYPE_LT,
                NODE_TYPE_GTE,
                NODE_TYPE_LTE,
                NODE_TYPE_EQ,
                NODE_TYPE_NEQ,
                NODE_TYPE_ADD,
                NODE_TYPE_SUB,
                NODE_TYPE_MUL,
                NODE_TYPE_DIV,
                NODE_TYPE_ARRAY_MAX,
                NODE_TYPE_ARRAY_MIN,
                NODE_TYPE_ARRAY_SUM,
                NODE_TYPE_REGEX_MATCH,
                NODE_TYPE_IS_NULL,
                NODE_TYPE_NUMBER,
                NODE_TYPE_STRING,
                NODE_TYPE_BOOLEAN,
                NODE_TYPE_NULL,
                NODE_TYPE_SIGNAL_VALUE,
                NODE_TYPE_SIGNAL_TIMESTAMP,
                NODE_TYPE_RATE_OF_CHANGE,
                NODE_TYPE_SLIDING_WINDOW_AVG,
                NODE_TYPE_SLIDING_WINDOW_COUNT,
                NODE_TYPE_SLIDING_WINDOW_MAX,
                NODE_TYPE_SLIDING_WINDOW_MIN,
                NODE_TYPE_SLIDING_WINDOW_PERCENTILE,
                NODE_TYPE_SLIDING_WINDOW_SUM,
                NODE_TYPE_COLLECTION,
                NODE_TYPE_IN,
                NODE_TYPE_CONTAINS_ANY,
                NODE_TYPE_CONTAINS_ALL,
                NODE_TYPE_SIZE,
                NODE_TYPE_SYSTEM_CONSTANT,
            })
    @Retention(RetentionPolicy.SOURCE)
    public @interface NodeType {}

    /** Unknown node type. Used as a default or fallback. */
    public static final int NODE_TYPE_UNKNOWN = 0;

    // Logical Operators

    /** Logical AND operator. Evaluates to true if all children evaluate to true. */
    public static final int NODE_TYPE_AND = 1;

    /** Logical OR operator. Evaluates to true if at least one child evaluates to true. */
    public static final int NODE_TYPE_OR = 2;

    /** Logical NOT operator. Evaluates to the inverted boolean value of its single child. */
    public static final int NODE_TYPE_NOT = 3;

    // Relational Operators

    /**
     * Greater Than operator (>). Returns true if the first child is strictly greater than the
     * second.
     */
    public static final int NODE_TYPE_GT = 4;

    /** Less Than operator (<). Returns true if the first child is strictly less than the second. */
    public static final int NODE_TYPE_LT = 5;

    /**
     * Greater Than or Equal operator (>=). Returns true if the first child is greater than or equal
     * to the second.
     */
    public static final int NODE_TYPE_GTE = 6;

    /**
     * Less Than or Equal operator (<=). Returns true if the first child is less than or equal to
     * the second.
     */
    public static final int NODE_TYPE_LTE = 7;

    /** Equality operator (==). Returns true if both children evaluate to the same value. */
    public static final int NODE_TYPE_EQ = 8;

    /** Inequality operator (!=). Returns true if both children evaluate to different values. */
    public static final int NODE_TYPE_NEQ = 9;

    // Math Operators

    /** Addition operator (+). Returns the sum of its two children. */
    public static final int NODE_TYPE_ADD = 10;

    /** Subtraction operator (-). Returns the first child minus the second child. */
    public static final int NODE_TYPE_SUB = 11;

    /** Multiplication operator (*). Returns the product of its two children. */
    public static final int NODE_TYPE_MUL = 12;

    /** Division operator (/). Returns the first child divided by the second child. */
    public static final int NODE_TYPE_DIV = 13;

    // Array Reduction Operators

    /**
     * Array Max operator. Returns the maximum numerical value found within a collection child node.
     */
    public static final int NODE_TYPE_ARRAY_MAX = 14;

    /**
     * Array Min operator. Returns the minimum numerical value found within a collection child node.
     */
    public static final int NODE_TYPE_ARRAY_MIN = 15;

    /**
     * Array Sum operator. Returns the sum of all numerical values found within a collection child
     * node.
     */
    public static final int NODE_TYPE_ARRAY_SUM = 16;

    // Pattern Matching Operators

    /**
     * Regex Match operator. Returns true if the string evaluated by the child node matches the
     * given regex pattern.
     */
    public static final int NODE_TYPE_REGEX_MATCH = 17;

    // Type Checking

    /** Is Null operator. Returns true if its child node evaluates to null. */
    public static final int NODE_TYPE_IS_NULL = 18;

    // Literals

    /**
     * Number leaf node. Returns a fixed numerical value (including integer, double).
     * Requires parameter: {@link #PARAM_KEY_VALUE}.
     */
    public static final int NODE_TYPE_NUMBER = 19;

    /**
     * String leaf node. Returns a fixed string value. Requires parameter: {@link #PARAM_KEY_VALUE}.
     */
    public static final int NODE_TYPE_STRING = 20;

    /**
     * Boolean leaf node. Returns a fixed boolean value (true or false). Requires parameter:
     * {@link #PARAM_KEY_VALUE}.
     */
    public static final int NODE_TYPE_BOOLEAN = 21;

    /** Null leaf node. Always evaluates to a null value. */
    public static final int NODE_TYPE_NULL = 22;

    // Signal Extractors

    /**
     * Signal Value leaf node. Extracts a specific metric value from a signal collector. Requires
     * parameters: {@link #PARAM_KEY_SOURCE} and {@link #PARAM_KEY_FIELD}.
     */
    public static final int NODE_TYPE_SIGNAL_VALUE = 23;

    /**
     * Signal Timestamp leaf node. Extracts the timestamp of the event from a signal collector.
     * Requires parameter: {@link #PARAM_KEY_SOURCE}.
     */
    public static final int NODE_TYPE_SIGNAL_TIMESTAMP = 24;

    // Collection & Set Operators

    /**
     * Collection node. Creates an ordered list of elements from its child nodes.
     */
    public static final int NODE_TYPE_COLLECTION = 25;

    /**
     * In operator. Evaluates to true if a scalar value evaluated by its first child exists within
     * the collection evaluated by its second child.
     */
    public static final int NODE_TYPE_IN = 26;

    /**
     * Contains Any operator. Evaluates to true if the intersection between two collections is
     * non-empty.
     */
    public static final int NODE_TYPE_CONTAINS_ANY = 27;

    /**
     * Contains All operator. Evaluates to true if the second collection is a subset of the first
     * collection.
     */
    public static final int NODE_TYPE_CONTAINS_ALL = 28;

    /**
     * Size operator. Returns the number of elements in a collection evaluated by its child node.
     */
    public static final int NODE_TYPE_SIZE = 29;

    // Temporal Aggregation Operators

    /** Node type representing a rate of change evaluation. */
    public static final int NODE_TYPE_RATE_OF_CHANGE = 30;

    /** Node type representing a sliding window average aggregation. */
    public static final int NODE_TYPE_SLIDING_WINDOW_AVG = 31;

    /** Node type representing a sliding window count aggregation. */
    public static final int NODE_TYPE_SLIDING_WINDOW_COUNT = 32;

    /** Node type representing a sliding window maximum aggregation. */
    public static final int NODE_TYPE_SLIDING_WINDOW_MAX = 33;

    /** Node type representing a sliding window minimum aggregation. */
    public static final int NODE_TYPE_SLIDING_WINDOW_MIN = 34;

    /** Node type representing a sliding window percentile (histogram) aggregation. */
    public static final int NODE_TYPE_SLIDING_WINDOW_PERCENTILE = 35;

    /** Node type representing a sliding window sum aggregation. */
    public static final int NODE_TYPE_SLIDING_WINDOW_SUM = 36;

    // System Constants

    /**
     * System constant leaf node. Returns a predefined system constant value (e.g.
     * "sys.device.total_memory_mb", "sys.device.screen_total_pixels").
     * Requires parameter: {@link #PARAM_KEY_NAME}.
     */
    public static final int NODE_TYPE_SYSTEM_CONSTANT = 37;

    /**
     * Parameter key for the literal value of a node. Used by: {@link #NODE_TYPE_NUMBER}, {@link
     * #NODE_TYPE_STRING}, {@link #NODE_TYPE_BOOLEAN}.
     */
    public static final String PARAM_KEY_VALUE = "value";

    /**
     * Parameter key for the system constant identifier name. Used by: {@link
     * #NODE_TYPE_SYSTEM_CONSTANT}.
     */
    public static final String PARAM_KEY_NAME = "name";

    /**
     * Parameter key for the data source alias. Used by: {@link #NODE_TYPE_SIGNAL_VALUE}, {@link
     * #NODE_TYPE_SIGNAL_TIMESTAMP}.
     */
    public static final String PARAM_KEY_SOURCE = "source";

    /** Parameter key for the data field name. Used by: {@link #NODE_TYPE_SIGNAL_VALUE}. */
    public static final String PARAM_KEY_FIELD = "field";

    /**
     * Parameter key for the regular expression pattern. Used by: {@link #NODE_TYPE_REGEX_MATCH}.
     */
    public static final String PARAM_KEY_PATTERN = "pattern";

    /** Parameter key for dynamic query parameters. Used by: {@link #NODE_TYPE_SIGNAL_VALUE}. */
    public static final String PARAM_KEY_QUERY_PARAMS = "query_params";

    private final @NodeType int mNodeType;
    private final List<AstNode> mChildren;
    private final PersistableBundle mParams;

    private AstNode(Builder builder) {
        mNodeType = builder.mNodeType;
        mChildren =
                builder.mChildren != null
                        ? Collections.unmodifiableList(new ArrayList<>(builder.mChildren))
                        : Collections.emptyList();
        mParams =
                builder.mParams != null
                        ? new PersistableBundle(builder.mParams)
                        : new PersistableBundle();
    }

    /**
     * Returns the type of operation this node performs.
     *
     * <p>The node type is a string that determines how the evaluation engine inside the System
     * Server will process this node and its children. It tells the engine whether this node acts as
     * a logical gate, a mathematical comparator, a stateful aggregator, or a leaf value extractor.
     *
     * <p>Common examples include AstNode.NODE_TYPE_AND, AstNode.NODE_TYPE_OR, AstNode.NODE_TYPE_GT,
     * AstNode.NODE_TYPE_NUMBER, and AstNode.NODE_TYPE_SIGNAL_VALUE. The framework relies on the
     * server and the OS or mainline module being synchronized on the supported node types, meaning
     * new node types can be introduced server-side and executed by updated OS or mainline modules
     * without any changes to this {@code AstNode} API structure. If the node type is not supported
     * or known to the OS or mainline module, the node evaluation will fail gracefully (e.g., return
     * null) without crashing the system.
     *
     * <p><b>Convention:</b> Node types are typically uppercase strings to denote that they
     * represent fixed, enumerable operations (acting similar to an {@code Enum} or static
     * constant). Parameters inside the node's bundle (accessed via {@link
     * #getStringParameter(String)} etc.) use lowercase snake_case to represent variable fields.
     *
     * @return the string representing the node type
     */
    @NodeType
    public int getNodeType() {
        return mNodeType;
    }

    /**
     * Returns the child nodes of this AST node.
     *
     * <p>The child nodes form the nested structure of the evaluation tree. The number of expected
     * children is implicitly defined by the node's type:
     *
     * <ul>
     *   <li>A binary node (e.g., AstNode.NODE_TYPE_GT) expects exactly two children: a left and a
     *       right operand.
     *   <li>A logical node (e.g., AstNode.NODE_TYPE_AND, AstNode.NODE_TYPE_OR) can take an
     *       arbitrary list of children to evaluate together.
     *   <li>Leaf nodes (e.g., AstNode.NODE_TYPE_NUMBER) will return an empty list.
     * </ul>
     *
     * @return an unmodifiable list of child nodes
     */
    @NonNull
    public List<AstNode> getChildren() {
        return mChildren;
    }

    /**
     * Returns the string parameter associated with the given key.
     *
     * @param key the parameter key to look up
     * @return the string value, or null if the key does not exist or the value is not a string
     */
    @Nullable
    public String getStringParameter(@NonNull String key) {
        return mParams.getString(key);
    }

    /**
     * Returns the double parameter associated with the given key.
     *
     * @param key the parameter key to look up
     * @param defaultValue the value to return if the key does not exist or is not a double
     * @return the double value
     */
    public double getDoubleParameter(@NonNull String key, double defaultValue) {
        return BundleUtils.getAsDouble(mParams, key, defaultValue);
    }

    /**
     * Returns the boolean parameter associated with the given key.
     *
     * @param key the parameter key to look up
     * @param defaultValue the value to return if the key does not exist or is not a boolean
     * @return the boolean value
     */
    public boolean getBooleanParameter(@NonNull String key, boolean defaultValue) {
        return mParams.getBoolean(key, defaultValue);
    }

    /**
     * Returns the int parameter associated with the given key.
     *
     * @param key the parameter key to look up
     * @param defaultValue the value to return if the key does not exist or is not an int
     * @return the int value
     */
    public int getIntParameter(@NonNull String key, int defaultValue) {
        return BundleUtils.getAsInt(mParams, key, defaultValue);
    }

    /**
     * Returns the long parameter associated with the given key.
     *
     * @param key the parameter key to look up
     * @param defaultValue the value to return if the key does not exist or is not a long
     * @return the long value
     */
    public long getLongParameter(@NonNull String key, long defaultValue) {
        return BundleUtils.getAsLong(mParams, key, defaultValue);
    }

    /**
     * Returns the PersistableBundle parameter associated with the given key. This is typically used
     * for nested configurations like {@link #PARAM_KEY_QUERY_PARAMS}.
     *
     * @param key the parameter key to look up
     * @return the PersistableBundle value, or an empty bundle if the key does not exist
     */
    @NonNull
    public PersistableBundle getPersistableBundleParameter(@NonNull String key) {
        PersistableBundle bundle = mParams.getPersistableBundle(key);
        return bundle != null ? new PersistableBundle(bundle) : new PersistableBundle();
    }

    @Hide
    public PersistableBundle getParamsInternal() {
        return new PersistableBundle(mParams);
    }

    /*
     * "deprecation" suppression: PersistableBundle.get(String) is deprecated, but used here for
     * generic key-value comparison across different types.
     */
    @Override
    @SuppressWarnings({"deprecation"})
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AstNode that = (AstNode) o;
        if (mNodeType != that.mNodeType) return false;
        if (!Objects.equals(mChildren, that.mChildren)) return false;

        return persistableBundleEquals(mParams, that.mParams);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(mNodeType, mChildren);
        result = 31 * result + persistableBundleHashCode(mParams);
        return result;
    }

    /** Helper method to perform a deep equality check on PersistableBundles. */
    @Hide
    @SuppressWarnings("deprecation")
    public static boolean persistableBundleEquals(PersistableBundle a, PersistableBundle b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.size() != b.size()) return false;
        for (String key : a.keySet()) {
            if (!b.containsKey(key)) return false;
            Object valA = a.get(key);
            Object valB = b.get(key);
            if (valA instanceof PersistableBundle && valB instanceof PersistableBundle) {
                if (!persistableBundleEquals((PersistableBundle) valA, (PersistableBundle) valB)) {
                    return false;
                }
            } else if (!java.util.Objects.deepEquals(valA, valB)) {
                return false;
            }
        }
        return true;
    }

    /** Helper method to perform a deep hash code calculation on PersistableBundles. */
    @Hide
    @SuppressWarnings("deprecation")
    public static int persistableBundleHashCode(PersistableBundle b) {
        if (b == null) return 0;
        int hash = 0;
        for (String key : b.keySet()) {
            Object val = b.get(key);
            int valHash;
            if (val instanceof android.os.PersistableBundle) {
                valHash = persistableBundleHashCode((android.os.PersistableBundle) val);
            } else {
                valHash = java.util.Arrays.deepHashCode(new Object[] {val});
            }
            hash += java.util.Objects.hash(key, valHash);
        }
        return hash;
    }

    /**
     * Builder class for creating {@link AstNode} instances.
     *
     * <p>This builder follows a recursive pattern, allowing developers to construct deep trees of
     * AST nodes before finally passing the root node to the {@link Rule.Builder}.
     */
    public static final class Builder {
        private @NodeType int mNodeType;
        private List<AstNode> mChildren = new ArrayList<>();
        private PersistableBundle mParams = new PersistableBundle();

        /**
         * Creates a new Builder for an {@link AstNode}.
         *
         * @param nodeType the int type of operation this node performs
         */
        public Builder(@NodeType int nodeType) {
            mNodeType = nodeType;
        }

        /**
         * Adds a child node to this AST node.
         *
         * @param child the child node
         * @return this builder instance for chaining
         */
        @NonNull
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder addChild(@NonNull AstNode child) {
            Objects.requireNonNull(child, "child cannot be null");
            mChildren.add(child);
            return this;
        }

        /**
         * Adds a list of child nodes to this AST node.
         *
         * <p>The order of the children in the provided list is strictly maintained and is
         * structurally significant for the evaluation of the node's operation (e.g., determining
         * the left and right operands).
         *
         * @param children the list of child nodes
         * @return this builder instance for chaining
         */
        @NonNull
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder addChildren(@NonNull List<AstNode> children) {
            Objects.requireNonNull(children, "children cannot be null");
            for (AstNode child : children) {
                Objects.requireNonNull(child, "child cannot be null");
                mChildren.add(child);
            }
            return this;
        }

        /**
         * Sets a string parameter for this node.
         *
         * @param key the parameter key
         * @param value the string value
         * @return this builder instance
         */
        @NonNull
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder setParameter(@NonNull String key, @NonNull String value) {
            mParams.putString(key, value);
            return this;
        }

        /**
         * Sets a double parameter for this node.
         *
         * @param key the parameter key
         * @param value the double value
         * @return this builder instance
         */
        @NonNull
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder setParameter(@NonNull String key, double value) {
            mParams.putDouble(key, value);
            return this;
        }

        /**
         * Sets a boolean parameter for this node.
         *
         * @param key the parameter key
         * @param value the boolean value
         * @return this builder instance
         */
        @NonNull
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder setParameter(@NonNull String key, boolean value) {
            mParams.putBoolean(key, value);
            return this;
        }

        /**
         * Sets an int parameter for this node.
         *
         * @param key the parameter key
         * @param value the int value
         * @return this builder instance
         */
        @NonNull
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder setParameter(@NonNull String key, int value) {
            mParams.putInt(key, value);
            return this;
        }

        /**
         * Sets a long parameter for this node.
         *
         * @param key the parameter key
         * @param value the long value
         * @return this builder instance
         */
        @NonNull
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder setParameter(@NonNull String key, long value) {
            mParams.putLong(key, value);
            return this;
        }

        /**
         * Sets a PersistableBundle parameter for this node.
         *
         * @param key the parameter key
         * @param value the PersistableBundle value
         * @return this builder instance
         */
        @NonNull
        @SuppressLint("MissingGetterMatchingBuilder")
        public Builder setParameter(@NonNull String key, @NonNull PersistableBundle value) {
            mParams.putPersistableBundle(key, new PersistableBundle(value));
            return this;
        }

        /**
         * Sets the internal configuration parameters for this node directly.
         *
         * @param params the {@link PersistableBundle} containing the parameters
         * @return this builder instance
         */
        @Hide
        public Builder setParamsInternal(@NonNull PersistableBundle params) {
            mParams = new PersistableBundle(params);
            return this;
        }

        /**
         * Builds and returns the immutable {@link AstNode} instance.
         *
         * @return the constructed AstNode
         */
        @NonNull
        public AstNode build() {
            return new AstNode(this);
        }
    }
}
