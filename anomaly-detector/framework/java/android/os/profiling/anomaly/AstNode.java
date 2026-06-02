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

package android.os.profiling.anomaly;

import static android.os.profiling.anomaly.beta.flags.Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE;

import android.annotation.FlaggedApi;
import android.annotation.NonNull;
import android.annotation.SuppressLint;
import android.annotation.SystemApi;
import android.os.Bundle;
import android.os.PersistableBundle;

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
 *   <li><b>Logical operations:</b> Such as "AND", "OR", or "NOT", which combine the boolean results
 *       of their children.
 *   <li><b>Relational operators:</b> Such as "GT" or "EQ", which compare the outputs of two child
 *       nodes.
 *   <li><b>Mathematical aggregations:</b> Such as "SLIDING_WINDOW_SUM", which maintain state across
 *       multiple events over time based on the values returned by its child node.
 *   <li><b>Leaf nodes:</b> Such as "CONST" or "SIGNAL_VALUE", which do not have children and
 *       instead provide the raw data inputs for the tree to process.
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
 *   <li>{@code [90]} and {@code [40]} are {@code CONST} leaf nodes.
 * </ul>
 *
 * <p>To ensure forward-compatibility with future node types, specific configuration values (like
 * the duration of a sliding window, or the value of a constant) are passed via a generic {@link
 * Bundle} rather than strongly-typed fields.
 *
 * @see Rule.Builder#setConditionTree(AstNode)
 */
@SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
@FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
public final class AstNode extends AstNodeInternal {

    private volatile List<AstNode> mCachedChildren;

    private AstNode(Builder builder) {
        super(builder.mNodeType, builder.mChildren, builder.mParams);
    }

    /**
     * Returns the type of operation this node performs.
     *
     * <p>The node type is a string that determines how the evaluation engine inside the System
     * Server will process this node and its children. It tells the engine whether this node acts as
     * a logical gate, a mathematical comparator, a stateful aggregator, or a leaf value extractor.
     *
     * <p>Common examples include "AND", "OR", "GT", "SLIDING_WINDOW_SUM", "CONST", and
     * "SIGNAL_VALUE". The framework relies on the server and the OS or mainline module being
     * synchronized on the supported node types, meaning new node types can be introduced
     * server-side and executed by updated OS or mainline modules without any changes to this {@code
     * AstNode} API structure. If the node type is not supported or known to the OS or mainline
     * module, the node evaluation will fail gracefully (e.g., return null) without crashing the
     * system.
     *
     * <p><b>Convention:</b> Node types are typically uppercase strings to denote that they
     * represent fixed, enumerable operations (acting similar to an {@code Enum} or static
     * constant). Parameters inside the node's bundle (accessed via {@link #getParams()}) use
     * lowercase snake_case to represent variable fields.
     *
     * @return the string representing the node type
     */
    @NonNull
    @Override
    public String getNodeType() {
        return super.getNodeType();
    }

    /**
     * Returns the child nodes of this AST node.
     *
     * <p>The child nodes form the nested structure of the evaluation tree. The number of expected
     * children is implicitly defined by the node's type:
     *
     * <ul>
     *   <li>A binary node (e.g., "GT") expects exactly two children: a left and a right operand.
     *   <li>An aggregation node (e.g., "SLIDING_WINDOW_SUM") typically expects one child defining
     *       the value to aggregate.
     *   <li>A logical node (e.g., "AND", "OR") can take an arbitrary list of children to evaluate
     *       together.
     *   <li>Leaf nodes (e.g., "CONST") will return an empty list.
     * </ul>
     *
     * @return an unmodifiable list of child nodes
     */
    @NonNull
    public List<AstNode> getChildren() {
        List<AstNode> cached = mCachedChildren;
        if (cached == null) {
            List<AstNode> result = new ArrayList<>();
            for (AstNodeInternal child : super.getChildrenInternal()) {
                if (child instanceof AstNode) {
                    result.add((AstNode) child);
                } else {
                    result.add(
                            new AstNode.Builder(child.getNodeType())
                                    .setChildrenInternal(child.getChildrenInternal())
                                    .setParams(child.getParams())
                                    .build());
                }
            }
            cached = Collections.unmodifiableList(result);
            mCachedChildren = cached;
        }
        return cached;
    }

    /**
     * Returns the parameters associated with this node.
     *
     * <p>The parameters Bundle holds configuration values that are specific to the operation being
     * performed by this node, rather than data extracted dynamically from its children.
     *
     * <p>By using a Bundle, the API remains highly flexible and forward-compatible. For instance:
     *
     * <ul>
     *   <li>A "CONST" node will have its literal value stored here (e.g., key "value", double
     *       {@code 100.0}).
     *   <li>A "SLIDING_WINDOW_SUM" node will define its temporal window here (e.g., key
     *       "duration_ms", long {@code 60000L}).
     *   <li>A "SIGNAL_VALUE" node will define which data field to read from which source (e.g.,
     *       keys "source" and "field").
     * </ul>
     *
     * @return a {@link PersistableBundle} containing the node's arbitrary configuration parameters
     */
    @NonNull
    @Override
    public PersistableBundle getParams() {
        return super.getParams();
    }

    /**
     * Builder class for creating {@link AstNode} instances.
     *
     * <p>This builder follows a recursive pattern, allowing developers to construct deep trees of
     * AST nodes before finally passing the root node to the {@link Rule.Builder}.
     */
    @SystemApi(client = SystemApi.Client.PRIVILEGED_APPS)
    @FlaggedApi(FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    public static final class Builder {
        private String mNodeType;
        private List<AstNodeInternal> mChildren = new ArrayList<>();
        private PersistableBundle mParams = new PersistableBundle();

        /**
         * Creates a new Builder for an {@link AstNode}.
         *
         * @param nodeType the string type of operation this node performs (e.g., "AND", "GT")
         */
        public Builder(@NonNull String nodeType) {
            Objects.requireNonNull(nodeType, "nodeType cannot be null");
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

        Builder setChildrenInternal(List<AstNodeInternal> children) {
            if (children != null) {
                mChildren = new ArrayList<>(children);
            }
            return this;
        }

        /**
         * Sets the configuration parameters for this node.
         *
         * <p>These parameters configure the specific behavior of the node's operation. For example,
         * defining the threshold value for a "CONST" node, or the duration of a windowed
         * aggregation. Note that passing a new Bundle replaces any previously set parameters.
         *
         * @param params the PersistableBundle containing arbitrary configuration parameters
         * @return this builder instance for chaining
         */
        @NonNull
        public Builder setParams(@NonNull PersistableBundle params) {
            Objects.requireNonNull(params, "params cannot be null");
            mParams = params;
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
