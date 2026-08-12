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
import static com.android.os.profiling.anomaly.engine.AstTestUtils.astNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.collectionNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.constNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.nullNode;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_CONTAINS_ALL;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_CONTAINS_ANY;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_IN;
import static com.android.os.profiling.anomaly.engine.EvaluationNodeFactory.NODE_TYPE_SIZE;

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
                EvaluationNodeFactory.create(collectionNode(constNode(1), constNode("two")));
        assertThat(node).isInstanceOf(CollectionNode.class);
        Object result = node.evaluate(mCtx);
        assertThat(result).isInstanceOf(List.class);
        List<?> list = (List<?>) result;
        assertThat(list).containsExactly(1, "two").inOrder();
    }

    @Test
    public void evaluate_inNode_elementPresent_returnsTrue() {
        AstNode coll = collectionNode(constNode(1.0), constNode(2.0), constNode(3.0));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, constNode(2.0), coll));
        assertThat(node).isInstanceOf(InNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_inNode_elementAbsent_returnsFalse() {
        AstNode coll = collectionNode(constNode(1.0), constNode(2.0), constNode(3.0));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, constNode(4.0), coll));
        assertThat(node).isInstanceOf(InNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_inNode_primitiveArrayAndCoercion() {
        AstNode coll = constNode(new int[] {1, 2, 3});
        EvaluationNode nodeTrue =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, constNode(2.0), coll));
        assertThat(nodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode nodeFalse =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, constNode(4.0), coll));
        assertThat(nodeFalse.evaluate(mCtx)).isEqualTo(false);

        AstNode doubleColl = constNode(new double[] {1.5, 2.5, 3.5});
        EvaluationNode doubleNodeTrue =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, constNode(2.5), doubleColl));
        assertThat(doubleNodeTrue.evaluate(mCtx)).isEqualTo(true);

        AstNode stringColl = constNode(new String[] {"a", "b", "c"});
        EvaluationNode stringNodeTrue =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_IN, constNode("b"), stringColl));
        assertThat(stringNodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode byteColl = new ConstNode(new byte[] {1, 2, 3});
        EvaluationNode byteNodeTrue = new InNode(new ConstNode(2.0), byteColl);
        assertThat(byteNodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode shortColl = new ConstNode(new short[] {1, 2, 3});
        EvaluationNode shortNodeTrue = new InNode(new ConstNode(2.0), shortColl);
        assertThat(shortNodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode charColl = new ConstNode(new char[] {'a', 'b', 'c'});
        EvaluationNode charNodeTrue = new InNode(new ConstNode('b'), charColl);
        assertThat(charNodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode longColl = new ConstNode(new long[] {1L, 2L, 3L});
        EvaluationNode longNodeTrue = new InNode(new ConstNode(2.0), longColl);
        assertThat(longNodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode floatColl = new ConstNode(new float[] {1.5f, 2.5f, 3.5f});
        EvaluationNode floatNodeTrue = new InNode(new ConstNode(2.5), floatColl);
        assertThat(floatNodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode booleanColl = new ConstNode(new boolean[] {true, false, true});
        EvaluationNode booleanNodeTrue = new InNode(new ConstNode(false), booleanColl);
        assertThat(booleanNodeTrue.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_containsAnyNode_overlapExists_returnsTrue() {
        AstNode coll1 = collectionNode(constNode("a"), constNode("b"));
        AstNode coll2 = collectionNode(constNode("b"), constNode("c"));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_CONTAINS_ANY, coll1, coll2));
        assertThat(node).isInstanceOf(ContainsAnyNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_containsAnyNode_noOverlap_returnsFalse() {
        AstNode coll1 = collectionNode(constNode("a"), constNode("b"));
        AstNode coll2 = collectionNode(constNode("x"), constNode("y"));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_CONTAINS_ANY, coll1, coll2));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_containsAllNode_subsetPresent_returnsTrue() {
        AstNode superSet = collectionNode(constNode(1), constNode(2), constNode(3), constNode(4));
        AstNode subSet = collectionNode(constNode(2), constNode(3));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_CONTAINS_ALL, superSet, subSet));
        assertThat(node).isInstanceOf(ContainsAllNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void evaluate_containsAllNode_subsetMissingElement_returnsFalse() {
        AstNode superSet = collectionNode(constNode(1), constNode(2), constNode(3), constNode(4));
        AstNode subSet = collectionNode(constNode(2), constNode(5));
        EvaluationNode node =
                EvaluationNodeFactory.create(astNode(NODE_TYPE_CONTAINS_ALL, superSet, subSet));
        assertThat(node.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void evaluate_sizeNode_returnsCollectionSize() {
        AstNode coll = collectionNode(constNode(1), constNode(2), constNode(3));
        EvaluationNode node = EvaluationNodeFactory.create(astNode(NODE_TYPE_SIZE, coll));
        assertThat(node).isInstanceOf(SizeNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(3.0);
    }

    @Test
    public void evaluate_sizeNode_withIterable_returnsSize() {
        EvaluationNode iterableNode =
                new ConstNode(
                        new Iterable<Object>() {
                            @Override
                            public Iterator<Object> iterator() {
                                return Arrays.asList((Object) 1, 2, 3).iterator();
                            }
                        });
        EvaluationNode node = new SizeNode(iterableNode);
        assertThat(node.evaluate(mCtx)).isEqualTo(3.0);
    }

    @Test
    public void evaluate_sizeNode_nonCollectionChild_returnsNull() {
        EvaluationNode node =
                EvaluationNodeFactory.create(
                        astNode(NODE_TYPE_SIZE, constNode("not_a_collection")));
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_sizeNode_nullChild_returnsNull() {
        EvaluationNode node = EvaluationNodeFactory.create(astNode(NODE_TYPE_SIZE, nullNode()));
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void evaluate_arrayMax_returnsMaximum() {
        AstNode coll = collectionNode(constNode(1.0), constNode(5.0), constNode(3.0));
        EvaluationNode node = EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_MAX, coll));
        assertThat(node).isInstanceOf(ArrayReductionNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(5.0);
    }

    @Test
    public void evaluate_arrayMin_returnsMinimum() {
        AstNode coll = collectionNode(constNode(1.0), constNode(5.0), constNode(3.0));
        EvaluationNode node = EvaluationNodeFactory.create(astNode(NODE_TYPE_ARRAY_MIN, coll));
        assertThat(node).isInstanceOf(ArrayReductionNode.class);
        assertThat(node.evaluate(mCtx)).isEqualTo(1.0);
    }

    @Test
    public void evaluate_arraySum_returnsTotalSum() {
        AstNode coll = collectionNode(constNode(1.0), constNode(5.0), constNode(3.0));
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
        AstNode mixedColl = collectionNode(constNode(1.0), constNode("ignore_me"), constNode(2.0));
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
        AstNode nonNumericColl = collectionNode(constNode("a"), constNode("b"));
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
        AstNode validScalar = constNode(1.0);
        AstNode validColl = collectionNode(constNode(1.0), constNode(2.0));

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
        AstNode nonEmptyColl = collectionNode(constNode(1.0), constNode(2.0));
        AstNode scalar = constNode(1.0);

        assertThat(
                        EvaluationNodeFactory.create(
                                        astNode(NODE_TYPE_CONTAINS_ALL, nonEmptyColl, emptyColl))
                                .evaluate(mCtx))
                .isEqualTo(true);
        assertThat(
                        EvaluationNodeFactory.create(
                                        astNode(
                                                NODE_TYPE_CONTAINS_ALL,
                                                constNode(5),
                                                constNode(10)))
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

    @Test(expected = IllegalStateException.class)
    public void evaluate_arrayReduction_invalidOp() {
        ArrayReductionNode node = new ArrayReductionNode(999, new ConstNode(List.of(1.0, 2.0)));
        node.evaluate(mCtx);
    }
}
