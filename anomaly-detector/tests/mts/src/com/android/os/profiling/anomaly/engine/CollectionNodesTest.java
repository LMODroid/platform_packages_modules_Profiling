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

import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_ARRAY_MAX;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_ARRAY_MIN;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_ARRAY_SUM;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_CONTAINS_ALL;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_CONTAINS_ANY;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_IN;
import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_SIZE;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.astNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.collectionNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.literalNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.nullNode;

import static com.google.common.truth.Truth.assertThat;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.core.AstNode;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class CollectionNodesTest {

    private final EvaluationContext mCtx = Mockito.mock(EvaluationContext.class);

    @Test
    public void evaluate_collectionNode_returnsList() {
        EvaluationNode node =
                EvaluationNodeFactory.create(collectionNode(literalNode(1), literalNode("two")));
        assertThat(node).isInstanceOf(CollectionNode.class);
        Object result = node.evaluate(mCtx);
        assertThat(result).isInstanceOf(List.class);
        List<?> list = (List<?>) result;
        assertThat(list).containsExactly(1, "two").inOrder();
    }

    @Test
    public void evaluate_inNode_elementPresent_returnsTrue() {
        AstNode coll = collectionNode(literalNode(1.0), literalNode(2.0), literalNode(3.0));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, literalNode(2.0), coll));
        assertThat(node).isInstanceOf(InNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_inNode_elementAbsent_returnsFalse() {
        AstNode coll = collectionNode(literalNode(1.0), literalNode(2.0), literalNode(3.0));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, literalNode(4.0), coll));
        assertThat(node).isInstanceOf(InNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_inNode_collectionAndCoercion() {
        AstNode coll = collectionNode(literalNode(1), literalNode(2), literalNode(3));
        EvaluationNode nodeTrue =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, literalNode(2.0), coll));
        assertThat(nodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode nodeFalse =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, literalNode(4.0), coll));
        assertThat(nodeFalse.evaluate(mCtx)).isEqualTo(false);

        AstNode doubleColl = collectionNode(literalNode(1.5), literalNode(2.5), literalNode(3.5));
        EvaluationNode doubleNodeTrue =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, literalNode(2.5), doubleColl));
        assertThat(doubleNodeTrue.evaluate(mCtx)).isEqualTo(true);

        AstNode stringColl = collectionNode(literalNode("a"), literalNode("b"), literalNode("c"));
        EvaluationNode stringNodeTrue =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, literalNode("b"), stringColl));
        assertThat(stringNodeTrue.evaluate(mCtx)).isEqualTo(true);

        AstNode longColl = collectionNode(literalNode(1L), literalNode(2L), literalNode(3L));
        EvaluationNode longNodeTrue =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, literalNode(2.0), longColl));
        assertThat(longNodeTrue.evaluate(mCtx)).isEqualTo(true);

        AstNode booleanColl =
                collectionNode(literalNode(true), literalNode(false), literalNode(true));
        EvaluationNode booleanNodeTrue =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_IN, literalNode(false), booleanColl));
        assertThat(booleanNodeTrue.evaluate(mCtx)).isEqualTo(true);

        // byte[] scalar in String collection
        EvaluationNode byteScalarNode =
                new EvaluationNode() {
                    @Override
                    public Object evaluate(EvaluationContext ctx) {
                        return "b".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    }
                };
        EvaluationNode inByteNode =
                new InNode(byteScalarNode, EvaluationNodeFactory.create(stringColl));
        assertThat(inByteNode.evaluate(mCtx)).isEqualTo(true);

        // Boolean scalar in Number collection
        EvaluationNode inBoolNumNode =
                new InNode(
                        EvaluationNodeFactory.create(literalNode(true)),
                        EvaluationNodeFactory.create(
                                collectionNode(literalNode(0L), literalNode(1L))));
        assertThat(inBoolNumNode.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_containsAnyNode_overlapExists_returnsTrue() {
        AstNode coll1 = collectionNode(literalNode("a"), literalNode("b"));
        AstNode coll2 = collectionNode(literalNode("b"), literalNode("c"));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_CONTAINS_ANY, coll1, coll2));
        assertThat(node).isInstanceOf(ContainsAnyNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_containsAnyNode_noOverlap_returnsFalse() {
        AstNode coll1 = collectionNode(literalNode("a"), literalNode("b"));
        AstNode coll2 = collectionNode(literalNode("x"), literalNode("y"));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_CONTAINS_ANY, coll1, coll2));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_containsAllNode_subsetPresent_returnsTrue() {
        AstNode superSet =
                collectionNode(literalNode(1), literalNode(2), literalNode(3), literalNode(4));
        AstNode subSet = collectionNode(literalNode(2), literalNode(3));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_CONTAINS_ALL, superSet, subSet));
        assertThat(node).isInstanceOf(ContainsAllNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_containsAllNode_subsetMissingElement_returnsFalse() {
        AstNode superSet =
                collectionNode(literalNode(1), literalNode(2), literalNode(3), literalNode(4));
        AstNode subSet = collectionNode(literalNode(2), literalNode(5));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_CONTAINS_ALL, superSet, subSet));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_sizeNode_returnsCollectionSize() {
        AstNode coll = collectionNode(literalNode(1), literalNode(2), literalNode(3));
        EvaluationNode node = EvaluationNodeFactory.create(astNode(NODE_TYPE_SIZE, coll));
        assertThat(node).isInstanceOf(SizeNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(3.0);
    }

    @Test
    public void evaluate_sizeNode_withIterable_returnsSize() {
        EvaluationNode iterableNode =
                new EvaluationNode() {
                    @Override
                    public Object evaluate(EvaluationContext ctx) {
                        return new Iterable<Object>() {
                            @Override
                            public Iterator<Object> iterator() {
                                return Arrays.asList((Object) 1, 2, 3).iterator();
                            }
                        };
                    }
                };
        EvaluationNode node = new SizeNode(iterableNode);
        assertThat(node.evaluate(mCtx)).isEqualTo(3.0);
    }

    @Test
    public void evaluate_sizeNode_nonCollectionChild_returnsNull() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                    astNode(NODE_TYPE_SIZE, literalNode("not_a_collection")));
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_sizeNode_nullChild_returnsNull() {
        EvaluationNode node = EvaluationNodeFactory.create(astNode(NODE_TYPE_SIZE, nullNode()));
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_arrayMax_returnsMaximum() {
        AstNode coll = collectionNode(literalNode(1.0), literalNode(5.0), literalNode(3.0));
        EvaluationNode node = EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_MAX, coll));
        assertThat(node).isInstanceOf(ArrayReductionNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(5.0);
    }

    @Test
    public void evaluate_arrayMin_returnsMinimum() {
        AstNode coll = collectionNode(literalNode(1.0), literalNode(5.0), literalNode(3.0));
        EvaluationNode node = EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_MIN, coll));
        assertThat(node).isInstanceOf(ArrayReductionNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(1.0);
    }

    @Test
    public void evaluate_arraySum_returnsTotalSum() {
        AstNode coll = collectionNode(literalNode(1.0), literalNode(5.0), literalNode(3.0));
        EvaluationNode node = EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_SUM, coll));
        assertThat(node).isInstanceOf(ArrayReductionNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(9.0);
    }

    @Test
    public void evaluate_arrayReduction_emptyCollection_returnsNull() {
        AstNode emptyColl = collectionNode();
        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_MAX, emptyColl))
                        .evaluate(mCtx))
                .isNull();
        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_SUM, emptyColl))
                        .evaluate(mCtx))
                .isNull();
    }

    @Test
    public void evaluate_arrayReduction_mixedNumericAndNonNumeric_ignoresNonNumeric() {
        AstNode mixedColl =
                collectionNode(literalNode(1.0), literalNode("ignore_me"), literalNode(2.0));
        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_SUM, mixedColl))
                        .evaluate(mCtx))
                .isEqualTo(3.0);
        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_MAX, mixedColl))
                        .evaluate(mCtx))
                .isEqualTo(2.0);
        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_MIN, mixedColl))
                        .evaluate(mCtx))
                .isEqualTo(1.0);
    }

    @Test
    public void evaluate_arrayReduction_nonNumericOnly_returnsNull() {
        AstNode nonNumericColl = collectionNode(literalNode("a"), literalNode("b"));
        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_SUM, nonNumericColl))
                        .evaluate(mCtx))
                .isNull();
        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_MAX, nonNumericColl))
                        .evaluate(mCtx))
                .isNull();
        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_MIN, nonNumericColl))
                        .evaluate(mCtx))
                .isNull();
    }

    @Test
    public void evaluate_collectionNullPropagation_returnsNull() {
        AstNode validScalar = literalNode(1.0);
        AstNode validColl = collectionNode(literalNode(1.0), literalNode(2.0));

        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, nullNode(), validColl))
                        .evaluate(mCtx))
                .isNull();
        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, validScalar, nullNode()))
                        .evaluate(mCtx))
                .isNull();

        assertThat(
                EvaluationNodeFactory.create(
                                astNode(NODE_TYPE_CONTAINS_ANY, nullNode(), validColl))
                        .evaluate(mCtx))
                .isNull();
        assertThat(
                EvaluationNodeFactory.create(
                                astNode(NODE_TYPE_CONTAINS_ANY, validColl, nullNode()))
                        .evaluate(mCtx))
                .isNull();

        assertThat(
                EvaluationNodeFactory.create(
                                astNode(NODE_TYPE_CONTAINS_ALL, nullNode(), validColl))
                        .evaluate(mCtx))
                .isNull();
        assertThat(
                EvaluationNodeFactory.create(
                                astNode(NODE_TYPE_CONTAINS_ALL, validColl, nullNode()))
                        .evaluate(mCtx))
                .isNull();
    }

    @Test
    public void evaluate_emptyCollectionBehaviors() {
        AstNode emptyColl = collectionNode();
        AstNode nonEmptyColl = collectionNode(literalNode(1.0), literalNode(2.0));
        AstNode scalar = literalNode(1.0);

        assertThat(
                EvaluationNodeFactory.create(
                                astNode(NODE_TYPE_CONTAINS_ALL, nonEmptyColl, emptyColl))
                        .evaluate(mCtx))
                .isEqualTo(true);
        assertThat(
                EvaluationNodeFactory.create(
                                astNode(
                                        NODE_TYPE_CONTAINS_ALL,
                                        literalNode(5),
                                        literalNode(10)))
                        .evaluate(mCtx))
                .isNull();
        assertThat(
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, scalar, emptyColl))
                        .evaluate(mCtx))
                .isEqualTo(false);
        assertThat(
                EvaluationNodeFactory.create(
                                astNode(NODE_TYPE_CONTAINS_ANY, nonEmptyColl, emptyColl))
                        .evaluate(mCtx))
                .isEqualTo(false);
    }
}
